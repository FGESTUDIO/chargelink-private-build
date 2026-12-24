import assert from "node:assert/strict";
import { webcrypto } from "node:crypto";
import worker, { resetRuntimeStateForTests } from "../src/worker.js";

globalThis.crypto ??= webcrypto;

class MemoryKv {
  values = new Map();
  reads = 0;
  writes = 0;
  async get(key) { this.reads += 1; return this.values.get(key) ?? null; }
  async put(key, value) { this.writes += 1; this.values.set(key, value); }
  async delete(key) { this.values.delete(key); }
}

resetRuntimeStateForTests();
const env = { CHARGE_ROOMS: new MemoryKv() };

async function call(path, { method = "POST", token, accessKey, body, rawBody, ip = "198.51.100.1", targetEnv = env } = {}) {
  const headers = { "CF-Connecting-IP": ip };
  if (token) headers.Authorization = `Bearer ${token}`;
  if (accessKey) headers["X-Access-Key"] = accessKey;
  if (body !== undefined || rawBody !== undefined) headers["Content-Type"] = "application/json";
  const request = new Request(`https://charge-link.test${path}`, {
    method,
    headers,
    body: rawBody !== undefined ? rawBody : (body !== undefined ? JSON.stringify(body) : undefined),
  });
  const response = await worker.fetch(request, targetEnv);
  return { status: response.status, body: await response.json(), headers: response.headers };
}

// 1. Health endpoint reports protocol v3 and config flags without leaking secrets
const health = await call("/health", { method: "GET" });
assert.equal(health.status, 200);
assert.equal(health.body.ok, true);
assert.equal(health.body.protocolVersion, 3);
assert.equal(health.body.firebaseConfigured, false);
assert.equal(health.body.accessKeyRequired, false);
assert.equal(health.headers.get("X-Content-Type-Options"), "nosniff");

// 2. Oversized body without Content-Length is rejected (prevents chunked bypass)
const oversized = await call("/v1/rooms", { rawBody: JSON.stringify({ deviceId: "d1", deviceName: "x".repeat(20_000) }) });
assert.equal(oversized.status, 413);
assert.equal(oversized.body.code, "PAYLOAD_TOO_LARGE");

// 3. Create room & join second device
const created = await call("/v1/rooms", {
  body: { deviceId: "device-1", deviceName: "Main Phone", deviceIcon: "phone" },
});
assert.equal(created.status, 201);
assert.match(created.body.roomCode, /^[23456789A-HJ-NP-Z]{8}$/);

const joined = await call("/v1/rooms/join", {
  body: { roomCode: created.body.roomCode, deviceId: "device-2", deviceName: "Tablet", deviceIcon: "tablet" },
});
assert.equal(joined.status, 200);

// 4. Original roomCode is now locked so strangers cannot reuse it
const lockedAttempt = await call("/v1/rooms/join", {
  body: { roomCode: created.body.roomCode, deviceId: "device-3", deviceName: "Backup Phone" },
});
assert.equal(lockedAttempt.status, 409);
assert.equal(lockedAttempt.body.code, "PAIRING_LOCKED");

// 5. Generate a one-time invite code to add a 3rd device (up to 5 supported)
const invite = await call("/v1/rooms/invite", {
  token: created.body.authToken,
  body: { roomCode: created.body.roomCode, deviceId: "device-1" },
});
assert.equal(invite.status, 201);
assert.match(invite.body.inviteCode, /^[23456789A-HJ-NP-Z]{8}$/);
assert.notEqual(invite.body.inviteCode, created.body.roomCode);

const thirdJoined = await call("/v1/rooms/join", {
  body: { roomCode: invite.body.inviteCode, deviceId: "device-3", deviceName: "Backup Phone" },
});
assert.equal(thirdJoined.status, 200);
assert.equal(thirdJoined.body.roomCode, created.body.roomCode);

// 6. Invite code is strictly one-time
const reusedInvite = await call("/v1/rooms/join", {
  body: { roomCode: invite.body.inviteCode, deviceId: "device-4", deviceName: "Fourth" },
});
assert.equal(reusedInvite.status, 404);

