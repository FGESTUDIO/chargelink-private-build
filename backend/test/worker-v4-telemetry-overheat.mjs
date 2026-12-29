import assert from "node:assert/strict";
import { webcrypto } from "node:crypto";
import worker, { resetRuntimeStateForTests } from "../src/worker.js";

globalThis.crypto ??= webcrypto;

class MemoryKv {
  values = new Map();
  async get(key) {
    return this.values.get(key) ?? null;
  }
  async put(key, value) {
    this.values.set(key, value);
  }
  async delete(key) {
    this.values.delete(key);
  }
}

async function call(env, path, { method = "POST", token, body, ip = "198.51.100.77" } = {}) {
  const headers = { "CF-Connecting-IP": ip };
  if (token) headers.Authorization = `Bearer ${token}`;
  if (body !== undefined) headers["Content-Type"] = "application/json";
  const res = await worker.fetch(
    new Request(`https://v4.chargelink.test${path}`, {
      method,
      headers,
      body: body !== undefined ? JSON.stringify(body) : undefined,
    }),
    env,
  );
  return { status: res.status, body: await res.json() };
}

// 1. Telemetry upload: temperatureC & etaMinutes stored and returned to peers, etaMinutes cleared on unplug
{
  resetRuntimeStateForTests();
  const kv = new MemoryKv();
  const env = { CHARGE_ROOMS: kv };

  const a = (await call(env, "/v1/rooms", { body: { deviceId: "phone", deviceName: "HONOR Magic" } })).body;
  const b = (await call(env, "/v1/rooms/join", { body: { roomCode: a.roomCode, deviceId: "pad", deviceName: "HONOR Pad" } })).body;

  const t0 = Date.now();
  const upd = await call(env, "/v1/devices/update", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "phone",
      deviceName: "HONOR Magic",
      batteryLevel: 76,
      threshold: 95,
      charging: true,
      sessionId: "sess-v4-1",
      observedAt: t0,
      temperatureC: 37.46,
      etaMinutes: 19,
    },
  });
  assert.equal(upd.status, 200);

  const room1 = (await call(env, `/v1/rooms/${a.roomCode}`, { method: "GET", token: b.authToken })).body;
  const phone1 = room1.devices.find((d) => d.id === "phone");
  assert.equal(phone1.temperatureC, 37.5, "temperatureC should round to 1 decimal place");
  assert.equal(phone1.etaMinutes, 19);

  // Unplug clears etaMinutes while preserving latest temperatureC
  const unplug = await call(env, "/v1/devices/update", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "phone",
      deviceName: "HONOR Magic",
      batteryLevel: 77,
      threshold: 95,
      charging: false,
      sessionId: null,
      stoppedSessionIds: ["sess-v4-1"],
      observedAt: t0 + 1000,
      temperatureC: 36.1,
    },
  });
  assert.equal(unplug.status, 200);

  const room2 = (await call(env, `/v1/rooms/${a.roomCode}`, { method: "GET", token: b.authToken })).body;
  const phone2 = room2.devices.find((d) => d.id === "phone");
  assert.equal(phone2.etaMinutes, null, "etaMinutes must clear on unplug");
  assert.equal(phone2.temperatureC, 36.1);
}

