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
assert.equal(status.protocolVersion, 2);
assert.equal(status.devices.find(d => d.id === "phone").batteryLevel, 97);
assert.equal(status.devices.find(d => d.id === "tablet").batteryLevel, 60);
assert.ok(status.devices.every(d => !("authHash" in d) && !("fcmToken" in d)));
const alert = overrides => call("/v1/alerts", a.authToken, {
  roomCode: a.roomCode, deviceId: "phone", deviceName: "手机", batteryLevel: 97,
  threshold: 95, charging: true, sessionId: "cycle-a", observedAt: now + 1,
  eventId: "reminder-1", protocolVersion: 2, ...overrides,
});
assert.equal((await alert()).body.sent, 1);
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
console.log("ChargeLink reminder integration tests passed");