const room = await call(`/v1/rooms/${created.body.roomCode}`, {
  method: "GET",
  token: created.body.authToken,
});
assert.equal(room.status, 200);
assert.equal(room.body.devices.length, 3);
assert.equal(room.body.protocolVersion, 3);
assert.ok(room.body.devices.every((device) => !("authHash" in device)));

// 7. Alert & status-refresh without registered targets (Direct-Poll mode)
const alert = await call("/v1/alerts", {
  token: created.body.authToken,
  body: {
    roomCode: created.body.roomCode,
    deviceId: "device-1",
    deviceName: "Main Phone",
    batteryLevel: 95,
    threshold: 95,
    eventId: "session-1",
  },
});
assert.equal(alert.status, 200);
assert.equal(alert.body.sent, 0);
assert.equal(alert.body.queuedForPoll, 2);
assert.equal(alert.body.reason, "no_registered_targets");

// Peer device-2 sees the direct-poll alert; sender device-1 does not
const peerPoll = await call(`/v1/rooms/${created.body.roomCode}`, {
  method: "GET",
  token: joined.body.authToken,
});
assert.equal(peerPoll.status, 200);
assert.equal(peerPoll.body.activeAlerts.length, 1);
assert.equal(peerPoll.body.activeAlerts[0].eventId, "session-1");
assert.equal(peerPoll.body.activeAlerts[0].sourceDeviceId, "device-1");

const senderPoll = await call(`/v1/rooms/${created.body.roomCode}`, {
  method: "GET",
  token: created.body.authToken,
});
assert.equal(senderPoll.body.activeAlerts.length, 0);

// Unplugging immediately clears the direct-poll alert
const unplugRes = await call("/v1/devices/update", {
  token: created.body.authToken,
  body: {
    roomCode: created.body.roomCode,
    deviceId: "device-1",
    deviceName: "Main Phone",
    batteryLevel: 95,
    threshold: 95,
    charging: false,
    observedAt: Date.now(),
  },
});
assert.equal(unplugRes.status, 200);
const afterUnplugPoll = await call(`/v1/rooms/${created.body.roomCode}`, {
  method: "GET",
  token: joined.body.authToken,
});
assert.equal(afterUnplugPoll.body.activeAlerts.length, 0);

const statusRefreshWithoutPush = await call("/v1/status-requests", {
  token: created.body.authToken,
  body: {
    roomCode: created.body.roomCode,
    deviceId: "device-1",
    requestId: "refresh-1",
  },
});
assert.equal(statusRefreshWithoutPush.status, 200);
assert.equal(statusRefreshWithoutPush.body.requested, 0);
assert.equal(statusRefreshWithoutPush.body.reason, "no_registered_targets");

// 8. Register push token & verify missing Firebase error code
const pushRegistered = await call("/v1/devices/push-token", {
  token: joined.body.authToken,
  body: {
    roomCode: created.body.roomCode,
    deviceId: "device-2",
    fcmToken: "test-fcm-token-that-is-long-enough-for-validation",
  },
});
assert.equal(pushRegistered.status, 200);

const roomWithPush = await call(`/v1/rooms/${created.body.roomCode}`, {
  method: "GET",
  token: created.body.authToken,
});
assert.equal(roomWithPush.status, 200);
assert.equal(
  roomWithPush.body.devices.find((device) => device.id === "device-2").pushReady,
  true,
);

// When Firebase secrets are not configured, stale push tokens must gracefully fall back to Direct Alert polling (never 500)
const configuredTargetAlert = await call("/v1/alerts", {
  token: created.body.authToken,
  body: {
    roomCode: created.body.roomCode,
    deviceId: "device-1",
    deviceName: "Main Phone",
    batteryLevel: 96,
    threshold: 95,
    eventId: "session-2",
  },
});
assert.equal(configuredTargetAlert.status, 200);
assert.equal(configuredTargetAlert.body.queuedForPoll, 2);

const configuredStatusRefresh = await call("/v1/status-requests", {
  token: created.body.authToken,
  body: {
    roomCode: created.body.roomCode,
    deviceId: "device-1",
    requestId: "refresh-2",
  },
});
assert.equal(configuredStatusRefresh.status, 200);
assert.equal(configuredStatusRefresh.body.requested, 0);

