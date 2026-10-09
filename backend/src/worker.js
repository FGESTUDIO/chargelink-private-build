const ROOM_TTL_SECONDS = 365 * 24 * 60 * 60;
const PAIRING_TTL_SECONDS = 10 * 60;
const EVENT_TTL_SECONDS = 24 * 60 * 60;
const MAX_DEVICES = 5;
const CODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";

let cachedGoogleToken = null;

export default {
  async fetch(request, env) {
    try {
      if (request.method === "OPTIONS") return new Response(null, { status: 204 });

      const url = new URL(request.url);
      if (request.method === "GET" && url.pathname === "/health") {
        return json({ ok: true, service: "charge-link-api", protocolVersion: 2 });
      }
      if (request.method === "POST" && url.pathname === "/v1/rooms") {
        return await createRoom(request, env);
      }
      if (request.method === "POST" && url.pathname === "/v1/rooms/join") {
        return await joinRoom(request, env);
      }
      if (request.method === "GET" && url.pathname.startsWith("/v1/rooms/")) {
        return await getRoom(request, env, url.pathname.slice("/v1/rooms/".length));
      }
      if (request.method === "POST" && url.pathname === "/v1/devices/update") {
        return await updateDevice(request, env);
      }
      if (request.method === "POST" && url.pathname === "/v1/devices/push-token") {
        return await registerPushToken(request, env);
      }
      if (request.method === "POST" && url.pathname === "/v1/devices/leave") {
        return await leaveRoom(request, env);
      }
      if (request.method === "POST" && url.pathname === "/v1/alerts") {
        return await sendAlert(request, env);
      }
      if (request.method === "POST" && url.pathname === "/v1/status-requests") {
        return await requestStatusRefresh(request, env);
      }

      return json({ error: "找不到这个接口" }, 404);
    } catch (error) {
      return json({ error: error?.message || "服务器发生未知错误" }, error?.status || 500);
    }
  },
};

async function createRoom(request, env) {
  const body = await readJson(request);
  const deviceId = requiredId(body.deviceId, "设备 ID");
  const deviceName = requiredName(body.deviceName);
  let roomCode;
  do {
    roomCode = randomCode(8);
  } while (await env.CHARGE_ROOMS.get(roomKey(roomCode)));

  const authToken = randomToken(32);
  const now = Date.now();
  const room = {
    code: roomCode,
    createdAt: now,
    pairingExpiresAt: now + PAIRING_TTL_SECONDS * 1000,
    pairLocked: false,
    devices: {
      [deviceId]: newDevice(deviceId, deviceName, await sha256(authToken), now),
    },
  };
  await saveRoom(env, room, PAIRING_TTL_SECONDS);
  return json({ roomCode, authToken }, 201);
}

async function joinRoom(request, env) {
  const body = await readJson(request);
  const code = normalizeRoomCode(body.roomCode);
  const deviceId = requiredId(body.deviceId, "设备 ID");
  const deviceName = requiredName(body.deviceName);
  const room = await loadRoom(env, code);

  if (room.pairLocked) throw httpError(409, "此配对码已经使用，请在第一台设备重新建立配对");
  if (Date.now() > room.pairingExpiresAt) throw httpError(410, "配对码已过期，请重新建立");
  if (Object.keys(room.devices).length >= MAX_DEVICES) throw httpError(409, "这个配对组已达到设备上限");

  const authToken = randomToken(32);
  room.devices[deviceId] = newDevice(deviceId, deviceName, await sha256(authToken), Date.now());
  room.pairLocked = true;
  await saveRoom(env, room, ROOM_TTL_SECONDS);
  return json({ roomCode: code, authToken });
}

async function getRoom(request, env, rawCode) {
  const code = normalizeRoomCode(rawCode);
  const room = await loadRoom(env, code);
  await authenticate(request, room);

  const devices = await Promise.all(
    Object.values(room.devices).map(async (device) => publicDevice(
      await loadDeviceState(env, code, device), Boolean(await loadPushToken(env, code, device)),
    )),
  );
  return json({ roomCode: code, devices, protocolVersion: 2, serverNow: Date.now() });
}