// 2. Overheat alert: isolated KV key, coexists with threshold alert, works below threshold %, cleared on unplug
{
  resetRuntimeStateForTests();
  const kv = new MemoryKv();
  const env = { CHARGE_ROOMS: kv };

  const a = (await call(env, "/v1/rooms", { body: { deviceId: "phone", deviceName: "HONOR Magic" } })).body;
  const b = (await call(env, "/v1/rooms/join", { body: { roomCode: a.roomCode, deviceId: "pad", deviceName: "HONOR Pad" } })).body;

  const t0 = Date.now();
  // Charging at 68% (< threshold 95%), temperature 43.8C -> overheat alert MUST be accepted
  await call(env, "/v1/devices/update", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "phone",
      deviceName: "HONOR Magic",
      batteryLevel: 68,
      threshold: 95,
      charging: true,
      sessionId: "sess-hot-1",
      observedAt: t0,
      temperatureC: 43.8,
      etaMinutes: 25,
    },
  });

  const hotAlert = await call(env, "/v1/alerts", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "phone",
      deviceName: "HONOR Magic",
      batteryLevel: 68,
      threshold: 95,
      charging: true,
      sessionId: "sess-hot-1",
      observedAt: t0 + 10,
      eventId: "overheat-sess-hot-1-1",
      alertKind: "overheat",
      temperatureC: 43.8,
    },
  });
  assert.equal(hotAlert.status, 200);
  assert.equal(hotAlert.body.queuedForPoll, 1);
  assert.ok(kv.values.has(`overheat:${a.roomCode}:phone`), "overheat alert must use dedicated overheat: KV key");

  // Also hit threshold 95% -> BOTH threshold and overheat alerts coexist in activeAlerts
  await call(env, "/v1/devices/update", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "phone",
      deviceName: "HONOR Magic",
      batteryLevel: 96,
      threshold: 95,
      charging: true,
      sessionId: "sess-hot-1",
      observedAt: t0 + 2000,
      temperatureC: 44.1,
    },
  });
  const threshAlert = await call(env, "/v1/alerts", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "phone",
      deviceName: "HONOR Magic",
      batteryLevel: 96,
      threshold: 95,
      charging: true,
      sessionId: "sess-hot-1",
      observedAt: t0 + 2010,
      eventId: "sess-hot-1:thresh",
      alertKind: "threshold",
      temperatureC: 44.1,
    },
  });
  assert.equal(threshAlert.status, 200);

  const pollBoth = (await call(env, `/v1/rooms/${a.roomCode}`, { method: "GET", token: b.authToken })).body;
  const kinds = pollBoth.activeAlerts.map((x) => x.alertKind).sort();
  assert.deepEqual(kinds, ["overheat", "threshold"], "both overheat and threshold alerts should coexist");
  const polledHot = pollBoth.activeAlerts.find((x) => x.alertKind === "overheat");
  assert.equal(polledHot.temperatureC, 43.8);

  // Unplug deletes BOTH alert: and overheat: KV keys and blocks subsequent stale overheat alerts
  await call(env, "/v1/devices/update", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "phone",
      deviceName: "HONOR Magic",
      batteryLevel: 96,
      threshold: 95,
      charging: false,
      sessionId: null,
      stoppedSessionIds: ["sess-hot-1"],
      observedAt: t0 + 5000,
      temperatureC: 43.5,
    },
  });
  assert.ok(!kv.values.has(`overheat:${a.roomCode}:phone`), "unplug must delete overheat: KV key");
  assert.ok(!kv.values.has(`alert:${a.roomCode}:phone`), "unplug must delete alert: KV key");

  const staleHot = await call(env, "/v1/alerts", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "phone",
      deviceName: "HONOR Magic",
      batteryLevel: 96,
      threshold: 95,
      charging: true,
      sessionId: "sess-hot-1",
      observedAt: t0 + 5001,
      eventId: "overheat-late-after-unplug",
      alertKind: "overheat",
      temperatureC: 44.0,
    },
  });
  assert.equal(staleHot.body.reason, "charging_cycle_stopped");
}

// 3. Invalid telemetry inputs are rejected cleanly with 400
{
  resetRuntimeStateForTests();
  const kv = new MemoryKv();
  const env = { CHARGE_ROOMS: kv };
  const a = (await call(env, "/v1/rooms", { body: { deviceId: "phone", deviceName: "HONOR Magic" } })).body;

  const badTemp = await call(env, "/v1/devices/update", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "phone",
      deviceName: "HONOR Magic",
      batteryLevel: 50,
      threshold: 95,
      charging: true,
      temperatureC: 150,
    },
  });
  assert.equal(badTemp.status, 400);

  const badEta = await call(env, "/v1/devices/update", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "phone",
      deviceName: "HONOR Magic",
      batteryLevel: 50,
      threshold: 95,
      charging: true,
      etaMinutes: -5,
    },
  });
  assert.equal(badEta.status, 400);
}

// 4. leaveRoom and removeDevice clean up overheatAlertKey
{
  resetRuntimeStateForTests();
  const kv = new MemoryKv();
  const env = { CHARGE_ROOMS: kv };
  const a = (await call(env, "/v1/rooms", { body: { deviceId: "phone", deviceName: "Phone" } })).body;
  const b = (await call(env, "/v1/rooms/join", { body: { roomCode: a.roomCode, deviceId: "pad", deviceName: "Pad" } })).body;
  const t0 = Date.now();

  await call(env, "/v1/alerts", {
    token: b.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "pad",
      deviceName: "Pad",
      batteryLevel: 70,
      threshold: 95,
      charging: true,
      sessionId: "pad-hot",
      observedAt: t0,
      eventId: "pad-hot-1",
      alertKind: "overheat",
      temperatureC: 45.2,
    },
  });
  assert.ok(kv.values.has(`overheat:${a.roomCode}:pad`));

  await call(env, "/v1/devices/remove", {
    token: a.authToken,
    body: { roomCode: a.roomCode, deviceId: "phone", targetDeviceId: "pad" },
  });
  assert.ok(!kv.values.has(`overheat:${a.roomCode}:pad`), "removeDevice must delete overheat: KV key");
}

console.log("worker-v4-telemetry-overheat: ALL PASSED");