// 9. Leaving keeps room locked so old room code stays private
const left = await call("/v1/devices/leave", {
  token: joined.body.authToken,
  body: { roomCode: created.body.roomCode, deviceId: "device-2" },
});
assert.equal(left.status, 200);

const oldCodeStillLocked = await call("/v1/rooms/join", {
  body: { roomCode: created.body.roomCode, deviceId: "device-4", deviceName: "Intruder" },
});
assert.equal(oldCodeStillLocked.status, 409);

// 10. Optional SERVER_ACCESS_KEY protection
const securedEnv = { CHARGE_ROOMS: new MemoryKv(), SERVER_ACCESS_KEY: "my-private-secret" };
const securedHealth = await call("/health", { method: "GET", targetEnv: securedEnv });
assert.equal(securedHealth.body.accessKeyRequired, true);

const noKey = await call("/v1/rooms", {
  body: { deviceId: "d-sec-1", deviceName: "Secured Phone" },
  targetEnv: securedEnv,
  ip: "198.51.100.2",
});
assert.equal(noKey.status, 403);
assert.equal(noKey.body.code, "ACCESS_KEY_REQUIRED");

const wrongKey = await call("/v1/rooms", {
  body: { deviceId: "d-sec-1", deviceName: "Secured Phone" },
  accessKey: "wrong-key",
  targetEnv: securedEnv,
  ip: "198.51.100.2",
});
assert.equal(wrongKey.status, 403);
assert.equal(wrongKey.body.code, "INVALID_ACCESS_KEY");

const rightKey = await call("/v1/rooms", {
  body: { deviceId: "d-sec-1", deviceName: "Secured Phone" },
  accessKey: "my-private-secret",
  targetEnv: securedEnv,
  ip: "198.51.100.2",
});
assert.equal(rightKey.status, 201);

// 11. Pairing rate limiting per IP
resetRuntimeStateForTests();
let limited = false;
for (let i = 0; i < 25; i++) {
  const res = await call("/v1/rooms/join", {
    body: { roomCode: "23456789", deviceId: `brute-${i}`, deviceName: "Bot" },
    ip: "198.51.100.99",
  });
  if (res.status === 429) {
    limited = true;
    assert.equal(res.body.code, "RATE_LIMITED");
    break;
  }
}
assert.ok(limited, "pairing endpoints must rate-limit repeated attempts");

// 12. Unauthenticated GET /v1/rooms/:code returns uniform 401 without reading KV
resetRuntimeStateForTests();
const readsBeforeUnauth = env.CHARGE_ROOMS.reads;
const unauthExisting = await call(`/v1/rooms/${created.body.roomCode}`, { method: "GET", ip: "198.51.100.3" });
const unauthMissing = await call("/v1/rooms/ZZZZ9999", { method: "GET", ip: "198.51.100.3" });
assert.equal(unauthExisting.status, 401);
assert.equal(unauthMissing.status, 401);
assert.equal(env.CHARGE_ROOMS.reads, readsBeforeUnauth, "unauthenticated requests must not incur KV reads");

// 13. Duplicate deviceId takeover via valid invite code is rejected with 409
const takeoverInvite = await call("/v1/rooms/invite", {
  token: created.body.authToken,
  body: { roomCode: created.body.roomCode, deviceId: "device-1" },
  ip: "198.51.100.4",
});
assert.equal(takeoverInvite.status, 201);
const takeoverAttempt = await call("/v1/rooms/join", {
  body: { roomCode: takeoverInvite.body.inviteCode, deviceId: "device-1", deviceName: "Spoofed" },
  ip: "198.51.100.4",
});
assert.equal(takeoverAttempt.status, 409);
assert.equal(takeoverAttempt.body.code, "DEVICE_ALREADY_PAIRED");