async function updateDevice(request, env) {
  const body = await readJson(request);
  const room = await loadRoom(env, normalizeRoomCode(body.roomCode));
  const device = await authenticate(request, room, body.deviceId);

  const previous = await loadDeviceState(env, room.code, device);
  const observedAt = statusRevision(body);
  const stopped = stoppedSessions(body.stoppedSessionIds);
  const ending = body.charging === false || body.monitorEnabled === false;
  const currentStop = ending && previous.charging && observedAt >= (previous.observedAt || 0);
  if (currentStop && previous.sessionId) stopped.add(previous.sessionId);
  // Immutable per-cycle tombstones cannot be overwritten by a delayed charging update.
  await Promise.all([...stopped].map((sessionId) => env.CHARGE_ROOMS.put(
    stopKey(room.code, device.id, sessionId), "1", { expirationTtl: EVENT_TTL_SECONDS },
  )));
  if (body.fcmToken !== undefined) {
    await savePushToken(env, room.code, device.id, requiredToken(body.fcmToken));
  }
  if (observedAt >= (previous.observedAt || 0)) {
    const state = { ...previous, name: requiredName(body.deviceName), observedAt, lastSeen: Date.now() };
    if (body.threshold !== undefined) state.threshold = clampInt(body.threshold, 50, 100);
    if (body.batteryLevel !== undefined) state.batteryLevel = clampInt(body.batteryLevel, 0, 100);
    if (body.charging !== undefined) {
      if (typeof body.charging !== "boolean") throw httpError(400, "充电状态格式错误");
      state.charging = body.charging && body.monitorEnabled !== false;
    }
    if (body.sessionId !== undefined) state.sessionId = optionalSession(body.sessionId);
    if (body.protocolVersion === 2) state.protocolVersion = 2;
    // Only this device's key is changed; simultaneous A/B reports cannot erase each other.
    await saveDeviceState(env, room.code, state);
  }
  if (stopped.size > 0 || currentStop) {
    for (const sessionId of stopped.size ? stopped : [""]) {
      await notifyPeers(env, room, device.id, {
        type: "charge_stopped", roomCode: room.code, sourceDeviceId: device.id,
        sessionId, observedAt: String(observedAt),
      });
    }
  }
  return json({ ok: true });
}

async function registerPushToken(request, env) {
  const body = await readJson(request);
  const room = await loadRoom(env, normalizeRoomCode(body.roomCode));
  const device = await authenticate(request, room, body.deviceId);
  await savePushToken(env, room.code, device.id, requiredToken(body.fcmToken));
  console.log({ event: "push_token_registered", deviceId: device.id });
  return json({ ok: true });
}

async function leaveRoom(request, env) {
  const body = await readJson(request);
  const code = normalizeRoomCode(body.roomCode);
  const room = await loadRoom(env, code);
  const device = await authenticate(request, room, body.deviceId);
  delete room.devices[device.id];
  await env.CHARGE_ROOMS.delete(pushTokenKey(code, device.id));
  await env.CHARGE_ROOMS.delete(stateKey(code, device.id));

  if (Object.keys(room.devices).length === 0) {
    await env.CHARGE_ROOMS.delete(roomKey(code));
  } else {
    room.pairLocked = false;
    room.pairingExpiresAt = Date.now() + PAIRING_TTL_SECONDS * 1000;
    await saveRoom(env, room, ROOM_TTL_SECONDS);
  }
  return json({ ok: true });
}

