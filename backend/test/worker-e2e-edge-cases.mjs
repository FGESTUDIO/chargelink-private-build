import assert from "node:assert/strict";
import { webcrypto } from "node:crypto";
import worker, { resetRuntimeStateForTests } from "../src/worker.js";

globalThis.crypto ??= webcrypto;

class HookableKv {
  values = new Map();
  onPut = null;
  async get(key) {
    return this.values.get(key) ?? null;
  }
  async put(key, value, opts) {
    if (this.onPut) await this.onPut(key, value, opts);
    this.values.set(key, value);
  }
  async delete(key) {
    this.values.delete(key);
  }
}

async function call(env, path, { method = "POST", token, body, ip = "198.51.100.42" } = {}) {
  const headers = { "CF-Connecting-IP": ip };
  if (token) headers.Authorization = `Bearer ${token}`;
  if (body !== undefined) headers["Content-Type"] = "application/json";
  const res = await worker.fetch(
    new Request(`https://e2e.chargelink.test${path}`, {
      method,
      headers,
      body: body !== undefined ? JSON.stringify(body) : undefined,
    }),
    env,
  );
  return { status: res.status, body: await res.json() };
}

// 1. Separate KV keys: updateDevice() CANNOT clobber concurrent threshold or test alerts,
//    and testAlert coexists cleanly with an active charging threshold alert!
{
  resetRuntimeStateForTests();
  const kv = new HookableKv();
  const env = { CHARGE_ROOMS: kv };
  const a = (await call(env, "/v1/rooms", { body: { deviceId: "phone", deviceName: "HONOR Phone" } })).body;
  const b = (await call(env, "/v1/rooms/join", { body: { roomCode: a.roomCode, deviceId: "tablet", deviceName: "HONOR Pad" } })).body;

  const baseNow = Date.now();
  // Phone hits 97% -> writes alert: key
  const al = await call(env, "/v1/alerts", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "phone",
      deviceName: "HONOR Phone",
      batteryLevel: 97,
      threshold: 95,
      charging: true,
      sessionId: "sess-1",
      observedAt: baseNow,
      eventId: "sess-1:e1",
    },
  });
  assert.equal(al.status, 200);
  assert.equal(al.body.queuedForPoll, 1);
  assert.ok(kv.values.has(`alert:${a.roomCode}:phone`), "threshold alert must live in dedicated alert: KV key");

  // Phone sends a test alert while charging -> writes testalert: key without wiping alert: key
  const testAl = await call(env, "/v1/alerts", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "phone",
      deviceName: "HONOR Phone",
      batteryLevel: 97,
      threshold: 95,
      charging: true,
      sessionId: "sess-1",
      observedAt: baseNow + 100,
      eventId: "test-coexist",
      testAlert: true,
    },
  });
  assert.equal(testAl.status, 200);
  assert.ok(kv.values.has(`testalert:${a.roomCode}:phone`), "test alert must live in dedicated testalert: KV key");

  // Phone sends updateDevice(98%) -> neither alert: nor testalert: is clobbered
  const up = await call(env, "/v1/devices/update", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "phone",
      deviceName: "HONOR Phone",
      batteryLevel: 98,
      threshold: 95,
      reminderIntervalMinutes: 2,
      charging: true,
      sessionId: "sess-1",
      observedAt: baseNow + 200,
    },
  });
  assert.equal(up.status, 200);

  const poll = (await call(env, `/v1/rooms/${a.roomCode}`, { method: "GET", token: b.authToken })).body;
  assert.equal(poll.protocolVersion, 4);
  assert.equal(poll.activeAlerts.length, 2, "both threshold alert and test alert must coexist in activeAlerts");
  assert.equal(poll.activeAlerts.find((x) => !x.testAlert).batteryLevel, 98);
  assert.equal(poll.activeAlerts.find((x) => x.testAlert).eventId, "test-coexist");
  assert.equal(poll.devices.find((d) => d.id === "phone").reminderIntervalMinutes, 2);

  // Raising threshold to 99% (above 98%) immediately deletes threshold alert while preserving test alert
  await call(env, "/v1/devices/update", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "phone",
      deviceName: "HONOR Phone",
      batteryLevel: 98,
      threshold: 99,
      charging: true,
      sessionId: "sess-1",
      observedAt: baseNow + 300,
    },
  });
  const pollAfterRaise = (await call(env, `/v1/rooms/${a.roomCode}`, { method: "GET", token: b.authToken })).body;
  assert.equal(pollAfterRaise.activeAlerts.filter((x) => !x.testAlert).length, 0);
  assert.equal(pollAfterRaise.activeAlerts.filter((x) => x.testAlert).length, 1);

  // Unplugging while testAlert exists clears threshold alert but preserves testAlert
  await call(env, "/v1/devices/update", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "phone",
      deviceName: "HONOR Phone",
      batteryLevel: 98,
      threshold: 95,
      charging: false,
      stoppedSessionIds: ["sess-1"],
      observedAt: baseNow + 400,
    },
  });
  const pollUnplugged = (await call(env, `/v1/rooms/${a.roomCode}`, { method: "GET", token: b.authToken })).body;
  assert.equal(pollUnplugged.devices.find((d) => d.id === "phone").charging, false);
  assert.equal(pollUnplugged.activeAlerts.filter((x) => !x.testAlert).length, 0);
  assert.equal(pollUnplugged.activeAlerts.filter((x) => x.testAlert).length, 1);
}