// 14. Pausing monitoring with omitted charging field clears charging state in KV
const nowMs = Date.now();
const startChargingRes = await call("/v1/devices/update", {
  token: created.body.authToken,
  body: {
    roomCode: created.body.roomCode,
    deviceId: "device-1",
    deviceName: "Main Phone",
    batteryLevel: 96,
    threshold: 90,
    charging: true,
    sessionId: "pause-test-cycle",
    monitorEnabled: true,
    observedAt: nowMs,
  },
  ip: "198.51.100.4",
});
assert.equal(startChargingRes.status, 200);
const pauseMonitorRes = await call("/v1/devices/update", {
  token: created.body.authToken,
  body: {
    roomCode: created.body.roomCode,
    deviceId: "device-1",
    deviceName: "Main Phone",
    monitorEnabled: false,
    observedAt: nowMs + 10,
  },
  ip: "198.51.100.4",
});
assert.equal(pauseMonitorRes.status, 200);
const pausedRoom = await call(`/v1/rooms/${created.body.roomCode}`, {
  method: "GET",
  token: created.body.authToken,
  ip: "198.51.100.4",
});
const pausedDev = pausedRoom.body.devices.find((d) => d.id === "device-1");
assert.equal(pausedDev.charging, false);
assert.equal(pausedDev.sessionId, null);

// 15. Defense-in-depth HTTP security headers
assert.equal(health.headers.get("Strict-Transport-Security"), "max-age=31536000; includeSubDomains");
assert.equal(health.headers.get("X-Frame-Options"), "DENY");
assert.equal(health.headers.get("Referrer-Policy"), "no-referrer");
assert.ok(health.headers.get("Content-Security-Policy")?.includes("default-src 'none'"));

// 16. Peer device revocation (/v1/devices/remove) immediately invalidates revoked device's token
const selfRemove = await call("/v1/devices/remove", {
  token: created.body.authToken,
  body: { roomCode: created.body.roomCode, deviceId: "device-1", targetDeviceId: "device-1" },
  ip: "198.51.100.4",
});
assert.equal(selfRemove.status, 400);

const removedThird = await call("/v1/devices/remove", {
  token: created.body.authToken,
  body: { roomCode: created.body.roomCode, deviceId: "device-1", targetDeviceId: "device-3" },
  ip: "198.51.100.4",
});
assert.equal(removedThird.status, 200);
assert.equal(removedThird.body.removedDeviceId, "device-3");

const revokedAccess = await call(`/v1/rooms/${created.body.roomCode}`, {
  method: "GET",
  token: thirdJoined.body.authToken,
  ip: "198.51.100.4",
});
assert.equal(revokedAccess.status, 401, "revoked device token must be rejected immediately");

// 17. Frozen pre-I/O clock recovery after rate-limit window expires (Cloudflare Workers Spectre mitigation)
resetRuntimeStateForTests();
const realDateNow = Date.now;
const realSetTimeout = globalThis.setTimeout;
try {
  let frozenClock = 1_700_000_000_000;
  let realWallClock = frozenClock;
  Date.now = () => frozenClock;
  globalThis.setTimeout = (fn, ms, ...args) => realSetTimeout(() => {
    frozenClock = realWallClock;
    fn(...args);
  }, 0);

  // Exhaust pairing_fail bucket (20 failed attempts) while clock is frozen at windowStart
  for (let i = 0; i < 20; i++) {
    const res = await call("/v1/rooms/join", {
      body: { roomCode: "23456789", deviceId: `freeze-${i}`, deviceName: "Phone" },
      ip: "198.51.100.77",
    });
    assert.equal(res.status, 404);
  }
  const blocked = await call("/v1/rooms/join", {
    body: { roomCode: "23456789", deviceId: "freeze-21", deviceName: "Phone" },
    ip: "198.51.100.77",
  });
  assert.equal(blocked.status, 429);
  assert.equal(blocked.body.code, "RATE_LIMITED");

  // Simulate >60s passing while Date.now() stays frozen until a timer/I/O boundary runs
  realWallClock = frozenClock + 65_000;
  const recovered = await call("/v1/rooms/join", {
    body: { roomCode: "23456789", deviceId: "freeze-22", deviceName: "Phone" },
    ip: "198.51.100.77",
  });
  assert.equal(recovered.status, 404, "rate limit must recover once wall clock advances past 60s window");
} finally {
  Date.now = realDateNow;
  globalThis.setTimeout = realSetTimeout;
}