async function sendAlert(request, env) {
  const body = await readJson(request);
  const code = normalizeRoomCode(body.roomCode);
  const room = await loadRoom(env, code);
  const source = await authenticate(request, room, body.deviceId);
  const eventId = requiredId(body.eventId, "事件 ID");
  const eventKey = `event:${code}:${source.id}:${eventId}`;

  if (await env.CHARGE_ROOMS.get(eventKey)) {
    return json({ ok: true, duplicate: true, sent: 0 });
  }
  const testAlert = body.testAlert === true || eventId.startsWith("test-");
  const state = await loadDeviceState(env, code, source);
  const observedAt = statusRevision(body);
  const sessionId = optionalSession(body.sessionId);
  const level = clampInt(body.batteryLevel, 0, 100);
  const threshold = clampInt(body.threshold, 50, 100);
  if (!testAlert) {
    if (body.charging === false || level < threshold) return json({ ok: true, sent: 0, reason: "not_charging_at_threshold" });
    if (observedAt < (state.observedAt || 0) || (sessionId && await env.CHARGE_ROOMS.get(stopKey(code, source.id, sessionId)))) {
      return json({ ok: true, sent: 0, reason: "charging_cycle_stopped" });
    }
    Object.assign(state, {
      name: requiredName(body.deviceName), batteryLevel: level, threshold,
      charging: true, observedAt, lastSeen: Date.now(), sessionId,
    });
    await saveDeviceState(env, code, state);
  }

  const candidates = Object.values(room.devices).filter((device) => device.id !== source.id);
  const targets = (
    await Promise.all(
      candidates.map(async (device) => ({
        device,
        token: await loadPushToken(env, code, device),
      })),
    )
  ).filter((target) => typeof target.token === "string" && target.token.length > 20);
  if (targets.length === 0) {
    console.warn({ event: "charge_alert_no_targets", candidateCount: candidates.length });
    return json({ ok: true, sent: 0, reason: "no_registered_targets" });
  }

  const accessToken = await getGoogleAccessToken(env);
  const results = await Promise.all(
    targets.map((target) =>
      sendFcm(env, accessToken, target.token, {
        type: "charge_threshold",
        sourceDeviceId: source.id,
        roomCode: code,
        sourceDeviceName: requiredName(body.deviceName),
        batteryLevel: String(level),
        threshold: String(threshold),
        sessionId: sessionId || "",
        observedAt: String(observedAt),
        testAlert: String(testAlert),
        eventId,
      }),
    ),
  );

  const invalidTargets = results
    .map((result, index) => (result.unregistered ? targets[index] : null))
    .filter(Boolean);
  await Promise.all(
    invalidTargets.map((target) => env.CHARGE_ROOMS.delete(pushTokenKey(code, target.device.id))),
  );
  if (invalidTargets.length > 0) {
    console.warn({ event: "push_token_removed", count: invalidTargets.length });
  }

  const sent = results.filter((result) => result.ok).length;
  if (sent === 0) {
    console.error({
      event: "charge_alert_failed",
      failures: results.map((result) => ({ status: result.status, code: result.errorCode })),
    });
    throw httpError(502, "提醒发送失败，请检查 Firebase 配置或重新打开接收设备");
  }
  await env.CHARGE_ROOMS.put(eventKey, "1", { expirationTtl: EVENT_TTL_SECONDS });
  console.log({ event: "charge_alert_sent", targetCount: targets.length, sent });
  return json({ ok: true, sent });
}

async function requestStatusRefresh(request, env) {
  const body = await readJson(request);
  const code = normalizeRoomCode(body.roomCode);
  const room = await loadRoom(env, code);
  const source = await authenticate(request, room, body.deviceId);
  const requestId = requiredId(body.requestId, "刷新请求 ID");

  const candidates = Object.values(room.devices).filter((device) => device.id !== source.id);
  const targets = (
    await Promise.all(
      candidates.map(async (device) => ({
        device,
        token: await loadPushToken(env, code, device),
      })),
    )
  ).filter((target) => typeof target.token === "string" && target.token.length > 20);
  if (targets.length === 0) {
    return json({ ok: true, requested: 0, reason: "no_registered_targets" });
  }

  const accessToken = await getGoogleAccessToken(env);
  const results = await Promise.all(
    targets.map((target) =>
      sendStatusRequestFcm(env, accessToken, target.token, {
        type: "status_request",
        roomCode: code,
        sourceDeviceId: source.id,
        requestId,
      }),
    ),
  );

  const invalidTargets = results
    .map((result, index) => (result.unregistered ? targets[index] : null))
    .filter(Boolean);
  await Promise.all(
    invalidTargets.map((target) => env.CHARGE_ROOMS.delete(pushTokenKey(code, target.device.id))),
  );

  const requested = results.filter((result) => result.ok).length;
  if (requested === 0) {
    console.error({
      event: "status_refresh_failed",
      failures: results.map((result) => ({ status: result.status, code: result.errorCode })),
    });
    throw httpError(502, "刷新请求发送失败，请重新打开另一台设备后再试");
  }
  console.log({ event: "status_refresh_requested", targetCount: targets.length, requested });
  return json({ ok: true, requested });
}

async function sendFcm(env, accessToken, targetToken, data) {
  const endpoint = `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(env.FIREBASE_PROJECT_ID)}/messages:send`;
  const response = await fetch(endpoint, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      message: {
        token: targetToken,
        data,
        android: {
          priority: "HIGH",
          ttl: "45s",
          collapse_key: `charging:${data.sourceDeviceId}`,
        },
      },
    }),
  });
  if (response.ok) return { ok: true, unregistered: false };

  const errorText = await response.text();
  let errorCode = "UNKNOWN";
  try {
    errorCode = JSON.parse(errorText)?.error?.status || errorCode;
  } catch {}
  return {
    ok: false,
    unregistered: response.status === 404 || errorText.includes("UNREGISTERED"),
    status: response.status,
    errorCode,
  };
}

