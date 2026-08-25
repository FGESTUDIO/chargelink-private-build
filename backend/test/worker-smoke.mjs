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

const env = { CHARGE_ROOMS: new MemoryKv() };

async function call(path, { method = "POST", token, body } = {}) {
  const headers = {};
  if (token) headers.Authorization = `Bearer ${token}`;
  if (body) headers["Content-Type"] = "application/json";
  const request = new Request(`https://charge-link.test${path}`, {
    method,
    headers,
    body: body ? JSON.stringify(body) : undefined,
  });
  const response = await worker.fetch(request, env);
  return { status: response.status, body: await response.json() };
}

const created = await call("/v1/rooms", {
  body: { deviceId: "device-1", deviceName: "主手机" },
});
assert.equal(created.status, 201);
assert.match(created.body.roomCode, /^[23456789A-HJ-NP-Z]{8}$/);

const joined = await call("/v1/rooms/join", {
  body: { roomCode: created.body.roomCode, deviceId: "device-2", deviceName: "平板" },
});
assert.equal(joined.status, 200);

const room = await call(`/v1/rooms/${created.body.roomCode}`, {
  method: "GET",
  token: created.body.authToken,
});
assert.equal(room.status, 200);
assert.equal(room.body.devices.length, 2);
assert.ok(room.body.devices.every((device) => !("authHash" in device)));

const alert = await call("/v1/alerts", {
  token: created.body.authToken,
  body: {
    roomCode: created.body.roomCode,
    deviceId: "device-1",
    deviceName: "主手机",
    batteryLevel: 95,
    threshold: 95,
    eventId: "session-1",
  },
});
assert.equal(alert.status, 200);
assert.equal(alert.body.sent, 0);
assert.equal(alert.body.reason, "no_registered_targets");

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

const configuredTargetAlert = await call("/v1/alerts", {
  token: created.body.authToken,
  body: {
    roomCode: created.body.roomCode,
    deviceId: "device-1",
    deviceName: "主手机",
    batteryLevel: 96,
    threshold: 95,
    eventId: "session-2",
  },
});
assert.equal(configuredTargetAlert.status, 500);
assert.match(configuredTargetAlert.body.error, /Firebase 推送配置/);

const configuredStatusRefresh = await call("/v1/status-requests", {
  token: created.body.authToken,
  body: {
    roomCode: created.body.roomCode,
    deviceId: "device-1",
    requestId: "refresh-2",
  },
});
assert.equal(configuredStatusRefresh.status, 500);
assert.match(configuredStatusRefresh.body.error, /Firebase 推送配置/);

const left = await call("/v1/devices/leave", {
  token: joined.body.authToken,
  body: { roomCode: created.body.roomCode, deviceId: "device-2" },
});
assert.equal(left.status, 200);

const rejoined = await call("/v1/rooms/join", {
  body: { roomCode: created.body.roomCode, deviceId: "device-3", deviceName: "备用平板" },
});
assert.equal(rejoined.status, 200);

console.log("ChargeLink Worker smoke test passed");
