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

console.log("ChargeLink Worker v4 E2E & edge-case tests passed");