// 18. Unpaired room exposes pairingExpiresAt & pairLocked and supports instant code refresh without unpairing
resetRuntimeStateForTests();
const soloRoom = await call("/v1/rooms", {
  body: { deviceId: "solo-1", deviceName: "Solo Phone" },
  ip: "198.51.100.88",
});
assert.equal(soloRoom.status, 201);
const soloStatus = await call(`/v1/rooms/${soloRoom.body.roomCode}`, {
  method: "GET",
  token: soloRoom.body.authToken,
  ip: "198.51.100.88",
});
assert.equal(soloStatus.status, 200);
assert.equal(soloStatus.body.pairLocked, false);
assert.ok(soloStatus.body.pairingExpiresAt > Date.now(), "getRoom must return pairingExpiresAt");

// Even if initial code expires, Device 1 can instantly mint a fresh invite code without unpairing
const freshInvite = await call("/v1/rooms/invite", {
  token: soloRoom.body.authToken,
  body: { roomCode: soloRoom.body.roomCode, deviceId: "solo-1" },
  ip: "198.51.100.88",
});
assert.equal(freshInvite.status, 201);
assert.notEqual(freshInvite.body.inviteCode, soloRoom.body.roomCode);
const soloJoin = await call("/v1/rooms/join", {
  body: { roomCode: freshInvite.body.inviteCode, deviceId: "solo-2", deviceName: "Phone Two" },
  ip: "198.51.100.88",
});
assert.equal(soloJoin.status, 200);
assert.equal(soloJoin.body.roomCode, soloRoom.body.roomCode);

// 19. Direct Alert survives subsequent charging update (95% -> 96%) and clears cleanly on unplug
resetRuntimeStateForTests();
const daNow = Date.now();
const daRoom = await call("/v1/rooms", {
  body: { deviceId: "da-phone-a", deviceName: "Phone A" },
  ip: "198.51.100.66",
});
const daJoin = await call("/v1/rooms/join", {
  body: { roomCode: daRoom.body.roomCode, deviceId: "da-phone-b", deviceName: "Phone B" },
  ip: "198.51.100.66",
});
// Phone A hits 95% and sends alert (no Firebase configured)
const daAlert = await call("/v1/alerts", {
  token: daRoom.body.authToken,
  body: {
    roomCode: daRoom.body.roomCode,
    deviceId: "da-phone-a",
    deviceName: "Phone A",
    batteryLevel: 95,
    threshold: 95,
    charging: true,
    sessionId: "da-sess-1",
    observedAt: daNow,
    eventId: "da-evt-1",
  },
  ip: "198.51.100.66",
});
assert.equal(daAlert.status, 200);
assert.equal(daAlert.body.queuedForPoll, 1);

// Phone A then reports 96% with a NEWER observedAt before Phone B polls
const daUpdate96 = await call("/v1/devices/update", {
  token: daRoom.body.authToken,
  body: {
    roomCode: daRoom.body.roomCode,
    deviceId: "da-phone-a",
    deviceName: "Phone A",
    batteryLevel: 96,
    threshold: 95,
    charging: true,
    sessionId: "da-sess-1",
    observedAt: daNow + 5000,
  },
  ip: "198.51.100.66",
});
assert.equal(daUpdate96.status, 200);

// Phone B polls and MUST still see the active alert!
const daPoll = await call(`/v1/rooms/${daRoom.body.roomCode}`, {
  method: "GET",
  token: daJoin.body.authToken,
  ip: "198.51.100.66",
});
assert.equal(daPoll.status, 200);
assert.equal(daPoll.body.activeAlerts.length, 1, "activeAlert must survive subsequent charging % updates");
assert.equal(daPoll.body.activeAlerts[0].batteryLevel, 96);

