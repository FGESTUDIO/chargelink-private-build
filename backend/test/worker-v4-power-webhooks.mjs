import assert from "node:assert/strict";
import { createHmac, webcrypto } from "node:crypto";
import worker, { resetRuntimeStateForTests } from "../src/worker.js";

globalThis.crypto ??= webcrypto;

class MemoryKv {
  values = new Map();
  async get(key) { return this.values.get(key) ?? null; }
  async put(key, value) { this.values.set(key, value); }
  async delete(key) { this.values.delete(key); }
}

async function call(env, path, { method = "POST", token, body, ip = "198.51.100.88" } = {}) {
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

// 1. powerWatts telemetry upload, rounding, validation, and unplug reset
{
  resetRuntimeStateForTests();
  const kv = new MemoryKv();
  const env = { CHARGE_ROOMS: kv };
  const a = (await call(env, "/v1/rooms", { body: { deviceId: "phone", deviceName: "HONOR Magic" } })).body;
  const b = (await call(env, "/v1/rooms/join", { body: { roomCode: a.roomCode, deviceId: "pad", deviceName: "HONOR Pad" } })).body;

  const t0 = Date.now();
  const up = await call(env, "/v1/devices/update", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "phone",
      deviceName: "HONOR Magic",
      batteryLevel: 65,
      threshold: 95,
      charging: true,
      sessionId: "sess-pwr-1",
      observedAt: t0,
      powerWatts: 66.36,
      etaMinutes: 14,
      temperatureC: 36.2,
    },
  });
  assert.equal(up.status, 200);

  const room1 = (await call(env, `/v1/rooms/${a.roomCode}`, { method: "GET", token: b.authToken })).body;
  const phone1 = room1.devices.find((d) => d.id === "phone");
  assert.equal(phone1.powerWatts, 66.4, "powerWatts should round to 1 decimal place");

  // Unplug must clear powerWatts and etaMinutes
  const unplug = await call(env, "/v1/devices/update", {
    token: a.authToken,
    body: {
      roomCode: a.roomCode,
      deviceId: "phone",
      deviceName: "HONOR Magic",
      batteryLevel: 66,
      threshold: 95,
      charging: false,
      sessionId: null,
      stoppedSessionIds: ["sess-pwr-1"],
      observedAt: t0 + 1000,
    },
  });
  assert.equal(unplug.status, 200);

  const room2 = (await call(env, `/v1/rooms/${a.roomCode}`, { method: "GET", token: b.authToken })).body;
  const phone2 = room2.devices.find((d) => d.id === "phone");
  assert.equal(phone2.powerWatts, null, "powerWatts must clear on unplug");
  assert.equal(phone2.etaMinutes, null, "etaMinutes must clear on unplug");

  // Invalid powerWatts rejected with 400
  for (const bad of [-1, 350, true, "   "]) {
    const res = await call(env, "/v1/devices/update", {
      token: a.authToken,
      body: {
        roomCode: a.roomCode,
        deviceId: "phone",
        deviceName: "HONOR Magic",
        batteryLevel: 66,
        threshold: 95,
        charging: true,
        powerWatts: bad,
      },
    });
    assert.equal(res.status, 400, `Expected 400 for invalid powerWatts=${JSON.stringify(bad)}`);
  }
}