// 2. Clock skew preservation: device.observedAt stays strictly in sender's clock domain,
//    while activeAlerts[0].createdAt & serverNow stay in server clock domain.
{
  resetRuntimeStateForTests();
  const env = { CHARGE_ROOMS: new HookableKv() };
  const a = (await call(env, "/v1/rooms", { body: { deviceId: "skew-a", deviceName: "Skew Phone" } })).body;
  const b = (await call(env, "/v1/rooms/join", { body: { roomCode: a.roomCode, deviceId: "skew-b", deviceName: "Skew Tab" } })).body;

  const skewedObservedAt = Date.now() - 15 * 60_000; // sender clock is 15 min behind server
  await call(env, "/v1/alerts", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "skew-a",
      deviceName: "Skew Phone",
      batteryLevel: 97,
      threshold: 95,
      charging: true,
      sessionId: "skew-s1",
      observedAt: skewedObservedAt,
      eventId: "skew-e1",
    },
  });
  const poll = (await call(env, `/v1/rooms/${a.roomCode}`, { method: "GET", token: b.authToken })).body;
  const devA = poll.devices.find((d) => d.id === "skew-a");
  assert.equal(devA.observedAt, skewedObservedAt, "observedAt must remain in sender clock domain");
  assert.ok(poll.serverNow - poll.activeAlerts[0].createdAt < 5_000, "createdAt must be in server clock domain");
}