async function sendStatusRequestFcm(env, accessToken, targetToken, data) {
  const endpoint = `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(env.FIREBASE_PROJECT_ID)}/messages:send`;
  const response = await fetch(endpoint, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      message: {
        token: targetToken,
        data,
        android: {
          priority: "HIGH",
          ttl: "60s",
          collapse_key: data.type === "charge_stopped" ? `charging:${data.sourceDeviceId}` : `status:${data.sourceDeviceId}`,
        },
      },
    }),
  });
  if (response.ok) return { ok: true, unregistered: false };

  const errorText = await response.text();
  let errorCode = "UNKNOWN";
  try {
    errorCode = JSON.parse(errorText)?.error?.status || errorCode;
  } catch {}
  return {
    ok: false,
    unregistered: response.status === 404 || errorText.includes("UNREGISTERED"),
    status: response.status,
    errorCode,
  };
}

async function getGoogleAccessToken(env) {
  const now = Math.floor(Date.now() / 1000);
  if (cachedGoogleToken && cachedGoogleToken.expiresAt > now + 60) return cachedGoogleToken.value;
  if (!env.FIREBASE_PROJECT_ID || !env.FIREBASE_CLIENT_EMAIL || !env.FIREBASE_PRIVATE_KEY) {
    throw httpError(500, "服务器尚未完成 Firebase 推送配置");
  }

  const header = base64UrlJson({ alg: "RS256", typ: "JWT" });
  const claims = base64UrlJson({
    iss: env.FIREBASE_CLIENT_EMAIL,
    scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: "https://oauth2.googleapis.com/token",
    iat: now,
    exp: now + 3600,
  });
  const unsigned = `${header}.${claims}`;
  const key = await importPrivateKey(env.FIREBASE_PRIVATE_KEY);
  const signature = await crypto.subtle.sign(
    { name: "RSASSA-PKCS1-v1_5" },
    key,
    new TextEncoder().encode(unsigned),
  );
  const assertion = `${unsigned}.${base64UrlBytes(new Uint8Array(signature))}`;

  const response = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });
  if (!response.ok) throw httpError(502, "Firebase 身份验证失败，请检查服务账号配置");
  const token = await response.json();
  cachedGoogleToken = {
    value: token.access_token,
    expiresAt: now + Number(token.expires_in || 3600),
  };
  return cachedGoogleToken.value;
}