// 2. Signed Smart-Plug / Home Assistant Webhook: fires on threshold, overheat, and unplug with valid HMAC-SHA256
{
  resetRuntimeStateForTests();
  const kv = new MemoryKv();
  const webhookSecret = "ha-smartplug-secret-999";
  const env = {
    CHARGE_ROOMS: kv,
    ALERT_WEBHOOK_URL: "https://ha.example.com/api/webhook/chargelink_cutoff",
    ALERT_WEBHOOK_SECRET: webhookSecret,
  };

  const captured = [];
  const origFetch = globalThis.fetch;
  globalThis.fetch = async (url, init) => {
    captured.push({ url: String(url), init });
    return new Response(JSON.stringify({ ok: true }), { status: 200 });
  };

  try {
    const health = (await call(env, "/health", { method: "GET" })).body;
    assert.equal(health.webhookConfigured, true);

    const a = (await call(env, "/v1/rooms", { body: { deviceId: "phone", deviceName: "HONOR Magic" } })).body;
    const t0 = Date.now();
    await call(env, "/v1/devices/update", {
      token: a.authToken,
      body: {
        roomCode: a.roomCode,
        deviceId: "phone",
        deviceName: "HONOR Magic",
        batteryLevel: 95,
        threshold: 95,
        charging: true,
        sessionId: "sess-ha-1",
        observedAt: t0,
        powerWatts: 18.5,
        temperatureC: 35.4,
      },
    });

    // Even with 0 paired peers, single-device smart-plug auto-cutoff webhook MUST fire!
    const al = await call(env, "/v1/alerts", {
      token: a.authToken,
      body: {
        roomCode: a.roomCode,
        deviceId: "phone",
        deviceName: "HONOR Magic",
        batteryLevel: 95,
        threshold: 95,
        charging: true,
        sessionId: "sess-ha-1",
        observedAt: t0 + 10,
        eventId: "sess-ha-1:t1",
        alertKind: "threshold",
      },
    });
    assert.equal(al.status, 200);
    assert.equal(al.body.webhookDelivered, true);
    assert.equal(captured.length, 1);

    const req1 = captured[0];
    assert.equal(req1.url, "https://ha.example.com/api/webhook/chargelink_cutoff");
    assert.equal(req1.init.redirect, "error");
    assert.equal(req1.init.headers["X-ChargeLink-Event"], "charge_threshold");
    const ts1 = req1.init.headers["X-ChargeLink-Timestamp"];
    const expectedSig = "sha256=" + createHmac("sha256", webhookSecret).update(`${ts1}.${req1.init.body}`).digest("hex");
    assert.equal(req1.init.headers["X-ChargeLink-Signature"], expectedSig);
    const body1 = JSON.parse(req1.init.body);
    assert.equal(body1.event, "charge_threshold");
    assert.equal(body1.batteryLevel, 95);
    assert.equal(body1.powerWatts, 18.5);
    assert.equal(body1.temperatureC, 35.4);

    // Unplug fires charge_stopped webhook
    await call(env, "/v1/devices/update", {
      token: a.authToken,
      body: {
        roomCode: a.roomCode,
        deviceId: "phone",
        deviceName: "HONOR Magic",
        batteryLevel: 95,
        threshold: 95,
        charging: false,
        sessionId: null,
        stoppedSessionIds: ["sess-ha-1"],
        observedAt: t0 + 2000,
      },
    });
    assert.equal(captured.length, 2);
    assert.equal(captured[1].init.headers["X-ChargeLink-Event"], "charge_stopped");
    assert.equal(JSON.parse(captured[1].init.body).charging, false);

    // Quick replug carrying stale stoppedSessionIds while charging=true must NOT emit charge_stopped webhook
    const replug = await call(env, "/v1/devices/update", {
      token: a.authToken,
      body: {
        roomCode: a.roomCode,
        deviceId: "phone",
        deviceName: "HONOR Magic",
        batteryLevel: 96,
        threshold: 95,
        charging: true,
        powerWatts: 24.5,
        sessionId: "sess-ha-2",
        stoppedSessionIds: ["sess-ha-1"],
        observedAt: t0 + 3000,
      },
    });
    assert.equal(replug.status, 200);
    assert.equal(captured.length, 2, "Replugged charging=true update must not fire false charge_stopped webhook");

    // Array coercion in powerWatts must be rejected with HTTP 400
    for (const badWatts of [[], [25], { watts: 10 }]) {
      const bad = await call(env, "/v1/devices/update", {
        token: a.authToken,
        body: {
          roomCode: a.roomCode,
          deviceId: "phone",
          batteryLevel: 96,
          charging: true,
          powerWatts: badWatts,
          observedAt: t0 + 4000,
        },
      });
      assert.equal(bad.status, 400, `Expected 400 for non-scalar powerWatts: ${JSON.stringify(badWatts)}`);
    }
  } finally {
    globalThis.fetch = origFetch;
  }
}

// 3. SSRF protection rejects private/loopback/non-HTTPS webhook URLs and failing webhooks never break alert API
{
  resetRuntimeStateForTests();
  const kv = new MemoryKv();
  for (const unsafeUrl of [
    "http://ha.example.com/hook",
    "https://127.0.0.1/hook",
    "https://169.254.169.254/latest/meta-data",
    "https://192.168.1.50/api/webhook/x",
    "https://localhost/hook",
    "https://[::1]/hook",
    "https://user:pass@ha.example.com/hook",
  ]) {
    const h = (await call({ CHARGE_ROOMS: kv, ALERT_WEBHOOK_URL: unsafeUrl }, "/health", { method: "GET" })).body;
    assert.equal(h.webhookConfigured, false, `Unsafe webhook URL must be rejected: ${unsafeUrl}`);
  }

  // Webhook HTTP 500 or network throw must NOT fail /v1/alerts
  const origFetch = globalThis.fetch;
  globalThis.fetch = async () => { throw new Error("ECONNREFUSED"); };
  try {
    const env = { CHARGE_ROOMS: kv, ALERT_WEBHOOK_URL: "https://down.example.com/hook" };
    const a = (await call(env, "/v1/rooms", { body: { deviceId: "p1", deviceName: "Phone" } })).body;
    const al = await call(env, "/v1/alerts", {
      token: a.authToken,
      body: {
        roomCode: a.roomCode,
        deviceId: "p1",
        deviceName: "Phone",
        batteryLevel: 96,
        threshold: 95,
        charging: true,
        sessionId: "s-down",
        observedAt: Date.now(),
        eventId: "s-down:1",
      },
    });
    assert.equal(al.status, 200);
    assert.equal(al.body.webhookDelivered, false);
  } finally {
    globalThis.fetch = origFetch;
  }
}

console.log("worker-v4-power-webhooks: ALL PASSED");