// 3. FCM 502 total failure still persists Direct-Poll alertKey & persists unplug state before throwing 502
{
  resetRuntimeStateForTests();
  const key = await crypto.subtle.generateKey(
    { name: "RSASSA-PKCS1-v1_5", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-256" },
    true,
    ["sign", "verify"],
  );
  const pem = Buffer.from(await crypto.subtle.exportKey("pkcs8", key.privateKey)).toString("base64");
  const env = {
    CHARGE_ROOMS: new HookableKv(),
    FIREBASE_PROJECT_ID: "test-proj",
    FIREBASE_CLIENT_EMAIL: "test@example.invalid",
    FIREBASE_PRIVATE_KEY: pem,
  };
  const origFetch = globalThis.fetch;
  globalThis.fetch = async (url) => {
    if (url === "https://oauth2.googleapis.com/token") {
      return Response.json({ access_token: "fake-tok", expires_in: 3600 });
    }
    return Response.json({ error: { code: 503, status: "UNAVAILABLE", message: "fcm down" } }, { status: 503 });
  };
  try {
    const a = (await call(env, "/v1/rooms", { body: { deviceId: "fcm-a", deviceName: "Phone" } })).body;
    const b = (await call(env, "/v1/rooms/join", { body: { roomCode: a.roomCode, deviceId: "fcm-b", deviceName: "Tab" } })).body;
    await call(env, "/v1/devices/push-token", {
      token: b.authToken,
      body: { roomCode: a.roomCode, deviceId: "fcm-b", fcmToken: "fake-fcm-token-long-enough-1234567890" },
    });

    const t0 = Date.now();
    const failAlert = await call(env, "/v1/alerts", {
      token: a.authToken,
      body: {
        roomCode: a.roomCode,
        deviceId: "fcm-a",
        deviceName: "Phone",
        batteryLevel: 97,
        threshold: 95,
        charging: true,
        sessionId: "fcm-s1",
        observedAt: t0,
        eventId: "fcm-e1",
      },
    });
    assert.equal(failAlert.status, 502);
    // Direct-poll peer STILL sees activeAlert despite FCM 502!
    const pollDuringOutage = (await call(env, `/v1/rooms/${a.roomCode}`, { method: "GET", token: b.authToken })).body;
    assert.equal(pollDuringOutage.activeAlerts.length, 1);
    assert.equal(pollDuringOutage.activeAlerts[0].eventId, "fcm-e1");

    // Unplug during FCM outage: even though stop FCM throws 502, KV MUST already be updated to charging=false & alert deleted!
    const failUnplug = await call(env, "/v1/devices/update", {
      token: a.authToken,
      body: {
        roomCode: a.roomCode,
        deviceId: "fcm-a",
        deviceName: "Phone",
        batteryLevel: 97,
        threshold: 95,
        charging: false,
        stoppedSessionIds: ["fcm-s1"],
        observedAt: t0 + 1000,
      },
    });
    assert.equal(failUnplug.status, 502);
    const pollAfterUnplug = (await call(env, `/v1/rooms/${a.roomCode}`, { method: "GET", token: b.authToken })).body;
    assert.equal(pollAfterUnplug.devices.find((d) => d.id === "fcm-a").charging, false);
    assert.equal(pollAfterUnplug.activeAlerts.length, 0);
  } finally {
    globalThis.fetch = origFetch;
  }
}

// 4. ActiveAlert TTL expiry (15 min threshold / 2 min test)
{
  resetRuntimeStateForTests();
  const env = { CHARGE_ROOMS: new HookableKv() };
  const realNow = Date.now;
  let clock = 1_750_000_000_000;
  Date.now = () => clock;
  try {
    const a = (await call(env, "/v1/rooms", { body: { deviceId: "ttl-a", deviceName: "Phone" } })).body;
    const b = (await call(env, "/v1/rooms/join", { body: { roomCode: a.roomCode, deviceId: "ttl-b", deviceName: "Tab" } })).body;
    await call(env, "/v1/alerts", {
      token: a.authToken,
      body: {
        roomCode: a.roomCode, deviceId: "ttl-a", deviceName: "Phone",
        batteryLevel: 97, threshold: 95, charging: true, sessionId: "ttl-s1", observedAt: clock, eventId: "ttl-chg",
      },
    });
    await call(env, "/v1/alerts", {
      token: a.authToken,
      body: {
        roomCode: a.roomCode, deviceId: "ttl-a", deviceName: "Phone",
        batteryLevel: 97, threshold: 95, charging: true, observedAt: clock + 1, eventId: "test-ttl", testAlert: true,
      },
    });
    // +3 minutes: testAlert expired, threshold alert still live
    clock += 3 * 60_000;
    const p3m = (await call(env, `/v1/rooms/${a.roomCode}`, { method: "GET", token: b.authToken })).body;
    assert.equal(p3m.activeAlerts.length, 1);
    assert.equal(p3m.activeAlerts[0].testAlert, false);

    // +16 minutes total: threshold alert expired too
    clock += 13 * 60_000;
    const p16m = (await call(env, `/v1/rooms/${a.roomCode}`, { method: "GET", token: b.authToken })).body;
    assert.equal(p16m.activeAlerts.length, 0);
  } finally {
    Date.now = realNow;
  }
}

// 5. Worker v4.2: workerVersion, room-scoped lanKey minting, lazy legacy migration, and rotation on leave/remove
{
  resetRuntimeStateForTests();
  const kv = new HookableKv();
  const env = { CHARGE_ROOMS: kv };

  const health = (await call(env, "/health", { method: "GET" })).body;
  assert.equal(health.protocolVersion, 4);
  assert.equal(health.workerVersion, "4.2");

  const a = (await call(env, "/v1/rooms", { body: { deviceId: "lan-a", deviceName: "Phone" } })).body;
  assert.match(a.lanKey, /^[A-Za-z0-9_-]{40,}$/, "createRoom must mint 256-bit base64url lanKey");

  const b = (await call(env, "/v1/rooms/join", { body: { roomCode: a.roomCode, deviceId: "lan-b", deviceName: "Tab" } })).body;
  assert.equal(b.lanKey, a.lanKey, "joinRoom must return same room lanKey");

  const inv = (await call(env, "/v1/rooms/invite", { token: a.authToken, body: { roomCode: a.roomCode, deviceId: "lan-a" } })).body;
  const c = (await call(env, "/v1/rooms/join", { body: { roomCode: inv.inviteCode, deviceId: "lan-c", deviceName: "Pad2" } })).body;
  assert.equal(c.lanKey, a.lanKey);

  // Room status exposes workerVersion "4.2" & lanKey
  const s1 = (await call(env, `/v1/rooms/${a.roomCode}`, { method: "GET", token: a.authToken })).body;
  assert.equal(s1.workerVersion, "4.2");
  assert.equal(s1.lanKey, a.lanKey);

  // Removing device C rotates lanKey immediately so C cannot spoof LAN packets
  const rm = await call(env, "/v1/devices/remove", {
    token: a.authToken,
    body: { roomCode: a.roomCode, deviceId: "lan-a", targetDeviceId: "lan-c" },
  });
  assert.equal(rm.status, 200);
  const s2 = (await call(env, `/v1/rooms/${a.roomCode}`, { method: "GET", token: a.authToken })).body;
  assert.match(s2.lanKey, /^[A-Za-z0-9_-]{40,}$/);
  assert.notEqual(s2.lanKey, a.lanKey, "removeDevice must rotate lanKey");

  // Device B leaving rotates lanKey again while device A remains
  const lv = await call(env, "/v1/devices/leave", {
    token: b.authToken,
    body: { roomCode: a.roomCode, deviceId: "lan-b" },
  });
  assert.equal(lv.status, 200);
  const s3 = (await call(env, `/v1/rooms/${a.roomCode}`, { method: "GET", token: a.authToken })).body;
  assert.match(s3.lanKey, /^[A-Za-z0-9_-]{40,}$/);
  assert.notEqual(s3.lanKey, s2.lanKey, "leaveRoom must rotate lanKey when peers remain");

  // Legacy room missing lanKey gets lazily upgraded and persisted across subsequent polls
  const rawRoom = JSON.parse(kv.values.get(`room:${a.roomCode}`));
  delete rawRoom.lanKey;
  kv.values.set(`room:${a.roomCode}`, JSON.stringify(rawRoom));
  const sLegacy = (await call(env, `/v1/rooms/${a.roomCode}`, { method: "GET", token: a.authToken })).body;
  assert.match(sLegacy.lanKey, /^[A-Za-z0-9_-]{40,}$/, "legacy room without lanKey must be lazily upgraded");
  const sLegacy2 = (await call(env, `/v1/rooms/${a.roomCode}`, { method: "GET", token: a.authToken })).body;
  assert.equal(sLegacy2.lanKey, sLegacy.lanKey, "lazily minted lanKey must persist across polls");

  // Legacy room poll must STILL return HTTP 200 (never 503) even when KV write quota is full!
  delete rawRoom.lanKey;
  kv.values.set(`room:${a.roomCode}`, JSON.stringify(rawRoom));
  kv.onPut = () => {
    throw new Error("KV PUT failed: 429 Too Many Requests — KV put() limit exceeded for the day");
  };
  const sQuotaPoll = await call(env, `/v1/rooms/${a.roomCode}`, { method: "GET", token: a.authToken });
  assert.equal(sQuotaPoll.status, 200, "GET /v1/rooms/:code must remain read-only safe when KV write quota is exhausted");
  assert.equal(sQuotaPoll.body.lanKey, null);
  kv.onPut = null;
}

// 6. Future-clock poisoned observedAt (>10 min ahead of server clock) self-heals on updateDevice & sendAlert
{
  resetRuntimeStateForTests();
  const kv = new HookableKv();
  const env = { CHARGE_ROOMS: kv };
  const a = (await call(env, "/v1/rooms", { body: { deviceId: "clk-a", deviceName: "Phone" } })).body;
  const b = (await call(env, "/v1/rooms/join", { body: { roomCode: a.roomCode, deviceId: "clk-b", deviceName: "Tab" } })).body;

  const now = Date.now();
  // Seed the ACTUAL Worker state key (`state:<room>:<device>`) with observedAt 2 hours in the future
  kv.values.set(
    `state:${a.roomCode}:clk-a`,
    JSON.stringify({
      id: "clk-a",
      name: "Phone",
      threshold: 95,
      batteryLevel: 34,
      charging: true,
      lastSeen: now - 30 * 60_000,
      observedAt: now + 2 * 60 * 60_000,
      sessionId: "old-s",
      stoppedSessions: [],
      recentEventIds: [],
    }),
  );

  // Normal update at current time MUST NOT be dropped as stale!
  const upd = await call(env, "/v1/devices/update", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "clk-a",
      deviceName: "Phone",
      batteryLevel: 96,
      threshold: 95,
      charging: true,
      sessionId: "new-s",
      observedAt: now,
    },
  });
  assert.equal(upd.status, 200);
  const poll1 = (await call(env, `/v1/rooms/${a.roomCode}`, { method: "GET", token: b.authToken })).body;
  const devA = poll1.devices.find((d) => d.id === "clk-a");
  assert.equal(devA.batteryLevel, 96, "updateDevice must self-heal future-clock poisoned observedAt");
  assert.equal(devA.sessionId, "new-s");

  // Also test sendAlert self-healing when actual state: key has future observedAt
  kv.values.set(
    `state:${a.roomCode}:clk-a`,
    JSON.stringify({
      id: "clk-a",
      name: "Phone",
      threshold: 95,
      batteryLevel: 90,
      charging: false,
      lastSeen: now - 60_000,
      observedAt: now + 3 * 60 * 60_000,
      sessionId: null,
      stoppedSessions: [],
      recentEventIds: [],
    }),
  );
  const al = await call(env, "/v1/alerts", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "clk-a",
      deviceName: "Phone",
      batteryLevel: 97,
      threshold: 95,
      charging: true,
      sessionId: "healed-s",
      observedAt: now + 500,
      eventId: "healed-e1",
    },
  });
  assert.equal(al.status, 200);
  assert.equal(al.body.queuedForPoll, 1, "sendAlert must self-heal future-clock poisoned observedAt");
}

