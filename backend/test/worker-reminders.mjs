import assert from "node:assert/strict";
import { webcrypto } from "node:crypto";
import worker from "../src/worker.js";

globalThis.crypto ??= webcrypto;
class MemoryKv {
  values = new Map();
  async get(key) { return this.values.get(key) ?? null; }
  async put(key, value) { this.values.set(key, value); }
  async delete(key) { this.values.delete(key); }
}

// Ephemeral test identity; no real credentials and no network calls.
const key = await crypto.subtle.generateKey({ name: "RSASSA-PKCS1-v1_5", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-256" }, true, ["sign", "verify"]);
const pem = Buffer.from(await crypto.subtle.exportKey("pkcs8", key.privateKey)).toString("base64");
const env = {
  CHARGE_ROOMS: new MemoryKv(), FIREBASE_PROJECT_ID: "test-project",
  FIREBASE_CLIENT_EMAIL: "test@example.invalid", FIREBASE_PRIVATE_KEY: pem,
};
const sent = [];
globalThis.fetch = async (url, options) => {
  if (url === "https://oauth2.googleapis.com/token") return Response.json({ access_token: "fake-test-access", expires_in: 3600 });
  assert.ok(url.startsWith("https://fcm.googleapis.com/v1/projects/test-project/"));
  sent.push(JSON.parse(options.body).message);
  return Response.json({ name: "test-message" });
};
async function call(path, token, body, method = "POST") {
  const response = await worker.fetch(new Request(`https://test.invalid${path}`, {
    method, headers: { "Content-Type": "application/json", ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  }), env);
  return { status: response.status, body: await response.json() };
}
const a = (await call("/v1/rooms", null, { deviceId: "phone", deviceName: "手机" })).body;
const b = (await call("/v1/rooms/join", null, { roomCode: a.roomCode, deviceId: "tablet", deviceName: "平板" })).body;
for (const [id, account] of [["phone", a], ["tablet", b]]) {
  assert.equal((await call("/v1/devices/push-token", account.authToken, { roomCode: a.roomCode, deviceId: id, fcmToken: `fake-test-token-long-enough-for-${id}` })).status, 200);
}
const now = Date.now();
const update = (id, account, overrides) => call("/v1/devices/update", account.authToken, {
  roomCode: a.roomCode, deviceId: id, deviceName: id, threshold: 95,
  protocolVersion: 2, monitorEnabled: true, ...overrides,
});
await Promise.all([
  update("phone", a, { batteryLevel: 97, charging: true, sessionId: "cycle-a", observedAt: now }),
  update("tablet", b, { batteryLevel: 60, charging: false, observedAt: now }),
]);
assert.equal(sent.length, 0, "idle state updates must not wake the other device");
const room = () => call(`/v1/rooms/${a.roomCode}`, a.authToken, undefined, "GET");
let status = (await room()).body;
assert.equal(status.protocolVersion, 3);
assert.equal(status.devices.find(d => d.id === "phone").batteryLevel, 97);
assert.equal(status.devices.find(d => d.id === "tablet").batteryLevel, 60);
assert.ok(status.devices.every(d => !("authHash" in d) && !("fcmToken" in d)));
const alert = overrides => call("/v1/alerts", a.authToken, {
  roomCode: a.roomCode, deviceId: "phone", deviceName: "手机", batteryLevel: 97,
  threshold: 95, charging: true, sessionId: "cycle-a", observedAt: now + 1,
  eventId: "reminder-1", protocolVersion: 3, ...overrides,
});
assert.equal((await alert()).body.sent, 1);
assert.ok(![...env.CHARGE_ROOMS.values.keys()].some(k => k.startsWith("event:")), "event dedup must not create separate KV keys");
assert.equal(sent[0].token, "fake-test-token-long-enough-for-tablet", "charging source must not notify itself");
assert.equal(sent[0].notification, undefined, "app must validate data before displaying it");
assert.equal(sent[0].android.ttl, "45s");
assert.equal((await alert()).body.duplicate, true);
assert.equal(sent.length, 1);
assert.equal((await alert({ observedAt: now + 2, eventId: "reminder-2" })).body.sent, 1);

await update("phone", a, { batteryLevel: 97, charging: false, sessionId: null, stoppedSessionIds: ["cycle-a"], observedAt: now + 10 });
const stop = sent.at(-1);
assert.equal(stop.data.type, "charge_stopped");
assert.equal(stop.data.sessionId, "cycle-a");
assert.equal(stop.token, "fake-test-token-long-enough-for-tablet");
assert.equal(stop.android.collapse_key, sent[0].android.collapse_key, "stop must replace a queued reminder");
assert.equal((await alert({ observedAt: now + 9, eventId: "delayed-1" })).body.sent, 0);
assert.equal((await alert({ observedAt: now + 11, eventId: "delayed-2" })).body.reason, "charging_cycle_stopped");
await update("phone", a, { batteryLevel: 97, charging: true, sessionId: "cycle-a", observedAt: now + 8 });
assert.equal((await room()).body.devices.find(d => d.id === "phone").charging, false);
const count = sent.length;
await update("phone", a, { batteryLevel: 96, charging: false, observedAt: now + 12 });
assert.equal(sent.length, count, "unchanged unplugged reports must not send stop pushes");
assert.equal((await alert({ sessionId: null, charging: false, testAlert: true, eventId: "test-manual", observedAt: now + 13 })).body.sent, 1);
assert.equal((await room()).body.devices.find(d => d.id === "phone").charging, false, "testing must not fake a charging state");

await update("phone", a, { batteryLevel: 97, charging: true, sessionId: "cycle-b", observedAt: now + 20 });
assert.equal((await alert({ sessionId: "cycle-b", observedAt: now + 21, eventId: "new-cycle" })).body.sent, 1);
assert.equal((await alert({ sessionId: "cycle-b", charging: false, observedAt: now + 22, eventId: "no-power" })).body.sent, 0);
assert.equal((await alert({ batteryLevel: 80, threshold: 95, eventId: "below" })).body.sent, 0);
assert.equal((await call("/v1/devices/update", b.authToken, { roomCode: a.roomCode, deviceId: "phone", deviceName: "wrong" })).status, 401);
assert.equal((await call("/v1/alerts", null, { roomCode: a.roomCode, deviceId: "phone", eventId: "unauth" })).status, 401);
await update("phone", a, { batteryLevel: 97, charging: true, monitorEnabled: false, stoppedSessionIds: ["cycle-b"], observedAt: now + 30 });
assert.equal((await room()).body.devices.find(d => d.id === "phone").charging, false, "pausing monitoring must stop remote reminders");

// Cross-platform Android <-> iOS interoperability tests
const invite = (await call("/v1/rooms/invite", a.authToken, { roomCode: a.roomCode, deviceId: "phone" })).body;
const ios = (await call("/v1/rooms/join", null, {
  roomCode: invite.inviteCode,
  deviceId: "iphone-16",
  deviceName: "My iPhone",
  deviceIcon: "iphone",
  platform: "ios",
})).body;
assert.equal(
  (await call("/v1/devices/push-token", ios.authToken, {
    roomCode: a.roomCode,
    deviceId: "iphone-16",
    fcmToken: "fake-ios-fcm-token-long-enough-for-apns",
    platform: "ios",
  })).status,
  200,
);
const crossRoom = (await room()).body;
assert.equal(crossRoom.devices.find(d => d.id === "iphone-16").platform, "ios");

// Android charges -> iPhone receives Time-Sensitive APNs payload while tablet receives Android data-only payload
const beforeCrossCount = sent.length;
await update("phone", a, { batteryLevel: 96, charging: true, monitorEnabled: true, sessionId: "cycle-cross", observedAt: now + 40 });
assert.equal((await alert({ sessionId: "cycle-cross", batteryLevel: 96, observedAt: now + 41, eventId: "cross-1" })).body.sent, 2);
const crossMessages = sent.slice(beforeCrossCount);
const iosMsg = crossMessages.find(m => m.token === "fake-ios-fcm-token-long-enough-for-apns");
const androidMsg = crossMessages.find(m => m.token === "fake-test-token-long-enough-for-tablet");
assert.ok(iosMsg.apns?.payload?.aps?.alert, "iOS target must receive APNs alert payload");
assert.equal(iosMsg.apns.payload.aps["interruption-level"], "time-sensitive");
assert.equal(iosMsg.apns.payload.aps.category, "CHARGE_ALERT");
assert.equal(androidMsg.notification, undefined, "Android target must stay data-only");
assert.equal(androidMsg.android.priority, "HIGH");

// iPhone triggers Apple Shortcuts lock-screen automation -> Android devices receive alert, then disconnect cancels
const beforeShortcutCount = sent.length;
const shortcutAlert = await call("/v1/shortcuts/battery", ios.authToken, {
  roomCode: a.roomCode,
  deviceId: "iphone-16",
  deviceName: "My iPhone",
  batteryLevel: 90,
  threshold: 85,
  charging: true,
  event: "threshold",
});
assert.equal(shortcutAlert.status, 200);
assert.equal(shortcutAlert.body.action, "alerted");
assert.equal(shortcutAlert.body.sent, 2);
const shortcutSent = sent.slice(beforeShortcutCount);
assert.ok(shortcutSent.every(m => m.data.sourceDeviceId === "iphone-16" && m.token !== "fake-ios-fcm-token-long-enough-for-apns"));

const beforeStopShortcut = sent.length;
const shortcutStop = await call("/v1/shortcuts/battery", ios.authToken, {
  roomCode: a.roomCode,
  deviceId: "iphone-16",
  batteryLevel: 90,
  charging: false,
  event: "disconnected",
});
assert.equal(shortcutStop.status, 200);
assert.equal(shortcutStop.body.action, "stopped");
assert.ok(sent.slice(beforeStopShortcut).every(m => m.data.type === "charge_stopped"));

// Shortcut threshold event below threshold must NOT alert peers
const beforeBelowShortcut = sent.length;
const belowShortcut = await call("/v1/shortcuts/battery", ios.authToken, {
  roomCode: a.roomCode,
  deviceId: "iphone-16",
  deviceName: "My iPhone",
  batteryLevel: 70,
  threshold: 85,
  charging: true,
  event: "threshold",
});
assert.equal(belowShortcut.status, 200);
assert.equal(belowShortcut.body.action, "updated");
assert.equal(sent.length, beforeBelowShortcut);

// Long deviceId (>55 chars) must hash apns-collapse-id to <= 64 bytes
const longInvite = (await call("/v1/rooms/invite", a.authToken, { roomCode: a.roomCode, deviceId: "phone" })).body;
const longId = "very-long-device-identifier-exceeding-fifty-five-characters-123456";
const longDev = (await call("/v1/rooms/join", null, {
  roomCode: longInvite.inviteCode,
  deviceId: longId,
  deviceName: "Long ID Device",
  platform: "android",
})).body;
const beforeLongAlert = sent.length;
await call("/v1/devices/update", longDev.authToken, {
  roomCode: a.roomCode,
  deviceId: longId,
  deviceName: "Long ID Device",
  batteryLevel: 95,
  threshold: 90,
  charging: true,
  monitorEnabled: true,
  sessionId: "long-cycle-1",
  observedAt: now + 60,
});
assert.equal((await call("/v1/alerts", longDev.authToken, {
  roomCode: a.roomCode,
  deviceId: longId,
  deviceName: "Long ID Device",
  batteryLevel: 95,
  threshold: 90,
  charging: true,
  sessionId: "long-cycle-1",
  observedAt: now + 61,
  eventId: "long-alert-1",
})).body.sent, 3);
const longIosMsg = sent.slice(beforeLongAlert).find(m => m.token === "fake-ios-fcm-token-long-enough-for-apns");
assert.ok(Buffer.byteLength(longIosMsg.apns.headers["apns-collapse-id"], "utf8") <= 64);

// FCM generic 404 (not UNREGISTERED) must preserve push tokens; UNREGISTERED must prune only that token
const origFetch = globalThis.fetch;
let fcmMode = "generic404";
globalThis.fetch = async (url, options) => {
  if (url === "https://oauth2.googleapis.com/token") return Response.json({ access_token: "fake-test-access", expires_in: 3600 });
  const msg = JSON.parse(options.body).message;
  if (msg.token === "fake-ios-fcm-token-long-enough-for-apns") {
    if (fcmMode === "generic404") {
      return Response.json({ error: { code: 404, status: "NOT_FOUND", message: "transient" } }, { status: 404 });
    }
    return Response.json({
      error: {
        code: 404,
        status: "NOT_FOUND",
        details: [{ "@type": "type.googleapis.com/google.firebase.fcm.v1.FcmError", errorCode: "UNREGISTERED" }],
      },
    }, { status: 404 });
  }
  return Response.json({ name: "test-message" });
};
await call("/v1/alerts", a.authToken, {
  roomCode: a.roomCode, deviceId: "phone", deviceName: "手机", batteryLevel: 97,
  threshold: 95, charging: true, sessionId: "cycle-fcm-test", observedAt: now + 70, eventId: "fcm-generic-404",
});
assert.equal((await room()).body.devices.find(d => d.id === "iphone-16").pushReady, true, "generic 404 must not wipe push token");

fcmMode = "unregistered";
await call("/v1/alerts", a.authToken, {
  roomCode: a.roomCode, deviceId: "phone", deviceName: "手机", batteryLevel: 97,
  threshold: 95, charging: true, sessionId: "cycle-fcm-test", observedAt: now + 71, eventId: "fcm-unregistered",
});
assert.equal((await room()).body.devices.find(d => d.id === "iphone-16").pushReady, false, "UNREGISTERED must prune stale push token");
globalThis.fetch = origFetch;

// Concurrent same-session charging updateDevice bumping observedAt ahead of sendAlert must NOT drop activeAlert
await call("/v1/devices/update", a.authToken, {
  roomCode: a.roomCode,
  deviceId: "phone",
  deviceName: "手机",
  batteryLevel: 98,
  threshold: 95,
  charging: true,
  monitorEnabled: true,
  sessionId: "cycle-race-test",
  observedAt: now + 200,
});
const racedAlert = await call("/v1/alerts", a.authToken, {
  roomCode: a.roomCode,
  deviceId: "phone",
  deviceName: "手机",
  batteryLevel: 97,
  threshold: 95,
  charging: true,
  sessionId: "cycle-race-test",
  observedAt: now + 195, // arrived slightly after updateDevice bumped observedAt to +200
  eventId: "race-alert-1",
});
assert.equal(racedAlert.status, 200);
const roomAfterRace = (await call(`/v1/rooms/${a.roomCode}`, b.authToken, undefined, "GET")).body;
const raceFeed = roomAfterRace.activeAlerts.find(al => al.sourceDeviceId === "phone");
assert.ok(raceFeed && raceFeed.eventId === "race-alert-1", "same-session alert must be preserved despite concurrent updateDevice");
assert.equal(raceFeed.batteryLevel, 98, "battery level must stay at the highest observed value (98%)");

console.log("ChargeLink Android + iOS cross-platform reminder tests passed");