async function importPrivateKey(pem) {
  const normalized = pem.replace(/\\n/g, "\n");
  const base64 = normalized
    .replace("-----BEGIN PRIVATE KEY-----", "")
    .replace("-----END PRIVATE KEY-----", "")
    .replace(/\s/g, "");
  const bytes = Uint8Array.from(atob(base64), (char) => char.charCodeAt(0));
  return crypto.subtle.importKey(
    "pkcs8",
    bytes,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
}

async function authenticate(request, room, expectedDeviceId = null) {
  const authorization = request.headers.get("Authorization") || "";
  if (!authorization.startsWith("Bearer ")) throw httpError(401, "设备身份验证失败");
  const hash = await sha256(authorization.slice(7));
  const device = Object.values(room.devices).find((candidate) => candidate.authHash === hash);
  if (!device || (expectedDeviceId && device.id !== expectedDeviceId)) {
    throw httpError(401, "设备身份验证失败");
  }
  return device;
}

async function loadRoom(env, code) {
  const raw = await env.CHARGE_ROOMS.get(roomKey(code));
  if (!raw) throw httpError(404, "找不到配对组，请检查配对码");
  return JSON.parse(raw);
}

async function saveRoom(env, room, ttl) {
  await env.CHARGE_ROOMS.put(roomKey(room.code), JSON.stringify(room), { expirationTtl: ttl });
}

function newDevice(id, name, authHash, now) {
  return {
    id,
    name,
    authHash,
    fcmToken: null,
    threshold: 95,
    batteryLevel: 0,
    charging: false,
    lastSeen: now,
  };
}

function publicDevice(device, pushReady = false) {
  return {
    id: device.id,
    name: device.name,
    threshold: device.threshold,
    batteryLevel: device.batteryLevel,
    charging: device.charging,
    lastSeen: device.lastSeen,
    pushReady,
    observedAt: device.observedAt || device.lastSeen,
    sessionId: device.sessionId || null,
  };
}

async function loadDeviceState(env, code, device) {
  const raw = await env.CHARGE_ROOMS.get(stateKey(code, device.id));
  return raw ? { ...device, ...JSON.parse(raw) } : { ...device };
}

async function saveDeviceState(env, code, device) {
  const { authHash, fcmToken, ...state } = device;
  await env.CHARGE_ROOMS.put(stateKey(code, device.id), JSON.stringify(state), { expirationTtl: ROOM_TTL_SECONDS });
}

async function notifyPeers(env, room, sourceId, data) {
  const targets = (await Promise.all(Object.values(room.devices)
    .filter((device) => device.id !== sourceId)
    .map(async (device) => ({ device, token: await loadPushToken(env, room.code, device) }))))
    .filter((target) => typeof target.token === "string" && target.token.length > 20);
  if (!targets.length) return;
  const accessToken = await getGoogleAccessToken(env);
  const results = await Promise.all(targets.map((target) => sendStatusRequestFcm(env, accessToken, target.token, data)));
  await Promise.all(results.map((result, index) => result.unregistered
    ? env.CHARGE_ROOMS.delete(pushTokenKey(room.code, targets[index].device.id)) : Promise.resolve()));
  if (results.some((result) => !result.ok && !result.unregistered)) throw httpError(502, "停止提醒同步失败，请稍后重试");
}

function statusRevision(body) {
  if (body.observedAt === undefined) return Date.now();
  if (!Number.isSafeInteger(body.observedAt) || body.observedAt <= 0) throw httpError(400, "状态时间格式错误");
  return body.observedAt;
}

function optionalSession(value) {
  return value == null || value === "" ? null : requiredId(value, "充电周期 ID");
}

function stoppedSessions(value) {
  if (value === undefined) return new Set();
  if (!Array.isArray(value) || value.length > 8) throw httpError(400, "充电周期格式错误");
  return new Set(value.map((id) => requiredId(id, "充电周期 ID")));
}

function stateKey(code, deviceId) { return `state:${code}:${deviceId}`; }
function stopKey(code, deviceId, sessionId) { return `stop:${code}:${deviceId}:${sessionId}`; }

async function savePushToken(env, code, deviceId, token) {
  await env.CHARGE_ROOMS.put(
    pushTokenKey(code, deviceId),
    JSON.stringify({ token, updatedAt: Date.now() }),
    { expirationTtl: ROOM_TTL_SECONDS },
  );
}

async function loadPushToken(env, code, device) {
  const raw = await env.CHARGE_ROOMS.get(pushTokenKey(code, device.id));
  if (raw) {
    try {
      const record = JSON.parse(raw);
      if (typeof record.token === "string") return record.token;
    } catch {
      if (typeof raw === "string") return raw;
    }
  }
  return typeof device.fcmToken === "string" ? device.fcmToken : null;
}

async function readJson(request) {
  const length = Number(request.headers.get("Content-Length") || 0);
  if (length > 16_384) throw httpError(413, "请求内容过大");
  try {
    return await request.json();
  } catch {
    throw httpError(400, "请求格式错误");
  }
}

function requiredName(value) {
  const name = String(value || "").trim();
  if (!name || name.length > 32) throw httpError(400, "设备名称格式错误");
  return name;
}

function requiredId(value, label) {
  const id = String(value || "").trim();
  if (!id || id.length > 100 || !/^[A-Za-z0-9._:-]+$/.test(id)) {
    throw httpError(400, `${label}格式错误`);
  }
  return id;
}

function requiredToken(value) {
  const token = String(value || "").trim();
  if (token.length < 20 || token.length > 4096) throw httpError(400, "推送令牌格式错误");
  return token;
}

function normalizeRoomCode(value) {
  const code = String(value || "").toUpperCase().trim();
  if (!/^[23456789A-HJ-NP-Z]{8}$/.test(code)) throw httpError(400, "配对码格式错误");
  return code;
}

function clampInt(value, min, max) {
  const number = Math.round(Number(value));
  if (!Number.isFinite(number) || number < min || number > max) {
    throw httpError(400, "数值超出允许范围");
  }
  return number;
}

function randomCode(length) {
  const bytes = crypto.getRandomValues(new Uint8Array(length));
  return Array.from(bytes, (byte) => CODE_ALPHABET[byte % CODE_ALPHABET.length]).join("");
}

function randomToken(length) {
  return base64UrlBytes(crypto.getRandomValues(new Uint8Array(length)));
}

async function sha256(value) {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value));
  return base64UrlBytes(new Uint8Array(digest));
}

function base64UrlJson(value) {
  return base64UrlBytes(new TextEncoder().encode(JSON.stringify(value)));
}

function base64UrlBytes(bytes) {
  let binary = "";
  bytes.forEach((byte) => { binary += String.fromCharCode(byte); });
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

function roomKey(code) {
  return `room:${code}`;
}

function pushTokenKey(code, deviceId) {
  return `push:${code}:${deviceId}`;
}

function httpError(status, message) {
  return Object.assign(new Error(message), { status });
}

function json(value, status = 200) {
  return new Response(JSON.stringify(value), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
    },
  });
}