// 7. Cloudflare KV daily write quota exhaustion returns HTTP 503 KV_QUOTA_EXCEEDED (not opaque 500)
{
  resetRuntimeStateForTests();
  const kv = new HookableKv();
  const env = { CHARGE_ROOMS: kv };
  const a = (await call(env, "/v1/rooms", { body: { deviceId: "q-a", deviceName: "Phone" } })).body;
  kv.onPut = () => {
    throw new Error("KV PUT failed: 429 Too Many Requests — KV put() limit exceeded for the day");
  };
  const res = await call(env, "/v1/devices/update", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "q-a",
      deviceName: "Phone",
      batteryLevel: 85,
      threshold: 95,
      charging: true,
      sessionId: "q-s1",
      observedAt: Date.now(),
    },
  });
  assert.equal(res.status, 503);
  assert.equal(res.body.code, "KV_QUOTA_EXCEEDED");
}

// 8. P2-2: updateDevice transitioning sessionId under KV lag MUST NOT delete an alertKey belonging to the NEW sessionId
{
  resetRuntimeStateForTests();
  const kv = new HookableKv();
  const env = { CHARGE_ROOMS: kv };
  const a = (await call(env, "/v1/rooms", { body: { deviceId: "lag-a", deviceName: "Phone" } })).body;
  const b = (await call(env, "/v1/rooms/join", { body: { roomCode: a.roomCode, deviceId: "lag-b", deviceName: "Tab" } })).body;

  const now = Date.now();
  // Seed ACTUAL state: key still showing old session s1 (simulating 60s KV eventual consistency lag)
  kv.values.set(
    `state:${a.roomCode}:lag-a`,
    JSON.stringify({
      id: "lag-a",
      name: "Phone",
      threshold: 95,
      batteryLevel: 95,
      charging: true,
      lastSeen: now - 5_000,
      observedAt: now - 5_000,
      sessionId: "s1",
      hasThresholdAlert: false,
      stoppedSessions: [],
      recentEventIds: [],
    }),
  );
  // Meanwhile alertKey already holds the NEW session s2 alert!
  kv.values.set(
    `alert:${a.roomCode}:lag-a`,
    JSON.stringify({
      eventId: "s2:e1",
      sourceDeviceId: "lag-a",
      sourceDeviceName: "Phone",
      batteryLevel: 97,
      threshold: 95,
      sessionId: "s2",
      observedAt: now,
      testAlert: false,
      alertKind: "threshold",
      createdAt: now,
    }),
  );

  // updateDevice arrives with sessionId s2 (seeing previousState.sessionId === "s1" != "s2")
  const upd = await call(env, "/v1/devices/update", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "lag-a",
      deviceName: "Phone",
      batteryLevel: 97,
      threshold: 95,
      charging: true,
      sessionId: "s2",
      observedAt: now + 100,
    },
  });
  assert.equal(upd.status, 200);
  const poll = (await call(env, `/v1/rooms/${a.roomCode}`, { method: "GET", token: b.authToken })).body;
  assert.equal(poll.activeAlerts.length, 1, "alertKey belonging to new sessionId s2 must NOT be deleted during session transition");
  assert.equal(poll.activeAlerts[0].eventId, "s2:e1");
  // Verify hasThresholdAlert was healed to true so a subsequent below-threshold update cleans up alertKey properly
  const savedState = JSON.parse(kv.values.get(`state:${a.roomCode}:lag-a`));
  assert.equal(savedState.hasThresholdAlert, true);
}

console.log("ChargeLink Worker v4.2 E2E & edge-case tests passed");