// Phone A unplugs -> activeAlert clears immediately
const daUnplug = await call("/v1/devices/update", {
  token: daRoom.body.authToken,
  body: {
    roomCode: daRoom.body.roomCode,
    deviceId: "da-phone-a",
    deviceName: "Phone A",
    batteryLevel: 96,
    threshold: 95,
    charging: false,
    observedAt: daNow + 9000,
  },
  ip: "198.51.100.66",
});
assert.equal(daUnplug.status, 200);
const daPollAfterUnplug = await call(`/v1/rooms/${daRoom.body.roomCode}`, {
  method: "GET",
  token: daJoin.body.authToken,
  ip: "198.51.100.66",
});
assert.equal(daPollAfterUnplug.body.activeAlerts.length, 0, "activeAlert must clear on unplug");

// 20. Revoked device's pre-generated invite code is invalidated after removeDevice (+ prototype key guard)
const revRoom = await call("/v1/rooms", {
  body: { deviceId: "rev-owner", deviceName: "Owner" },
  ip: "198.51.100.77",
});
assert.equal(revRoom.status, 201);
const revJoinB = await call("/v1/rooms/join", {
  body: { roomCode: revRoom.body.roomCode, deviceId: "rev-guest", deviceName: "Guest" },
  ip: "198.51.100.77",
});
assert.equal(revJoinB.status, 200);
// Guest stockpiles an invite code before being removed
const stockpiledInvite = await call("/v1/rooms/invite", {
  token: revJoinB.body.authToken,
  body: { roomCode: revRoom.body.roomCode, deviceId: "rev-guest" },
  ip: "198.51.100.77",
});
assert.equal(stockpiledInvite.status, 201);
// Owner removes prototype key -> rejected cleanly (404/400, never 200)
const protoRemove = await call("/v1/devices/remove", {
  token: revRoom.body.authToken,
  body: { roomCode: revRoom.body.roomCode, deviceId: "rev-owner", targetDeviceId: "toString" },
  ip: "198.51.100.77",
});
assert.equal(protoRemove.status, 404);
const protoForbidden = await call("/v1/devices/remove", {
  token: revRoom.body.authToken,
  body: { roomCode: revRoom.body.roomCode, deviceId: "rev-owner", targetDeviceId: "__proto__" },
  ip: "198.51.100.77",
});
assert.equal(protoForbidden.status, 400);
// Owner removes Guest
const kickGuest = await call("/v1/devices/remove", {
  token: revRoom.body.authToken,
  body: { roomCode: revRoom.body.roomCode, deviceId: "rev-owner", targetDeviceId: "rev-guest" },
  ip: "198.51.100.77",
});
assert.equal(kickGuest.status, 200);
// Guest tries to re-join with stockpiled invite -> MUST fail with 410 PAIRING_EXPIRED
const replayJoin = await call("/v1/rooms/join", {
  body: { roomCode: stockpiledInvite.body.inviteCode, deviceId: "rev-guest-2", deviceName: "Attacker" },
  ip: "198.51.100.78",
});
assert.equal(replayJoin.status, 410);
assert.equal(replayJoin.body.code, "PAIRING_EXPIRED");

// 21. Upfront pairing_fail rate limit blocks even valid access key after 20 failures across rotated IPv6 /64
resetRuntimeStateForTests();
const keyedEnv = { CHARGE_ROOMS: env.CHARGE_ROOMS, SERVER_ACCESS_KEY: "CL-StrictKey-2026" };
for (let i = 0; i < 20; i++) {
  const wrong = await call("/v1/rooms/join", {
    targetEnv: keyedEnv,
    accessKey: "wrong-key",
    body: { roomCode: "23456789", deviceId: "brute-1", deviceName: "Brute" },
    ip: `2001:db8:abcd:0001::${(i + 1).toString(16)}`,
  });
  assert.equal(wrong.status, 403);
}
// 21st request from another host in the SAME /64 with the CORRECT key MUST still be 429 rate-limited upfront
const blockedValid = await call("/v1/rooms/join", {
  targetEnv: keyedEnv,
  accessKey: "CL-StrictKey-2026",
  body: { roomCode: "23456789", deviceId: "brute-1", deviceName: "Brute" },
  ip: "2001:db8:abcd:0001::ffff",
});
assert.equal(blockedValid.status, 429);
assert.equal(blockedValid.body.code, "RATE_LIMITED");

console.log("ChargeLink Worker smoke & security tests passed");


