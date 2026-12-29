const ROOM_TTL_SECONDS = 365 * 24 * 60 * 60;
const ROOM_REFRESH_INTERVAL_MS = 30 * 24 * 60 * 60 * 1000;
const PAIRING_TTL_SECONDS = 10 * 60;
const UNPAIRED_ROOM_TTL_SECONDS = 24 * 60 * 60;
const EVENT_TTL_SECONDS = 24 * 60 * 60;
const MAX_DEVICES = 5;
const MAX_BODY_BYTES = 16_384;
const MAX_RECENT_EVENTS = 12;
const CODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
const PROTOCOL_VERSION = 4;
const WORKER_VERSION = "4.2";
const ALERT_TTL_SECONDS = 15 * 60;
const OVERHEAT_ALERT_TTL_SECONDS = 5 * 60;
const TEST_ALERT_TTL_SECONDS = 2 * 60;

const RATE_LIMIT_WINDOW_MS = 60_000;
const RATE_LIMIT_MAX_ROOM_CREATE = 15;
const RATE_LIMIT_MAX_PAIRING = 60;
const RATE_LIMIT_MAX_PAIRING_FAIL = 20;
const RATE_LIMIT_MAX_AUTH_FAIL = 30;
const RATE_LIMIT_MAX_WRITES = 60;
const RATE_LIMIT_MAX_READS = 120;
const RATE_LIMIT_MAX_WEBHOOK_TEST = 10;
const MAX_RATE_BUCKETS = 1000;
const FETCH_TIMEOUT_MS = 10_000;
const WEBHOOK_TIMEOUT_MS = 4_000;

let cachedGoogleToken = null;
const rateBuckets = new Map();

export default {
  async fetch(request, env, ctx) {
    try {
      if (request.method === "OPTIONS") {
        return new Response(null, {
          status: 204,
          headers: securityHeaders(),
        });
      }

      const url = new URL(request.url);
      if (request.method === "GET" && url.pathname === "/health") {
        return json({
          ok: true,
          service: "charge-link-api",
          protocolVersion: PROTOCOL_VERSION,
          workerVersion: WORKER_VERSION,
          platforms: ["android", "ios"],
          firebaseConfigured: isFirebaseConfigured(env),
          accessKeyRequired: Boolean(env.SERVER_ACCESS_KEY),
          webhookConfigured: Boolean(resolveWebhookUrl(env)),
        });
      }
      if (request.method === "POST" && url.pathname === "/v1/rooms") {
        return await createRoom(request, env);
      }
      if (request.method === "POST" && url.pathname === "/v1/rooms/join") {
        return await joinRoom(request, env);
      }
      if (request.method === "POST" && url.pathname === "/v1/rooms/invite") {
        return await createInvite(request, env);
      }
      if (request.method === "GET" && url.pathname.startsWith("/v1/rooms/")) {
        return await getRoom(request, env, url.pathname.slice("/v1/rooms/".length));
      }
      if (request.method === "POST" && url.pathname === "/v1/devices/update") {
        return await updateDevice(request, env, ctx);
      }
      if (request.method === "POST" && url.pathname === "/v1/devices/push-token") {
        return await registerPushToken(request, env);
      }
      if (request.method === "POST" && url.pathname === "/v1/devices/leave") {
        return await leaveRoom(request, env, ctx);
      }
      if (request.method === "POST" && url.pathname === "/v1/devices/remove") {
        return await removeDevice(request, env, ctx);
      }
      if (request.method === "POST" && url.pathname === "/v1/alerts") {
        return await sendAlert(request, env);
      }
      if (request.method === "POST" && url.pathname === "/v1/webhooks/test") {
        return await testWebhook(request, env);
      }
      if (request.method === "POST" && url.pathname === "/v1/status-requests") {
        return await requestStatusRefresh(request, env);
      }
      if (request.method === "POST" && url.pathname === "/v1/shortcuts/battery") {
        return await handleShortcutBattery(request, env, ctx);
      }

      return json({ error: "Endpoint not found", code: "NOT_FOUND" }, 404);
    } catch (error) {
      if (!error?.status) {
        const msg = String(error?.message || "");
        if (/KV (?:PUT|DELETE|GET) failed:\s*429|free usage limit|daily limit|quota/i.test(msg)) {
          console.error({ event: "kv_quota_exceeded", message: msg });
          return json(
            {
              error: "Cloudflare KV daily write quota reached (resets at 00:00 UTC)",
              code: "KV_QUOTA_EXCEEDED",
            },
            503,
          );
        }
        console.error({ event: "unhandled_worker_error", message: error?.message });
      }
      const extraHeaders = error?.retryAfterSec
        ? { "Retry-After": String(error.retryAfterSec) }
        : undefined;
      return json(
        {
          error: error?.status ? error.message : "Unexpected server error",
          code: error?.code || "INTERNAL_ERROR",
        },
        error?.status || 500,
        extraHeaders,
      );
    }
  },
};

export function resetRuntimeStateForTests() {
  cachedGoogleToken = null;
  rateBuckets.clear();
}

async function createRoom(request, env) {
  await enforceRateLimit(request, "room_create", RATE_LIMIT_MAX_ROOM_CREATE);
  await enforceRateLimit(request, "pairing", RATE_LIMIT_MAX_PAIRING);
  await enforceAccessKey(request, env);

  const body = await readJson(request);
  const deviceId = requiredId(body.deviceId, "Device ID");
  const deviceName = requiredName(body.deviceName);
  const deviceIcon = optionalDeviceIcon(body.deviceIcon);
  const platform = optionalPlatform(body.platform);

  let roomCode;
  for (let attempt = 0; attempt < 8; attempt++) {
    const candidate = randomCode(8);
    if (!(await env.CHARGE_ROOMS.get(roomKey(candidate))) && !(await env.CHARGE_ROOMS.get(inviteKey(candidate)))) {
      roomCode = candidate;
      break;
    }
  }
  if (!roomCode) throw httpError(503, "Unable to allocate pairing code, please retry", "CODE_ALLOCATION_FAILED");

  const authToken = randomToken(32);
  const lanKey = randomToken(32);
  const now = Date.now();
  const room = {
    code: roomCode,
    createdAt: now,
    refreshedAt: now,
    pairingExpiresAt: now + PAIRING_TTL_SECONDS * 1000,
    pairLocked: false,
    revEpoch: 0,
    lanKey,
    devices: {
      [deviceId]: newDevice(deviceId, deviceName, await sha256(authToken), now, deviceIcon, platform),
    },
  };
  await saveRoom(env, room, UNPAIRED_ROOM_TTL_SECONDS);
  return json({
    roomCode,
    authToken,
    lanKey,
    expiresAt: room.pairingExpiresAt,
    maxDevices: MAX_DEVICES,
  }, 201);
}

async function createInvite(request, env) {
  const bearerToken = requireBearerToken(request);
  const body = await readJson(request);
  const code = normalizeRoomCode(body.roomCode);
  const deviceId = requiredId(body.deviceId, "Device ID");
  const { room, device } = await loadAuthenticatedRoom(request, env, code, bearerToken, deviceId);
  await enforceRateLimitKey(`invite:${room.code}`, RATE_LIMIT_MAX_PAIRING);

  if (Object.keys(room.devices).length >= MAX_DEVICES) {
    throw httpError(409, "This pairing group has reached the maximum number of devices", "ROOM_FULL");
  }

  let inviteCode;
  for (let attempt = 0; attempt < 8; attempt++) {
    const candidate = randomCode(8);
    if (!(await env.CHARGE_ROOMS.get(roomKey(candidate))) && !(await env.CHARGE_ROOMS.get(inviteKey(candidate)))) {
      inviteCode = candidate;
      break;
    }
  }
  if (!inviteCode) throw httpError(503, "Unable to allocate invite code, please retry", "CODE_ALLOCATION_FAILED");

  const now = Date.now();
  const expiresAt = now + PAIRING_TTL_SECONDS * 1000;
  const isPairedRoom = Object.keys(room.devices).length > 1 || Boolean(room.pairLocked);
  const lastRefreshed = room.refreshedAt || room.createdAt || 0;
  const needsRoomRefresh = isPairedRoom
    ? now - lastRefreshed >= ROOM_REFRESH_INTERVAL_MS
    : now - lastRefreshed >= 6 * 60 * 60 * 1000;

  await env.CHARGE_ROOMS.put(
    inviteKey(inviteCode),
    JSON.stringify({
      roomCode: room.code,
      createdBy: device.id,
      revEpoch: room.revEpoch || 0,
      createdAt: now,
      expiresAt,
    }),
    { expirationTtl: PAIRING_TTL_SECONDS },
  );

  // Only refresh room TTL when actually approaching expiry, re-reading fresh state to avoid clobbering concurrent mutations.
  if (needsRoomRefresh) {
    const freshRoom = await env.CHARGE_ROOMS.get(roomKey(room.code));
    if (freshRoom) {
      const parsed = JSON.parse(freshRoom);
      parsed.refreshedAt = now;
      const roomTtl = Object.keys(parsed.devices || {}).length > 1 || parsed.pairLocked
        ? ROOM_TTL_SECONDS
        : UNPAIRED_ROOM_TTL_SECONDS;
      await saveRoom(env, parsed, roomTtl);
    }
  }

  return json({
    inviteCode,
    roomCode: room.code,
    expiresAt,
    maxDevices: MAX_DEVICES,
    deviceCount: Object.keys(room.devices).length,
  }, 201);
}

async function joinRoom(request, env) {
  await enforceRateLimit(request, "pairing", RATE_LIMIT_MAX_PAIRING);
  await assertNotRateLimited(request, "pairing_fail", RATE_LIMIT_MAX_PAIRING_FAIL);
  await enforceAccessKey(request, env);

  const body = await readJson(request);
  const submittedCode = normalizeRoomCode(body.roomCode);
  const deviceId = requiredId(body.deviceId, "Device ID");
  const deviceName = requiredName(body.deviceName);
  const deviceIcon = optionalDeviceIcon(body.deviceIcon);
  const platform = optionalPlatform(body.platform);

  let targetRoomCode = submittedCode;
  let usedInviteKey = null;
  let usedInvite = null;

  const rawInvite = await env.CHARGE_ROOMS.get(inviteKey(submittedCode));
  if (rawInvite) {
    let invite;
    try {
      invite = JSON.parse(rawInvite);
    } catch {
      await enforceRateLimit(request, "pairing_fail", RATE_LIMIT_MAX_PAIRING_FAIL);
      throw httpError(404, "Invite code not found or expired", "ROOM_NOT_FOUND");
    }
    if (!invite?.roomCode || Date.now() > Number(invite.expiresAt || 0)) {
      await env.CHARGE_ROOMS.delete(inviteKey(submittedCode));
      await enforceRateLimit(request, "pairing_fail", RATE_LIMIT_MAX_PAIRING_FAIL);
      throw httpError(410, "Invite code expired, please generate a new one", "PAIRING_EXPIRED");
    }
    targetRoomCode = invite.roomCode;
    usedInviteKey = inviteKey(submittedCode);
    usedInvite = invite;
  }

  let room;
  try {
    room = await loadRoom(env, targetRoomCode);
  } catch (err) {
    if (err?.code === "ROOM_NOT_FOUND") {
      await enforceRateLimit(request, "pairing_fail", RATE_LIMIT_MAX_PAIRING_FAIL);
    }
    throw err;
  }

  if (usedInviteKey) {
    const inviteEpoch = Number(usedInvite?.revEpoch || 0);
    const roomEpoch = Number(room.revEpoch || 0);
    const creatorValid = !usedInvite?.createdBy || Object.hasOwn(room.devices, usedInvite.createdBy);
    if (inviteEpoch !== roomEpoch || !creatorValid) {
      await env.CHARGE_ROOMS.delete(usedInviteKey);
      await enforceRateLimit(request, "pairing_fail", RATE_LIMIT_MAX_PAIRING_FAIL);
      throw httpError(410, "Invite code revoked or expired, please generate a new one", "PAIRING_EXPIRED");
    }
  } else {
    if (room.pairLocked) {
      await enforceRateLimit(request, "pairing_fail", RATE_LIMIT_MAX_PAIRING_FAIL);
      throw httpError(409, "Pairing code already used. Generate a new invite code from a paired device.", "PAIRING_LOCKED");
    }
    if (Date.now() > room.pairingExpiresAt) {
      await enforceRateLimit(request, "pairing_fail", RATE_LIMIT_MAX_PAIRING_FAIL);
      throw httpError(410, "Pairing code expired, please create a new one", "PAIRING_EXPIRED");
    }
  }

  if (Object.hasOwn(room.devices, deviceId)) {
    throw httpError(409, "Device ID is already paired in this group", "DEVICE_ALREADY_PAIRED");
  }
  if (Object.keys(room.devices).length >= MAX_DEVICES) {
    throw httpError(409, "This pairing group has reached the maximum number of devices", "ROOM_FULL");
  }

  const now = Date.now();
  const authToken = randomToken(32);
  if (typeof room.lanKey !== "string" || room.lanKey.length < 32) {
    room.lanKey = randomToken(32);
  }
  room.devices[deviceId] = newDevice(deviceId, deviceName, await sha256(authToken), now, deviceIcon, platform);
  room.pairLocked = true;
  room.refreshedAt = now;

  // Delete one-time invite code before saving room to minimize replay window under KV eventual consistency.
  if (usedInviteKey) {
    await env.CHARGE_ROOMS.delete(usedInviteKey);
  }
  await saveRoom(env, room, ROOM_TTL_SECONDS);

  return json({
    roomCode: room.code,
    authToken,
    lanKey: room.lanKey,
    maxDevices: MAX_DEVICES,
  });
}

async function getRoom(request, env, rawCode) {
  const bearerToken = requireBearerToken(request);
  const code = normalizeRoomCode(rawCode);
  const { room, device: caller } = await loadAuthenticatedRoom(request, env, code, bearerToken);
  await enforceRateLimitKey(`read:${room.code}:${caller.id}`, RATE_LIMIT_MAX_READS);
  const now = Date.now();

  let activeLanKey = typeof room.lanKey === "string" && room.lanKey.length >= 32 ? room.lanKey : null;
  if (!activeLanKey) {
    // Lazily mint a room-scoped LAN HMAC key for legacy rooms upgraded from Worker v1-v4.1.
    const freshRaw = await env.CHARGE_ROOMS.get(roomKey(room.code));
    if (freshRaw) {
      const freshRoom = JSON.parse(freshRaw);
      if (typeof freshRoom.lanKey === "string" && freshRoom.lanKey.length >= 32) {
        activeLanKey = freshRoom.lanKey;
      } else {
        activeLanKey = randomToken(32);
        freshRoom.lanKey = activeLanKey;
        const roomTtl = Object.keys(freshRoom.devices || {}).length > 1 || freshRoom.pairLocked
          ? ROOM_TTL_SECONDS
          : UNPAIRED_ROOM_TTL_SECONDS;
        try {
          await saveRoom(env, freshRoom, roomTtl);
        } catch {
          // Never turn read-only GET /v1/rooms/:code into 503 when KV daily write quota is exhausted.
          activeLanKey = null;
        }
      }
    }
  }

  const entries = await Promise.all(
    Object.values(room.devices).map(async (device) => {
      if (device.id === caller.id) {
        // Skip all 3 alert KV reads for the caller itself (never emitted to self — saves 30–50% KV reads).
        const [state, push] = await Promise.all([
          loadDeviceState(env, code, device),
          loadPushRegistration(env, code, device),
        ]);
        return { device, state, push, thresholdAlert: null, overheatAlert: null, testAlert: null };
      }
      const [state, push, thresholdAlert, overheatAlert, testAlert] = await Promise.all([
        loadDeviceState(env, code, device),
        loadPushRegistration(env, code, device),
        loadAlertRecord(env, alertKey(code, device.id)),
        loadAlertRecord(env, overheatAlertKey(code, device.id)),
        loadAlertRecord(env, testAlertKey(code, device.id)),
      ]);
      return { device, state, push, thresholdAlert, overheatAlert, testAlert };
    }),
  );

  const devices = entries.map(({ state, push }) =>
    publicDevice(state, Boolean(push?.token && push.token.length >= 20)),
  );

  // Direct-poll alert feed for clients without Firebase FCM (e.g. open-source public APK).
  // Threshold, overheat, and test alerts live in dedicated KV keys so updateDevice() can never clobber them.
  const activeAlerts = [];
  for (const { device, state, thresholdAlert, overheatAlert, testAlert } of entries) {
    if (device.id === caller.id) continue;

    // 1. Threshold charging alert (prefer dedicated alertKey, fall back to legacy state.activeAlert during hot upgrade).
    // Guard against Cloudflare KV edge-cache eventual consistency: if the alert's observedAt is strictly newer than
    // a stale cached state (e.g. state still showing 94% or idle), verify the session wasn't stopped instead of dropping it.
    const liveThresholdAlert = thresholdAlert || (!state.activeAlert?.testAlert ? state.activeAlert : null);
    if (liveThresholdAlert && typeof liveThresholdAlert.eventId === "string") {
      const ageMs = now - (liveThresholdAlert.createdAt || 0);
      if (ageMs <= ALERT_TTL_SECONDS * 1000) {
        const sessionMatches = !liveThresholdAlert.sessionId || !state.sessionId || liveThresholdAlert.sessionId === state.sessionId;
        const alertStrictlyNewer = (liveThresholdAlert.observedAt || 0) > (state.observedAt || 0);
        let eligible = state.charging &&
          (state.batteryLevel ?? 0) >= (state.threshold ?? 95) &&
          sessionMatches;
        if (!eligible && alertStrictlyNewer) {
          const stopped = liveThresholdAlert.sessionId
            ? Boolean(await env.CHARGE_ROOMS.get(stopKey(code, device.id, liveThresholdAlert.sessionId)))
            : false;
          eligible = !stopped;
        }
        if (eligible) {
          activeAlerts.push({
            eventId: liveThresholdAlert.eventId,
            sourceDeviceId: device.id,
            sourceDeviceName: liveThresholdAlert.sourceDeviceName || state.name,
            batteryLevel: alertStrictlyNewer
              ? (liveThresholdAlert.batteryLevel ?? state.batteryLevel ?? 0)
              : Math.max(liveThresholdAlert.batteryLevel ?? 0, state.batteryLevel ?? 0),
            threshold: alertStrictlyNewer
              ? (liveThresholdAlert.threshold ?? state.threshold ?? 95)
              : (state.threshold ?? liveThresholdAlert.threshold ?? 95),
            sessionId: liveThresholdAlert.sessionId || state.sessionId || "",
            observedAt: Math.max(liveThresholdAlert.observedAt || 0, state.observedAt || 0),
            testAlert: false,
            alertKind: "threshold",
            temperatureC: typeof liveThresholdAlert.temperatureC === "number"
              ? liveThresholdAlert.temperatureC
              : (typeof state.temperatureC === "number" ? state.temperatureC : null),
            createdAt: liveThresholdAlert.createdAt || 0,
          });
        }
      }
    }

    // 2. Thermal overheat alert (dedicated overheatAlertKey, active while charging for 5 minutes)
    if (overheatAlert && typeof overheatAlert.eventId === "string") {
      const ageMs = now - (overheatAlert.createdAt || 0);
      if (ageMs <= OVERHEAT_ALERT_TTL_SECONDS * 1000) {
        const sessionMatches = !overheatAlert.sessionId || !state.sessionId || overheatAlert.sessionId === state.sessionId;
        const alertStrictlyNewer = (overheatAlert.observedAt || 0) > (state.observedAt || 0);
        let eligible = state.charging && sessionMatches;
        if (!eligible && alertStrictlyNewer) {
          const stopped = overheatAlert.sessionId
            ? Boolean(await env.CHARGE_ROOMS.get(stopKey(code, device.id, overheatAlert.sessionId)))
            : false;
          eligible = !stopped;
        }
        if (eligible) {
          activeAlerts.push({
            eventId: overheatAlert.eventId,
            sourceDeviceId: device.id,
            sourceDeviceName: overheatAlert.sourceDeviceName || state.name,
            batteryLevel: alertStrictlyNewer
              ? (overheatAlert.batteryLevel ?? state.batteryLevel ?? 0)
              : (state.batteryLevel ?? overheatAlert.batteryLevel ?? 0),
            threshold: state.threshold ?? overheatAlert.threshold ?? 95,
            sessionId: overheatAlert.sessionId || state.sessionId || "",
            observedAt: Math.max(overheatAlert.observedAt || 0, state.observedAt || 0),
            testAlert: false,
            alertKind: "overheat",
            temperatureC: typeof overheatAlert.temperatureC === "number" ? overheatAlert.temperatureC : (state.temperatureC ?? null),
            createdAt: overheatAlert.createdAt || 0,
          });
        }
      }
    }

    // 3. Test alert (dedicated testAlertKey so it can coexist with charging alerts and never be clobbered by idle updates)
    const liveTestAlert = testAlert || (state.activeAlert?.testAlert ? state.activeAlert : null);
    if (liveTestAlert && typeof liveTestAlert.eventId === "string") {
      const ageMs = now - (liveTestAlert.createdAt || 0);
      if (ageMs <= TEST_ALERT_TTL_SECONDS * 1000) {
        activeAlerts.push({
          eventId: liveTestAlert.eventId,
          sourceDeviceId: device.id,
          sourceDeviceName: liveTestAlert.sourceDeviceName || state.name,
          batteryLevel: liveTestAlert.batteryLevel ?? state.batteryLevel ?? 0,
          threshold: liveTestAlert.threshold ?? state.threshold ?? 95,
          sessionId: liveTestAlert.sessionId || "",
          observedAt: liveTestAlert.observedAt || 0,
          testAlert: true,
          alertKind: "test",
          temperatureC: null,
          createdAt: liveTestAlert.createdAt || 0,
        });
      }
    }
  }

  return json({
    roomCode: code,
    devices,
    activeAlerts,
    maxDevices: MAX_DEVICES,
    protocolVersion: PROTOCOL_VERSION,
    workerVersion: WORKER_VERSION,
    lanKey: activeLanKey,
    pairingExpiresAt: room.pairingExpiresAt || 0,
    pairLocked: Boolean(room.pairLocked),
    webhookConfigured: Boolean(resolveWebhookUrl(env)),
    serverNow: now,
  });
}

async function updateDevice(request, env, ctx) {
  const bearerToken = requireBearerToken(request);
  const body = await readJson(request);
  const code = normalizeRoomCode(body.roomCode);
  const expectedDeviceId = requiredId(body.deviceId, "Device ID");

  // Validate all body inputs BEFORE touching KV.
  const deviceName = requiredName(body.deviceName);
  const observedAt = statusRevision(body);
  const stopped = stoppedSessions(body.stoppedSessionIds);
  const fcmToken = body.fcmToken !== undefined ? requiredToken(body.fcmToken) : undefined;
  const deviceIcon = body.deviceIcon !== undefined ? optionalDeviceIcon(body.deviceIcon) : undefined;
  const threshold = body.threshold !== undefined ? clampInt(body.threshold, 50, 100) : undefined;
  const batteryLevel = body.batteryLevel !== undefined ? clampInt(body.batteryLevel, 0, 100) : undefined;
  const reminderIntervalMinutes = body.reminderIntervalMinutes !== undefined
    ? clampInt(body.reminderIntervalMinutes, 1, 60)
    : undefined;
  const temperatureC = body.temperatureC !== undefined ? optionalTemperatureC(body.temperatureC) : undefined;
  const etaMinutes = body.etaMinutes !== undefined ? optionalEtaMinutes(body.etaMinutes) : undefined;
  const powerWatts = body.powerWatts !== undefined ? optionalPowerWatts(body.powerWatts) : undefined;
  if (body.charging !== undefined && typeof body.charging !== "boolean") {
    throw httpError(400, "Invalid charging state format", "INVALID_INPUT");
  }
  const sessionId = body.sessionId !== undefined ? optionalSession(body.sessionId) : undefined;

  const { room, device } = await loadAuthenticatedRoom(request, env, code, bearerToken, expectedDeviceId);
  await enforceRateLimitKey(`write:${room.code}:${device.id}`, RATE_LIMIT_MAX_WRITES);

  const previous = await loadDeviceState(env, room.code, device);
  const now = Date.now();
  const prevObservedAt = effectivePreviousObservedAt(previous, now);
  const ending = body.charging === false || body.monitorEnabled === false;
  const currentStop = ending && previous.charging && observedAt >= prevObservedAt;
  if (currentStop && previous.sessionId) stopped.add(previous.sessionId);

  if (stopped.size > 0) {
    await Promise.all([...stopped].map((sid) => env.CHARGE_ROOMS.put(
      stopKey(room.code, device.id, sid),
      "1",
      { expirationTtl: EVENT_TTL_SECONDS },
    )));
  }

  const platform = body.platform !== undefined ? optionalPlatform(body.platform) : (previous.platform || "android");
  if (fcmToken !== undefined) {
    await savePushToken(env, room.code, device.id, fcmToken, platform);
  }

  let shouldDeleteThresholdAlert = false;
  let shouldDeleteOverheatAlert = false;
  let nextState = null;
  if (observedAt >= prevObservedAt) {
    nextState = {
      ...previous,
      name: deviceName,
      platform,
      observedAt,
      lastSeen: now,
    };
    if (deviceIcon !== undefined) nextState.icon = deviceIcon;
    if (threshold !== undefined) nextState.threshold = threshold;
    if (batteryLevel !== undefined) nextState.batteryLevel = batteryLevel;
    if (reminderIntervalMinutes !== undefined) nextState.reminderIntervalMinutes = reminderIntervalMinutes;
    if (temperatureC !== undefined) nextState.temperatureC = temperatureC;
    if (etaMinutes !== undefined) nextState.etaMinutes = etaMinutes;
    if (powerWatts !== undefined) nextState.powerWatts = powerWatts;
    if (body.charging !== undefined) {
      nextState.charging = body.charging && body.monitorEnabled !== false;
    } else if (body.monitorEnabled === false) {
      nextState.charging = false;
    }
    if (sessionId !== undefined) nextState.sessionId = sessionId;
    if (ending || !nextState.charging) {
      nextState.sessionId = null;
      nextState.etaMinutes = null;
      nextState.powerWatts = null;
      nextState.activeAlert = null;
      // Avoid 2x wasted KV delete writes when the device was already idle with no active alert keys.
      shouldDeleteThresholdAlert = previous.hasThresholdAlert !== false || previous.charging || stopped.size > 0 || currentStop;
      shouldDeleteOverheatAlert = previous.hasOverheatAlert !== false || previous.charging || stopped.size > 0 || currentStop;
      nextState.hasThresholdAlert = false;
      nextState.hasOverheatAlert = false;
    } else {
      // Never let a delayed charging=true packet resurrect a session that already recorded a stop tombstone.
      if (nextState.sessionId && (stopped.has(nextState.sessionId) || await env.CHARGE_ROOMS.get(stopKey(room.code, device.id, nextState.sessionId)))) {
        nextState = null;
      } else {
        if (nextState.batteryLevel < nextState.threshold) {
          nextState.activeAlert = null;
          shouldDeleteThresholdAlert = previous.hasThresholdAlert !== false;
          nextState.hasThresholdAlert = false;
        }
        if (
          nextState.sessionId &&
          previous.sessionId &&
          nextState.sessionId !== previous.sessionId
        ) {
          nextState.activeAlert = null;
          // Guard against 60s KV lag: if sendAlert already wrote an alert for nextState.sessionId, keep it!
          const [existingThreshold, existingOverheat] = await Promise.all([
            loadAlertRecord(env, alertKey(room.code, device.id)),
            loadAlertRecord(env, overheatAlertKey(room.code, device.id)),
          ]);
          if (existingThreshold) {
            if (existingThreshold.sessionId !== nextState.sessionId) {
              shouldDeleteThresholdAlert = true;
              nextState.hasThresholdAlert = false;
            } else {
              nextState.hasThresholdAlert = true;
            }
          }
          if (existingOverheat) {
            if (existingOverheat.sessionId !== nextState.sessionId) {
              shouldDeleteOverheatAlert = true;
              nextState.hasOverheatAlert = false;
            } else {
              nextState.hasOverheatAlert = true;
            }
          }
        }
      }
    }
    if (nextState && typeof body.protocolVersion === "number" && body.protocolVersion >= 2) {
      nextState.protocolVersion = Math.min(PROTOCOL_VERSION, Math.floor(body.protocolVersion));
    }
  }

  // Persist state & clear alert keys BEFORE best-effort FCM stop pushes so an FCM 502 never leaves
  // Direct-Poll peers seeing charging=true or stale activeAlerts.
  if (nextState) {
    await saveDeviceState(env, room.code, nextState);
  }
  const deletes = [];
  if (shouldDeleteThresholdAlert) deletes.push(env.CHARGE_ROOMS.delete(alertKey(room.code, device.id)));
  if (shouldDeleteOverheatAlert) deletes.push(env.CHARGE_ROOMS.delete(overheatAlertKey(room.code, device.id)));
  if (deletes.length > 0) await Promise.all(deletes);

  if (stopped.size > 0 || currentStop) {
    const stopList = stopped.size ? [...stopped] : [""];
    const shouldFireStopWebhook = !nextState?.charging;
    const tasks = [
      Promise.allSettled(
        stopList.map((sid) => notifyPeers(env, room, device.id, {
          type: "charge_stopped",
          roomCode: room.code,
          sourceDeviceId: device.id,
          sessionId: sid,
          observedAt: String(observedAt),
        })),
      ),
    ];
    if (shouldFireStopWebhook) {
      const bgWebhook = scheduleBackgroundWebhook(ctx, env, {
        event: "charge_stopped",
        roomCode: room.code,
        deviceId: device.id,
        deviceName,
        platform,
        batteryLevel: nextState?.batteryLevel ?? previous.batteryLevel ?? 0,
        threshold: nextState?.threshold ?? previous.threshold ?? 95,
        charging: false,
        temperatureC: nextState?.temperatureC ?? previous.temperatureC ?? null,
        powerWatts: null,
        sessionId: stopList[0] || null,
        eventId: `stop-${device.id}-${observedAt}`,
      });
      if (bgWebhook) tasks.push(bgWebhook);
    }
    const [stopResults] = await Promise.all(tasks);
    const allFailed = stopResults.every((r) => r.status === "rejected");
    if (allFailed) {
      throw stopResults[0].reason;
    }
  }

  await touchRoomIfAging(env, room);
  return json({ ok: true });
}

/**
 * One-step Apple Shortcuts Personal Automation endpoint for iOS lock-screen triggers.
 */
async function handleShortcutBattery(request, env, ctx) {
  const bearerToken = requireBearerToken(request);
  const body = await readJson(request);
  const code = normalizeRoomCode(body.roomCode);
  const expectedDeviceId = requiredId(body.deviceId, "Device ID");
  const { room, device } = await loadAuthenticatedRoom(request, env, code, bearerToken, expectedDeviceId);
  await enforceRateLimitKey(`write:${room.code}:${device.id}`, RATE_LIMIT_MAX_WRITES);

  const previous = await loadDeviceState(env, code, device);
  const now = Date.now();
  const prevObservedAt = effectivePreviousObservedAt(previous, now);
  const observedAt = body.observedAt !== undefined
    ? statusRevision(body)
    : Math.max(now, prevObservedAt + 1);

  if (observedAt < prevObservedAt) {
    return json({ ok: true, action: "stale_ignored", sent: 0 });
  }

  const eventType = String(body.event || "status").trim().toLowerCase();
  const level = body.batteryLevel !== undefined
    ? clampInt(body.batteryLevel, 0, 100)
    : (previous.batteryLevel ?? 0);
  const threshold = body.threshold !== undefined
    ? clampInt(body.threshold, 50, 100)
    : (previous.threshold ?? 95);
  const charging = eventType === "disconnected"
    ? false
    : (typeof body.charging === "boolean" ? body.charging : eventType === "threshold");
  const name = body.deviceName ? requiredName(body.deviceName) : previous.name;
  const submittedSession = optionalSession(body.sessionId);

  if (!charging) {
    const stoppedId = submittedSession || previous.sessionId;
    const shouldNotify = previous.charging || Boolean(stoppedId);
    const persistTasks = [
      saveDeviceState(env, code, {
        ...previous,
        name,
        platform: previous.platform || "ios",
        batteryLevel: level,
        threshold,
        charging: false,
        sessionId: null,
        etaMinutes: null,
        powerWatts: null,
        activeAlert: null,
        hasThresholdAlert: false,
        hasOverheatAlert: false,
        observedAt,
        lastSeen: now,
      }),
    ];
    if (stoppedId) {
      persistTasks.push(
        env.CHARGE_ROOMS.put(stopKey(code, device.id, stoppedId), "1", { expirationTtl: EVENT_TTL_SECONDS }),
      );
    }
    if (previous.hasThresholdAlert !== false || previous.charging || stoppedId) {
      persistTasks.push(env.CHARGE_ROOMS.delete(alertKey(code, device.id)));
    }
    if (previous.hasOverheatAlert !== false || previous.charging || stoppedId) {
      persistTasks.push(env.CHARGE_ROOMS.delete(overheatAlertKey(code, device.id)));
    }
    // Persist unplugged state & delete alert keys BEFORE FCM stop pushes so FCM failures never leave peers ringing.
    await Promise.all(persistTasks);

    let stopSent = 0;
    if (shouldNotify) {
      const notifyTasks = [
        notifyPeers(env, room, device.id, {
          type: "charge_stopped",
          roomCode: code,
          sourceDeviceId: device.id,
          sessionId: stoppedId || "",
          observedAt: String(observedAt),
        }),
      ];
      const bgWebhook = scheduleBackgroundWebhook(ctx, env, {
        event: "charge_stopped",
        roomCode: code,
        deviceId: device.id,
        deviceName: name,
        platform: previous.platform || "ios",
        batteryLevel: level,
        threshold,
        charging: false,
        temperatureC: previous.temperatureC ?? null,
        powerWatts: null,
        sessionId: stoppedId || null,
        eventId: `stop-shortcut-${device.id}-${observedAt}`,
      });
      if (bgWebhook) notifyTasks.push(bgWebhook);
      [stopSent] = await Promise.all(notifyTasks);
    }
    return json({ ok: true, action: "stopped", sent: stopSent });
  }

  const sessionId = submittedSession || previous.sessionId || `ios-${now}`;
  if (await env.CHARGE_ROOMS.get(stopKey(code, device.id, sessionId))) {
    return json({ ok: true, action: "charging_cycle_stopped", sent: 0 });
  }

  const updatedState = {
    ...previous,
    name,
    platform: previous.platform || "ios",
    batteryLevel: level,
    threshold,
    charging: true,
    sessionId,
    observedAt,
    lastSeen: now,
  };

  if (level < threshold) {
    updatedState.activeAlert = null;
    updatedState.hasThresholdAlert = false;
    const writes = [saveDeviceState(env, code, updatedState)];
    if (previous.hasThresholdAlert !== false) {
      writes.push(env.CHARGE_ROOMS.delete(alertKey(code, device.id)));
    }
    await Promise.all(writes);
    return json({ ok: true, action: "updated", sent: 0 });
  }

  const eventId = optionalSession(body.eventId) || `shortcut-${sessionId}-${now}`;
  const recentEventIds = Array.isArray(previous.recentEventIds) ? previous.recentEventIds : [];
  if (recentEventIds.includes(eventId)) {
    return json({ ok: true, action: "duplicate", duplicate: true, sent: 0 });
  }

  const delivered = await dispatchThresholdAlert({
    env,
    room,
    code,
    source: device,
    state: updatedState,
    sourceName: name,
    level,
    threshold,
    sessionId,
    observedAt,
    eventId,
    testAlert: false,
  });
  return json({ ok: true, action: "alerted", ...delivered });
}

async function registerPushToken(request, env) {
  const bearerToken = requireBearerToken(request);
  const body = await readJson(request);
  const code = normalizeRoomCode(body.roomCode);
  const expectedDeviceId = requiredId(body.deviceId, "Device ID");
  const token = requiredToken(body.fcmToken);
  const { room, device } = await loadAuthenticatedRoom(request, env, code, bearerToken, expectedDeviceId);
  await enforceRateLimitKey(`write:${room.code}:${device.id}`, RATE_LIMIT_MAX_WRITES);

  const platform = body.platform !== undefined ? optionalPlatform(body.platform) : (device.platform || "android");
  await savePushToken(env, room.code, device.id, token, platform);
  console.log({ event: "push_token_registered", deviceId: device.id, platform });
  return json({ ok: true });
}

async function leaveRoom(request, env, ctx) {
  const bearerToken = requireBearerToken(request);
  const body = await readJson(request);
  const code = normalizeRoomCode(body.roomCode);
  const expectedDeviceId = requiredId(body.deviceId, "Device ID");
  const { room, device } = await loadAuthenticatedRoom(request, env, code, bearerToken, expectedDeviceId);
  await enforceRateLimitKey(`write:${room.code}:${device.id}`, RATE_LIMIT_MAX_WRITES);

  const previous = await loadDeviceState(env, code, device);
  delete room.devices[device.id];
  const remainingCount = Object.keys(room.devices).length;

  // Update/delete room membership before deleting device keys so a failed room write never leaves a broken member.
  if (remainingCount === 0) {
    await env.CHARGE_ROOMS.delete(roomKey(code));
  } else {
    room.pairLocked = true;
    room.lanKey = randomToken(32);
    room.refreshedAt = Date.now();
    await saveRoom(env, room, ROOM_TTL_SECONDS);
  }

  await Promise.all([
    env.CHARGE_ROOMS.delete(pushTokenKey(code, device.id)),
    env.CHARGE_ROOMS.delete(stateKey(code, device.id)),
    env.CHARGE_ROOMS.delete(alertKey(code, device.id)),
    env.CHARGE_ROOMS.delete(overheatAlertKey(code, device.id)),
    env.CHARGE_ROOMS.delete(testAlertKey(code, device.id)),
  ]);

  // Best-effort cancel any active alert on remaining peers & smart-plug webhooks if this device left while charging.
  if (previous.charging) {
    const stopObservedAt = Math.max(Date.now(), (previous.observedAt || 0) + 1);
    const stopTasks = [];
    if (remainingCount > 0) {
      stopTasks.push(
        notifyPeers(env, room, device.id, {
          type: "charge_stopped",
          roomCode: code,
          sourceDeviceId: device.id,
          sessionId: previous.sessionId || "",
          observedAt: String(stopObservedAt),
        }).catch((err) => {
          console.warn({ event: "leave_stop_notify_failed", message: err?.message });
        }),
      );
    }
    const bgWebhook = scheduleBackgroundWebhook(ctx, env, {
      event: "charge_stopped",
      roomCode: code,
      deviceId: device.id,
      deviceName: previous.name || device.name,
      platform: previous.platform || "android",
      batteryLevel: previous.batteryLevel ?? 0,
      threshold: previous.threshold ?? 95,
      charging: false,
      temperatureC: previous.temperatureC ?? null,
      powerWatts: null,
      sessionId: previous.sessionId || null,
      eventId: `stop-leave-${device.id}-${stopObservedAt}`,
    });
    if (bgWebhook) stopTasks.push(bgWebhook);
    if (stopTasks.length > 0) await Promise.all(stopTasks);
  }
  return json({ ok: true });
}

async function removeDevice(request, env, ctx) {
  const bearerToken = requireBearerToken(request);
  const body = await readJson(request);
  const code = normalizeRoomCode(body.roomCode);
  const actorId = requiredId(body.deviceId, "Device ID");
  const targetId = requiredId(body.targetDeviceId, "Target device ID");
  const { room, device: actor } = await loadAuthenticatedRoom(request, env, code, bearerToken, actorId);
  await enforceRateLimitKey(`write:${room.code}:${actor.id}`, RATE_LIMIT_MAX_WRITES);

  if (targetId === actor.id) {
    throw httpError(400, "Use leave endpoint to remove this device", "INVALID_INPUT");
  }
  if (!Object.hasOwn(room.devices, targetId)) {
    throw httpError(404, "Target device is not in this pairing group", "DEVICE_NOT_FOUND");
  }
  const target = room.devices[targetId];

  const targetState = await loadDeviceState(env, code, target);
  delete room.devices[targetId];
  room.pairLocked = true;
  room.revEpoch = (room.revEpoch || 0) + 1;
  room.lanKey = randomToken(32);
  room.refreshedAt = Date.now();
  await saveRoom(env, room, ROOM_TTL_SECONDS);

  await Promise.all([
    env.CHARGE_ROOMS.delete(pushTokenKey(code, targetId)),
    env.CHARGE_ROOMS.delete(stateKey(code, targetId)),
    env.CHARGE_ROOMS.delete(alertKey(code, targetId)),
    env.CHARGE_ROOMS.delete(overheatAlertKey(code, targetId)),
    env.CHARGE_ROOMS.delete(testAlertKey(code, targetId)),
  ]);

  if (targetState.charging) {
    const stopObservedAt = Math.max(Date.now(), (targetState.observedAt || 0) + 1);
    const stopTasks = [
      notifyPeers(env, room, targetId, {
        type: "charge_stopped",
        roomCode: code,
        sourceDeviceId: targetId,
        sessionId: targetState.sessionId || "",
        observedAt: String(stopObservedAt),
      }).catch((err) => {
        console.warn({ event: "remove_stop_notify_failed", message: err?.message });
      }),
    ];
    const bgWebhook = scheduleBackgroundWebhook(ctx, env, {
      event: "charge_stopped",
      roomCode: code,
      deviceId: targetId,
      deviceName: targetState.name || target.name,
      platform: targetState.platform || "android",
      batteryLevel: targetState.batteryLevel ?? 0,
      threshold: targetState.threshold ?? 95,
      charging: false,
      temperatureC: targetState.temperatureC ?? null,
      powerWatts: null,
      sessionId: targetState.sessionId || null,
      eventId: `stop-remove-${targetId}-${stopObservedAt}`,
    });
    if (bgWebhook) stopTasks.push(bgWebhook);
    await Promise.all(stopTasks);
  }
  console.log({ event: "device_removed", actorId: actor.id, targetId });
  return json({ ok: true, removedDeviceId: targetId });
}

async function testWebhook(request, env) {
  const bearerToken = requireBearerToken(request);
  const body = await readJson(request);
  const code = normalizeRoomCode(body.roomCode);
  const expectedDeviceId = requiredId(body.deviceId, "Device ID");
  const { room, device } = await loadAuthenticatedRoom(request, env, code, bearerToken, expectedDeviceId);
  await enforceRateLimitKey(`webhook_test:${room.code}:${device.id}`, RATE_LIMIT_MAX_WEBHOOK_TEST);

  const state = await loadDeviceState(env, code, device);
  const result = await dispatchAlertWebhook(env, {
    event: "charge_test",
    roomCode: code,
    deviceId: device.id,
    deviceName: body.deviceName ? requiredName(body.deviceName) : state.name,
    platform: state.platform || device.platform || "android",
    batteryLevel: body.batteryLevel !== undefined ? clampInt(body.batteryLevel, 0, 100) : (state.batteryLevel ?? 0),
    threshold: body.threshold !== undefined ? clampInt(body.threshold, 50, 100) : (state.threshold ?? 95),
    charging: Boolean(state.charging),
    temperatureC: typeof state.temperatureC === "number" ? state.temperatureC : null,
    powerWatts: typeof state.powerWatts === "number" ? state.powerWatts : null,
    sessionId: state.sessionId || null,
    eventId: `webhook-test-${device.id}-${Date.now()}`,
  });

  return json({
    ok: true,
    configured: result.configured,
    delivered: result.delivered,
    webhookStatus: result.configured ? (result.delivered ? "delivered" : "failed") : "unconfigured",
    status: result.status ?? null,
    error: result.error ?? null,
    latencyMs: result.latencyMs ?? 0,
  });
}

async function sendAlert(request, env) {
  const bearerToken = requireBearerToken(request);
  const body = await readJson(request);
  const code = normalizeRoomCode(body.roomCode);
  const expectedDeviceId = requiredId(body.deviceId, "Device ID");
  const eventId = requiredId(body.eventId, "Event ID");
  const sourceName = requiredName(body.deviceName);
  const observedAt = statusRevision(body);
  const sessionId = optionalSession(body.sessionId);
  const level = clampInt(body.batteryLevel, 0, 100);
  const threshold = clampInt(body.threshold, 50, 100);

  const { room, device: source } = await loadAuthenticatedRoom(request, env, code, bearerToken, expectedDeviceId);
  await enforceRateLimitKey(`alert:${room.code}:${source.id}`, RATE_LIMIT_MAX_WRITES);

  const state = await loadDeviceState(env, code, source);
  const recentEventIds = Array.isArray(state.recentEventIds) ? state.recentEventIds : [];
  if (recentEventIds.includes(eventId)) {
    return json({ ok: true, duplicate: true, sent: 0 });
  }

  const testAlert = body.testAlert === true || eventId.startsWith("test-");
  const alertKind = testAlert
    ? "test"
    : (String(body.alertKind || "threshold").trim().toLowerCase() === "overheat" ? "overheat" : "threshold");
  const temperatureC = body.temperatureC !== undefined ? optionalTemperatureC(body.temperatureC) : null;

  if (!testAlert) {
    if (body.charging === false || (alertKind === "threshold" && level < threshold)) {
      return json({ ok: true, sent: 0, reason: "not_charging_at_threshold" });
    }
    const prevObservedAt = effectivePreviousObservedAt(state, Date.now());
    const sameActiveSession = Boolean(state.charging && sessionId && state.sessionId && sessionId === state.sessionId);
    if (
      (!sameActiveSession && observedAt < prevObservedAt) ||
      (sessionId && await env.CHARGE_ROOMS.get(stopKey(code, source.id, sessionId)))
    ) {
      return json({ ok: true, sent: 0, reason: "charging_cycle_stopped" });
    }
  }

  const result = await dispatchThresholdAlert({
    env,
    room,
    code,
    source,
    state,
    sourceName,
    level,
    threshold,
    sessionId,
    observedAt,
    eventId,
    testAlert,
    alertKind,
    temperatureC,
  });
  return json({ ok: true, ...result });
}

async function dispatchThresholdAlert({
  env,
  room,
  code,
  source,
  state,
  sourceName,
  level,
  threshold,
  sessionId,
  observedAt,
  eventId,
  testAlert,
  alertKind = testAlert ? "test" : "threshold",
  temperatureC = null,
}) {
  const candidates = Object.values(room.devices).filter((device) => device.id !== source.id);
  const firebaseReady = isFirebaseConfigured(env);
  const targets = firebaseReady
    ? (
      await Promise.all(
        candidates.map(async (device) => {
          const reg = await loadPushRegistration(env, code, device);
          return { device, token: reg?.token || null, platform: reg?.platform || device.platform || "android" };
        }),
      )
    ).filter((target) => typeof target.token === "string" && target.token.length >= 20)
    : [];

  const activeAlert = {
    eventId,
    sourceDeviceId: source.id,
    sourceDeviceName: sourceName,
    batteryLevel: level,
    threshold,
    sessionId: sessionId || "",
    observedAt,
    testAlert: Boolean(testAlert),
    alertKind,
    temperatureC: typeof temperatureC === "number" ? temperatureC : null,
    createdAt: Date.now(),
  };

  const webhookPayload = {
    event: alertKind === "overheat" ? "charge_overheat" : (testAlert ? "charge_test" : "charge_threshold"),
    roomCode: code,
    deviceId: source.id,
    deviceName: sourceName,
    platform: state.platform || source.platform || "android",
    batteryLevel: level,
    threshold,
    charging: !testAlert,
    temperatureC: typeof temperatureC === "number" ? temperatureC : (state.temperatureC ?? null),
    powerWatts: typeof state.powerWatts === "number" ? state.powerWatts : null,
    sessionId: sessionId || null,
    eventId,
  };

  if (targets.length === 0) {
    const [, webhookResult] = await Promise.all([
      mergeChargingAlertState(env, code, source, {
        name: sourceName,
        batteryLevel: level,
        threshold,
        observedAt,
        sessionId,
        eventId,
        testAlert,
        alertKind,
        temperatureC,
        activeAlert: candidates.length > 0 ? activeAlert : null,
      }),
      dispatchAlertWebhook(env, webhookPayload),
    ]);
    console.warn({ event: "charge_alert_no_targets", candidateCount: candidates.length, firebaseReady, alertKind });
    return {
      sent: 0,
      queuedForPoll: candidates.length,
      webhookDelivered: webhookResult.delivered,
      webhookStatus: webhookResult.configured ? (webhookResult.delivered ? "delivered" : "failed") : "unconfigured",
      reason: "no_registered_targets",
    };
  }

  // Persist activeAlert BEFORE Google OAuth / FCM so direct-polling peers always receive alerts even if OAuth/FCM fails.
  await mergeChargingAlertState(env, code, source, {
    name: sourceName,
    batteryLevel: level,
    threshold,
    observedAt,
    sessionId,
    eventId: null,
    testAlert,
    alertKind,
    temperatureC,
    activeAlert: candidates.length > 0 ? activeAlert : null,
  });

  // Launch optional webhook concurrently with FCM delivery so slow/unreachable webhooks never delay push alerts.
  const webhookPromise = dispatchAlertWebhook(env, webhookPayload);

  const collapseKind = alertKind === "test" ? "test" : (alertKind === "overheat" ? "overheat" : "charging");
  const collapseKey = await safeCollapseKey(collapseKind, source.id);
  const accessToken = await getGoogleAccessToken(env);
  const payloadData = {
    type: alertKind === "overheat" ? "charge_overheat" : "charge_threshold",
    alertKind,
    sourceDeviceId: source.id,
    roomCode: code,
    sourceDeviceName: sourceName,
    batteryLevel: String(level),
    threshold: String(threshold),
    temperatureC: typeof temperatureC === "number" ? String(temperatureC) : "",
    sessionId: sessionId || "",
    observedAt: String(observedAt),
    testAlert: String(testAlert),
    eventId,
  };

  const results = await Promise.all(
    targets.map((target) =>
      sendThresholdFcm(env, accessToken, target, payloadData, collapseKey, {
        sourceName,
        level,
        threshold,
        testAlert,
        alertKind,
        temperatureC,
      }),
    ),
  );

  const invalidTargets = results
    .map((result, index) => (result.unregistered ? targets[index] : null))
    .filter(Boolean);
  if (invalidTargets.length > 0) {
    await Promise.all(
      invalidTargets.map((target) => env.CHARGE_ROOMS.delete(pushTokenKey(code, target.device.id))),
    );
    console.warn({ event: "push_token_removed", count: invalidTargets.length });
  }

  const sent = results.filter((result) => result.ok).length;
  const webhookResult = await webhookPromise;
  if (sent === 0) {
    console.error({
      event: "charge_alert_failed",
      failures: results.map((result) => ({ status: result.status, code: result.errorCode })),
    });
    // Do NOT record eventId in recentEventIds on total FCM failure so the sender's retry can re-attempt FCM.
    throw httpError(502, "Failed to deliver alert via Firebase", "FCM_DELIVERY_FAILED");
  }

  // activeAlert was already written pre-FCM above; only record eventId in stateKey to save a KV write.
  await mergeChargingAlertState(env, code, source, {
    name: sourceName,
    batteryLevel: level,
    threshold,
    observedAt,
    sessionId,
    eventId,
    testAlert,
    alertKind,
    temperatureC,
    activeAlert: null,
    preserveAlertFlag: candidates.length > 0,
  });

  console.log({ event: "charge_alert_sent", targetCount: targets.length, sent, alertKind });
  return {
    sent,
    queuedForPoll: Math.max(0, candidates.length - sent),
    webhookDelivered: webhookResult.delivered,
    webhookStatus: webhookResult.configured ? (webhookResult.delivered ? "delivered" : "failed") : "unconfigured",
  };
}

async function mergeChargingAlertState(env, code, source, patch) {
  const latest = await loadDeviceState(env, code, source);
  const recent = Array.isArray(latest.recentEventIds) ? latest.recentEventIds : [];
  const nextEvents = patch.eventId && !recent.includes(patch.eventId)
    ? [...recent, patch.eventId].slice(-MAX_RECENT_EVENTS)
    : recent;

  if (patch.testAlert) {
    const writes = [];
    if (patch.eventId) {
      writes.push(
        saveDeviceState(env, code, {
          ...latest,
          recentEventIds: nextEvents,
        }),
      );
    }
    if (patch.activeAlert) {
      writes.push(saveAlertRecord(env, testAlertKey(code, source.id), patch.activeAlert, TEST_ALERT_TTL_SECONDS));
    }
    if (writes.length > 0) await Promise.all(writes);
    return;
  }

  const cycleStopped = patch.sessionId && Boolean(await env.CHARGE_ROOMS.get(stopKey(code, source.id, patch.sessionId)));
  const latestObserved = effectivePreviousObservedAt(latest, Date.now());
  const sameActiveSession = Boolean(
    latest.charging && patch.sessionId && latest.sessionId && patch.sessionId === latest.sessionId,
  );
  // Require strict '>' when latest state is already unplugged so equal-timestamp alerts cannot resurrect charging.
  const isNewer = latest.charging
    ? (patch.observedAt >= latestObserved || sameActiveSession)
    : patch.observedAt > latestObserved;
  if (cycleStopped || !isNewer) {
    await saveDeviceState(env, code, {
      ...latest,
      recentEventIds: nextEvents,
    });
    return;
  }

  if (patch.alertKind === "overheat") {
    const writes = [
      saveDeviceState(env, code, {
        ...latest,
        name: patch.name,
        batteryLevel: sameActiveSession ? Math.max(latest.batteryLevel ?? 0, patch.batteryLevel) : patch.batteryLevel,
        charging: true,
        sessionId: patch.sessionId || latest.sessionId || null,
        temperatureC: typeof patch.temperatureC === "number" ? patch.temperatureC : latest.temperatureC ?? null,
        hasOverheatAlert: Boolean(patch.activeAlert) || patch.preserveAlertFlag === true || latest.hasOverheatAlert === true,
        observedAt: Math.max(latestObserved, patch.observedAt),
        lastSeen: Date.now(),
        recentEventIds: nextEvents,
      }),
    ];
    if (patch.activeAlert) {
      writes.push(saveAlertRecord(env, overheatAlertKey(code, source.id), patch.activeAlert, OVERHEAT_ALERT_TTL_SECONDS));
    }
    await Promise.all(writes);
    return;
  }

  const writes = [
    saveDeviceState(env, code, {
      ...latest,
      name: patch.name,
      batteryLevel: sameActiveSession ? Math.max(latest.batteryLevel ?? 0, patch.batteryLevel) : patch.batteryLevel,
      threshold: patch.threshold,
      charging: true,
      hasThresholdAlert: Boolean(patch.activeAlert) || patch.preserveAlertFlag === true || latest.hasThresholdAlert === true,
      observedAt: Math.max(latestObserved, patch.observedAt),
      sessionId: patch.sessionId,
      lastSeen: Date.now(),
      recentEventIds: nextEvents,
    }),
  ];
  if (patch.activeAlert) {
    writes.push(saveAlertRecord(env, alertKey(code, source.id), patch.activeAlert, ALERT_TTL_SECONDS));
  }
  await Promise.all(writes);
}

async function requestStatusRefresh(request, env) {
  const bearerToken = requireBearerToken(request);
  const body = await readJson(request);
  const code = normalizeRoomCode(body.roomCode);
  const expectedDeviceId = requiredId(body.deviceId, "Device ID");
  const requestId = requiredId(body.requestId, "Refresh request ID");
  const { room, device: source } = await loadAuthenticatedRoom(request, env, code, bearerToken, expectedDeviceId);
  await enforceRateLimitKey(`refresh:${room.code}:${source.id}`, RATE_LIMIT_MAX_PAIRING);

  if (!isFirebaseConfigured(env)) {
    return json({ ok: true, requested: 0, reason: "no_registered_targets" });
  }
  const candidates = Object.values(room.devices).filter((device) => device.id !== source.id);
  const targets = (
    await Promise.all(
      candidates.map(async (device) => {
        const reg = await loadPushRegistration(env, code, device);
        return { device, token: reg?.token || null, platform: reg?.platform || device.platform || "android" };
      }),
    )
  ).filter((target) => typeof target.token === "string" && target.token.length >= 20);
  if (targets.length === 0) {
    return json({ ok: true, requested: 0, reason: "no_registered_targets" });
  }

  const collapseKey = await safeCollapseKey("status", source.id);
  const accessToken = await getGoogleAccessToken(env);
  const results = await Promise.all(
    targets.map((target) =>
      sendControlFcm(env, accessToken, target, {
        type: "status_request",
        roomCode: code,
        sourceDeviceId: source.id,
        requestId,
      }, collapseKey),
    ),
  );

  const invalidTargets = results
    .map((result, index) => (result.unregistered ? targets[index] : null))
    .filter(Boolean);
  if (invalidTargets.length > 0) {
    await Promise.all(
      invalidTargets.map((target) => env.CHARGE_ROOMS.delete(pushTokenKey(code, target.device.id))),
    );
  }

  const requested = results.filter((result) => result.ok).length;
  if (requested === 0) {
    console.error({
      event: "status_refresh_failed",
      failures: results.map((result) => ({ status: result.status, code: result.errorCode })),
    });
    throw httpError(502, "Failed to send status refresh request", "FCM_DELIVERY_FAILED");
  }
  console.log({ event: "status_refresh_requested", targetCount: targets.length, requested });
  return json({ ok: true, requested });
}

async function safeCollapseKey(prefix, sourceDeviceId) {
  const raw = `${prefix}:${sourceDeviceId}`;
  if (new TextEncoder().encode(raw).byteLength <= 64) return raw;
  const digest = await sha256(sourceDeviceId);
  return `${prefix}:${digest.slice(0, 32)}`;
}

async function sendThresholdFcm(env, accessToken, target, data, collapseKey, meta) {
  const endpoint = `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(env.FIREBASE_PROJECT_ID)}/messages:send`;
  const message = {
    token: target.token,
    data,
  };

  if (target.platform === "ios") {
    const title = meta.testAlert
      ? `ChargeLink · ${meta.sourceName}`
      : meta.alertKind === "overheat"
        ? `Overheat Warning · ${meta.sourceName}`
        : `${meta.sourceName} · ${meta.level}%`;
    const body = meta.testAlert
      ? "Cross-device notifications are working properly."
      : meta.alertKind === "overheat"
        ? `Battery reached ${typeof meta.temperatureC === "number" ? meta.temperatureC.toFixed(1) : "high"}°C while charging (${meta.level}%). Check charger & ventilation.`
        : `Reached ${meta.threshold}% target. Unplug the charger to stop reminders.`;
    message.apns = {
      headers: {
        "apns-priority": "10",
        "apns-push-type": "alert",
        "apns-collapse-id": collapseKey,
        "apns-expiration": String(Math.floor(Date.now() / 1000) + 45),
      },
      payload: {
        aps: {
          alert: { title, body },
          sound: "default",
          category: meta.testAlert ? "CHARGE_TEST" : "CHARGE_ALERT",
          "interruption-level": "time-sensitive",
          "mutable-content": 1,
        },
      },
    };
  } else {
    // Android intentionally uses data-only messages so the app validates AlertDeliveryPolicy first.
    message.android = {
      priority: "HIGH",
      ttl: "45s",
      collapse_key: collapseKey,
    };
  }

  return await postFcmMessage(env, endpoint, accessToken, message);
}

async function sendControlFcm(env, accessToken, target, data, collapseKey) {
  const endpoint = `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(env.FIREBASE_PROJECT_ID)}/messages:send`;
  const message = {
    token: target.token,
    data,
  };

  if (target.platform === "ios") {
    message.apns = {
      headers: {
        "apns-priority": "5",
        "apns-push-type": "background",
        "apns-collapse-id": collapseKey,
        "apns-expiration": String(Math.floor(Date.now() / 1000) + 60),
      },
      payload: {
        aps: {
          "content-available": 1,
        },
      },
    };
  } else {
    message.android = {
      priority: "HIGH",
      ttl: "60s",
      collapse_key: collapseKey,
    };
  }

  return await postFcmMessage(env, endpoint, accessToken, message);
}

async function postFcmMessage(env, endpoint, accessToken, message, retried = false) {
  const response = await fetch(endpoint, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ message }),
    signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
  });
  if (response.ok) return { ok: true, unregistered: false };

  // If cached Google access token was invalidated/expired early, refresh once and retry.
  if (response.status === 401 && !retried) {
    cachedGoogleToken = null;
    const freshToken = await getGoogleAccessToken(env);
    return await postFcmMessage(env, endpoint, freshToken, message, true);
  }

  const errorText = await response.text();
  let parsed = null;
  try {
    parsed = JSON.parse(errorText);
  } catch {}
  const fcmCode = parsed?.error?.details?.find((d) => typeof d?.errorCode === "string")?.errorCode;
  const errorCode = fcmCode || parsed?.error?.status || "UNKNOWN";
  const unregistered = fcmCode === "UNREGISTERED"
    || fcmCode === "SENDER_ID_MISMATCH"
    || (response.status === 400 && /not a valid FCM registration token/i.test(parsed?.error?.message || ""));

  return {
    ok: false,
    unregistered,
    status: response.status,
    errorCode,
  };
}

function isFirebaseConfigured(env) {
  return Boolean(env.FIREBASE_PROJECT_ID && env.FIREBASE_CLIENT_EMAIL && env.FIREBASE_PRIVATE_KEY);
}

async function getGoogleAccessToken(env) {
  const now = Math.floor(Date.now() / 1000);
  if (cachedGoogleToken && cachedGoogleToken.expiresAt > now + 60) return cachedGoogleToken.value;
  if (!isFirebaseConfigured(env)) {
    throw httpError(500, "Firebase push credentials are not configured on this Worker", "FIREBASE_NOT_CONFIGURED");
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
    signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
  });
  if (!response.ok) {
    await response.body?.cancel().catch(() => {});
    throw httpError(502, "Firebase service account authentication failed", "FIREBASE_AUTH_FAILED");
  }
  const token = await response.json();
  if (typeof token?.access_token !== "string" || token.access_token.length === 0) {
    throw httpError(502, "Firebase service account authentication returned an invalid token", "FIREBASE_AUTH_FAILED");
  }
  cachedGoogleToken = {
    value: token.access_token,
    expiresAt: now + Number(token.expires_in || 3600),
  };
  return cachedGoogleToken.value;
}

async function importPrivateKey(pem) {
  try {
    const normalized = String(pem || "").replace(/\\n/g, "\n");
    const base64 = normalized
      .replace("-----BEGIN PRIVATE KEY-----", "")
      .replace("-----END PRIVATE KEY-----", "")
      .replace(/\s/g, "");
    const bytes = Uint8Array.from(atob(base64), (char) => char.charCodeAt(0));
    return await crypto.subtle.importKey(
      "pkcs8",
      bytes,
      { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
      false,
      ["sign"],
    );
  } catch {
    throw httpError(502, "Firebase private key is invalid", "FIREBASE_AUTH_FAILED");
  }
}

async function enforceAccessKey(request, env) {
  const expected = typeof env.SERVER_ACCESS_KEY === "string" ? env.SERVER_ACCESS_KEY.trim() : "";
  if (!expected) return;
  await assertNotRateLimited(request, "pairing_fail", RATE_LIMIT_MAX_PAIRING_FAIL);
  const provided = (request.headers.get("X-Access-Key") || "").trim();
  if (!provided) {
    await enforceRateLimit(request, "pairing_fail", RATE_LIMIT_MAX_PAIRING_FAIL);
    throw httpError(403, "This server requires an access key", "ACCESS_KEY_REQUIRED");
  }
  const [expectedHash, providedHash] = await Promise.all([sha256(expected), sha256(provided)]);
  if (!timingSafeEqualStrings(expectedHash, providedHash)) {
    await enforceRateLimit(request, "pairing_fail", RATE_LIMIT_MAX_PAIRING_FAIL);
    throw httpError(403, "Invalid server access key", "INVALID_ACCESS_KEY");
  }
}

function normalizeRateLimitClientIp(request) {
  // Rely solely on Cloudflare-injected CF-Connecting-IP (never spoofable X-Forwarded-For).
  const raw = (request.headers.get("CF-Connecting-IP") || "unknown").trim().toLowerCase();
  if (!raw.includes(":")) return raw;
  // Normalize IPv6 addresses to their /64 prefix so rotating the lower 64 bits cannot bypass rate limits.
  const withoutZone = raw.split("%")[0];
  const [leftPart, rightPart] = withoutZone.split("::");
  const left = leftPart ? leftPart.split(":").filter(Boolean) : [];
  const right = rightPart !== undefined && rightPart ? rightPart.split(":").filter(Boolean) : [];
  const full = rightPart !== undefined
    ? [...left, ...Array(Math.max(0, 8 - left.length - right.length)).fill("0"), ...right]
    : left;
  if (full.length >= 4) {
    return `${full.slice(0, 4).map((g) => g.padStart(4, "0")).join(":")}::/64`;
  }
  return withoutZone;
}

function resetRateBucket(key, now) {
  rateBuckets.delete(key);
  if (rateBuckets.size >= MAX_RATE_BUCKETS) {
    // O(1) eviction of oldest inserted key avoids O(N) scans under IP-flooding DoS.
    const oldestKey = rateBuckets.keys().next().value;
    if (oldestKey !== undefined) rateBuckets.delete(oldestKey);
  }
  rateBuckets.set(key, { windowStart: now, count: 1 });
}

async function assertNotRateLimited(request, bucketName, maxRequests) {
  const clientIp = normalizeRateLimitClientIp(request);
  const key = `${bucketName}:${clientIp}`;
  const entry = rateBuckets.get(key);
  if (!entry || entry.count < maxRequests) return;
  let now = Date.now();
  if (!entry.windowStart || now < entry.windowStart || now - entry.windowStart >= RATE_LIMIT_WINDOW_MS) {
    rateBuckets.delete(key);
    return;
  }
  await new Promise((resolve) => setTimeout(resolve, 1));
  now = Date.now();
  if (!entry.windowStart || now < entry.windowStart || now - entry.windowStart >= RATE_LIMIT_WINDOW_MS) {
    rateBuckets.delete(key);
    return;
  }
  const retryAfterSec = Math.max(1, Math.ceil((RATE_LIMIT_WINDOW_MS - (now - entry.windowStart)) / 1000));
  throw httpError(429, "Too many requests, please wait a minute", "RATE_LIMITED", retryAfterSec);
}

async function enforceRateLimit(request, bucketName, maxRequests) {
  const clientIp = normalizeRateLimitClientIp(request);
  await enforceRateLimitKey(`${bucketName}:${clientIp}`, maxRequests);
}

async function enforceRateLimitKey(key, maxRequests) {
  let now = Date.now();
  const entry = rateBuckets.get(key);
  if (!entry || !entry.windowStart || now < entry.windowStart || now - entry.windowStart >= RATE_LIMIT_WINDOW_MS) {
    resetRateBucket(key, now);
    return;
  }
  if (entry.count >= maxRequests) {
    // Cloudflare Workers freezes Date.now() until an I/O or timer boundary.
    // Without yielding before rejecting pre-I/O endpoints (e.g. create/join),
    // Date.now() stays frozen at windowStart across repeated 429s forever.
    await new Promise((resolve) => setTimeout(resolve, 1));
    now = Date.now();
    if (!entry.windowStart || now < entry.windowStart || now - entry.windowStart >= RATE_LIMIT_WINDOW_MS) {
      resetRateBucket(key, now);
      return;
    }
    const retryAfterSec = Math.max(1, Math.ceil((RATE_LIMIT_WINDOW_MS - (now - entry.windowStart)) / 1000));
    throw httpError(429, "Too many requests, please wait a minute", "RATE_LIMITED", retryAfterSec);
  }
  entry.count += 1;
}

function requireBearerToken(request) {
  const authorization = request.headers.get("Authorization") || "";
  if (!authorization.startsWith("Bearer ")) {
    throw httpError(401, "Device authentication failed", "UNAUTHORIZED");
  }
  const token = authorization.slice(7).trim();
  if (token.length < 16 || token.length > 512) {
    throw httpError(401, "Device authentication failed", "UNAUTHORIZED");
  }
  return token;
}

async function loadAuthenticatedRoom(request, env, code, bearerToken, expectedDeviceId = null) {
  // Block already-throttled brute-force IPs BEFORE incurring a KV read.
  await assertNotRateLimited(request, "auth_fail", RATE_LIMIT_MAX_AUTH_FAIL);
  const raw = await env.CHARGE_ROOMS.get(roomKey(code));
  if (!raw) {
    await enforceRateLimit(request, "auth_fail", RATE_LIMIT_MAX_AUTH_FAIL);
    throw httpError(401, "Device authentication failed", "UNAUTHORIZED");
  }
  const room = JSON.parse(raw);
  const providedHash = await sha256(bearerToken);
  let matched = null;
  for (const candidate of Object.values(room.devices)) {
    if (typeof candidate.authHash === "string" && timingSafeEqualStrings(candidate.authHash, providedHash)) {
      matched = candidate;
    }
  }
  if (!matched || (expectedDeviceId && matched.id !== expectedDeviceId)) {
    await enforceRateLimit(request, "auth_fail", RATE_LIMIT_MAX_AUTH_FAIL);
    throw httpError(401, "Device authentication failed", "UNAUTHORIZED");
  }
  return { room, device: matched };
}

function timingSafeEqualStrings(a, b) {
  const bytesA = new TextEncoder().encode(a);
  const bytesB = new TextEncoder().encode(b);
  if (bytesA.length !== bytesB.length) return false;
  let diff = 0;
  for (let i = 0; i < bytesA.length; i++) {
    diff |= bytesA[i] ^ bytesB[i];
  }
  return diff === 0;
}

async function loadRoom(env, code) {
  const raw = await env.CHARGE_ROOMS.get(roomKey(code));
  if (!raw) throw httpError(404, "Pairing group not found, please check the code", "ROOM_NOT_FOUND");
  return JSON.parse(raw);
}

async function saveRoom(env, room, ttl) {
  await env.CHARGE_ROOMS.put(roomKey(room.code), JSON.stringify(room), { expirationTtl: ttl });
}

async function touchRoomIfAging(env, room) {
  const now = Date.now();
  const lastRefreshed = room.refreshedAt || room.createdAt || 0;
  if (now - lastRefreshed >= ROOM_REFRESH_INTERVAL_MS && Object.keys(room.devices).length > 0) {
    const raw = await env.CHARGE_ROOMS.get(roomKey(room.code));
    if (!raw) return;
    const latest = JSON.parse(raw);
    if (Object.keys(latest.devices || {}).length === 0) return;
    latest.refreshedAt = now;
    await saveRoom(env, latest, ROOM_TTL_SECONDS);
  }
}

function newDevice(id, name, authHash, now, icon = "phone", platform = "android") {
  return {
    id,
    name,
    icon,
    platform,
    authHash,
    fcmToken: null,
    threshold: 95,
    batteryLevel: 0,
    charging: false,
    reminderIntervalMinutes: 1,
    lastSeen: now,
  };
}

function publicDevice(device, pushReady = false) {
  return {
    id: device.id,
    name: device.name,
    icon: device.icon || "phone",
    platform: device.platform || "android",
    threshold: device.threshold,
    batteryLevel: device.batteryLevel,
    charging: device.charging,
    lastSeen: device.lastSeen,
    pushReady,
    // Keep observedAt strictly in the sender's clock domain (0 until first device report) so server lastSeen never poisons stoppedRevision.
    observedAt: Number(device.observedAt || 0),
    sessionId: device.sessionId || null,
    reminderIntervalMinutes: Number(device.reminderIntervalMinutes || 1),
    temperatureC: typeof device.temperatureC === "number" ? device.temperatureC : null,
    etaMinutes: typeof device.etaMinutes === "number" ? device.etaMinutes : null,
    powerWatts: typeof device.powerWatts === "number" ? device.powerWatts : null,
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
  if (!isFirebaseConfigured(env)) return 0;
  const targets = (await Promise.all(Object.values(room.devices)
    .filter((device) => device.id !== sourceId)
    .map(async (device) => {
      const reg = await loadPushRegistration(env, room.code, device);
      return { device, token: reg?.token || null, platform: reg?.platform || device.platform || "android" };
    })))
    .filter((target) => typeof target.token === "string" && target.token.length >= 20);
  if (!targets.length) return 0;

  const collapsePrefix = data.type === "charge_stopped" ? "charging" : "status";
  const collapseKey = await safeCollapseKey(collapsePrefix, sourceId);
  const accessToken = await getGoogleAccessToken(env);
  const results = await Promise.all(targets.map((target) => sendControlFcm(env, accessToken, target, data, collapseKey)));
  await Promise.all(results.map((result, index) => result.unregistered
    ? env.CHARGE_ROOMS.delete(pushTokenKey(room.code, targets[index].device.id)) : Promise.resolve()));

  const sent = results.filter((result) => result.ok).length;
  const hardFailures = results.filter((result) => !result.ok && !result.unregistered);
  if (sent === 0 && hardFailures.length > 0) {
    throw httpError(502, "Failed to sync stop notification", "FCM_DELIVERY_FAILED");
  }
  return sent;
}

function statusRevision(body) {
  if (body.observedAt === undefined) return Date.now();
  if (!Number.isSafeInteger(body.observedAt) || body.observedAt <= 0) {
    throw httpError(400, "Invalid observation timestamp", "INVALID_INPUT");
  }
  return body.observedAt;
}

function effectivePreviousObservedAt(state, now = Date.now()) {
  const prev = Number(state?.observedAt || 0);
  if (prev <= 0) return 0;
  // Self-heal if a jumped client clock wrote a revision >10 min into the future.
  if (now > 0 && prev > now + 10 * 60_000) return 0;
  return prev;
}

function optionalSession(value) {
  return value == null || value === "" ? null : requiredId(value, "Session ID");
}

function optionalDeviceIcon(value) {
  if (value === undefined || value === null || value === "") return "phone";
  const normalized = String(value).trim().toLowerCase();
  return ["phone", "tablet", "iphone", "ipad", "fold", "other"].includes(normalized) ? normalized : "phone";
}

function optionalPlatform(value) {
  if (value === undefined || value === null || value === "") return "android";
  const normalized = String(value).trim().toLowerCase();
  return normalized === "ios" ? "ios" : "android";
}

function stoppedSessions(value) {
  if (value === undefined) return new Set();
  if (!Array.isArray(value) || value.length > 8) {
    throw httpError(400, "Invalid stopped session list", "INVALID_INPUT");
  }
  return new Set(value.map((id) => requiredId(id, "Session ID")));
}

function optionalTemperatureC(value) {
  if (value === null || value === "") return null;
  if ((typeof value !== "number" && typeof value !== "string") || (typeof value === "string" && value.trim() === "")) {
    throw httpError(400, "Invalid battery temperature", "INVALID_INPUT");
  }
  const num = Number(value);
  if (!Number.isFinite(num) || num < -20 || num > 100) {
    throw httpError(400, "Invalid battery temperature", "INVALID_INPUT");
  }
  return Math.round(num * 10) / 10;
}

function optionalEtaMinutes(value) {
  if (value === null || value === "") return null;
  if ((typeof value !== "number" && typeof value !== "string") || (typeof value === "string" && value.trim() === "")) {
    throw httpError(400, "Invalid ETA minutes", "INVALID_INPUT");
  }
  const num = Math.round(Number(value));
  if (!Number.isFinite(num) || num < 0 || num > 1440) {
    throw httpError(400, "Invalid ETA minutes", "INVALID_INPUT");
  }
  return num;
}

function optionalPowerWatts(value) {
  if (value === null || value === "") return null;
  if ((typeof value !== "number" && typeof value !== "string") || (typeof value === "string" && value.trim() === "")) {
    throw httpError(400, "Invalid charging wattage", "INVALID_INPUT");
  }
  const num = Number(value);
  if (!Number.isFinite(num) || num < 0 || num > 300) {
    throw httpError(400, "Invalid charging wattage", "INVALID_INPUT");
  }
  return Math.round(num * 10) / 10;
}

function isPrivateWebhookHost(hostname) {
  const bare = String(hostname || "").replace(/^\[|\]$/g, "").toLowerCase();
  if (!bare || bare.includes("..") || bare.startsWith(".") || bare.endsWith(".")) return true;
  if (bare === "localhost" || bare.endsWith(".localhost") || bare.endsWith(".local") || bare.endsWith(".internal")) {
    return true;
  }
  if (bare.includes(":")) return true;
  const labels = bare.split(".");
  if (labels.length < 2) return true;
  const allNumericLike = labels.every((label) => (
    label.length > 0 && (/^0x[0-9a-f]+$/.test(label) || /^\d+$/.test(label))
  ));
  if (allNumericLike) {
    if (labels.length !== 4) return true;
    if (labels.some((l) => l.startsWith("0x") || (l.length > 1 && l.startsWith("0")))) return true;
    const parts = labels.map((l) => Number(l));
    if (parts.some((p) => !Number.isInteger(p) || p < 0 || p > 255)) return true;
    const [a, b] = parts;
    if (a === 0 || a === 10 || a === 127) return true;
    if (a === 169 && b === 254) return true;
    if (a === 192 && b === 168) return true;
    if (a === 172 && b >= 16 && b <= 31) return true;
    if (a === 100 && b >= 64 && b <= 127) return true;
    if (a >= 224) return true;
  }
  return false;
}

function resolveWebhookUrl(env) {
  const raw = String(env?.ALERT_WEBHOOK_URL || "").trim();
  if (!raw || /\s/.test(raw)) return null;
  let parsed;
  try {
    parsed = new URL(raw);
  } catch {
    return null;
  }
  if (parsed.protocol !== "https:") return null;
  if (parsed.username || parsed.password) return null;
  if (isPrivateWebhookHost(parsed.hostname)) return null;
  return parsed.toString();
}

async function signWebhookPayload(secret, timestampSec, bodyString) {
  const enc = new TextEncoder();
  const key = await crypto.subtle.importKey(
    "raw",
    enc.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const sig = await crypto.subtle.sign("HMAC", key, enc.encode(`${timestampSec}.${bodyString}`));
  const hex = Array.from(new Uint8Array(sig), (b) => b.toString(16).padStart(2, "0")).join("");
  return `sha256=${hex}`;
}

function scheduleBackgroundWebhook(ctx, env, payload) {
  if (!resolveWebhookUrl(env)) return null;
  const promise = dispatchAlertWebhook(env, payload);
  if (ctx && typeof ctx.waitUntil === "function") {
    ctx.waitUntil(promise);
    return null;
  }
  return promise;
}

async function dispatchAlertWebhook(env, payload) {
  const webhookUrl = resolveWebhookUrl(env);
  if (!webhookUrl) return { configured: false, delivered: false, status: null, error: null, latencyMs: 0 };
  const startedAt = Date.now();
  const timestampSec = String(Math.floor(startedAt / 1000));
  const bodyString = JSON.stringify({
    ...payload,
    timestamp: Number(timestampSec),
    source: "chargelink-worker-v4",
  });
  const headers = {
    "Content-Type": "application/json; charset=utf-8",
    "User-Agent": "ChargeLink-Worker/4",
    "X-ChargeLink-Event": String(payload.event || "charge_threshold"),
    "X-ChargeLink-Timestamp": timestampSec,
    "X-ChargeLink-Delivery": String(payload.eventId || ""),
  };
  const secret = String(env?.ALERT_WEBHOOK_SECRET || "").trim();
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), WEBHOOK_TIMEOUT_MS);
  try {
    if (secret) {
      headers["X-ChargeLink-Signature"] = await signWebhookPayload(secret, timestampSec, bodyString);
    }
    const response = await fetch(webhookUrl, {
      method: "POST",
      headers,
      body: bodyString,
      redirect: "error",
      signal: controller.signal,
    });
    const ok = response.ok;
    const status = response.status;
    await response.body?.cancel().catch(() => {});
    const latencyMs = Math.max(0, Date.now() - startedAt);
    if (ok) {
      console.log({ event: "webhook_sent", kind: payload.event, status, latencyMs });
      return { configured: true, delivered: true, status, error: null, latencyMs };
    }
    console.warn({ event: "webhook_failed", kind: payload.event, status, latencyMs });
    return { configured: true, delivered: false, status, error: `HTTP_${status}`, latencyMs };
  } catch (err) {
    const latencyMs = Math.max(0, Date.now() - startedAt);
    const code = err?.name === "AbortError" ? "TIMEOUT" : "NETWORK_ERROR";
    console.warn({ event: "webhook_error", kind: payload.event, message: err?.name || "fetch_failed", latencyMs });
    return { configured: true, delivered: false, status: null, error: code, latencyMs };
  } finally {
    clearTimeout(timer);
  }
}

function stateKey(code, deviceId) { return `state:${code}:${deviceId}`; }
function stopKey(code, deviceId, sessionId) { return `stop:${code}:${deviceId}:${sessionId}`; }
function alertKey(code, deviceId) { return `alert:${code}:${deviceId}`; }
function overheatAlertKey(code, deviceId) { return `overheat:${code}:${deviceId}`; }
function testAlertKey(code, deviceId) { return `testalert:${code}:${deviceId}`; }
function inviteKey(code) { return `invite:${code}`; }

async function loadAlertRecord(env, key) {
  const raw = await env.CHARGE_ROOMS.get(key);
  if (!raw) return null;
  try {
    const parsed = JSON.parse(raw);
    return parsed && typeof parsed === "object" ? parsed : null;
  } catch {
    return null;
  }
}

async function saveAlertRecord(env, key, record, ttlSeconds) {
  await env.CHARGE_ROOMS.put(key, JSON.stringify(record), { expirationTtl: ttlSeconds });
}

async function savePushToken(env, code, deviceId, token, platform = "android") {
  await env.CHARGE_ROOMS.put(
    pushTokenKey(code, deviceId),
    JSON.stringify({ token, platform, updatedAt: Date.now() }),
    { expirationTtl: ROOM_TTL_SECONDS },
  );
}

async function loadPushRegistration(env, code, device) {
  const raw = await env.CHARGE_ROOMS.get(pushTokenKey(code, device.id));
  if (raw) {
    try {
      const record = JSON.parse(raw);
      if (typeof record.token === "string") {
        return { token: record.token, platform: record.platform || device.platform || "android" };
      }
    } catch {
      if (typeof raw === "string") return { token: raw, platform: device.platform || "android" };
    }
  }
  return typeof device.fcmToken === "string"
    ? { token: device.fcmToken, platform: device.platform || "android" }
    : null;
}

async function readJson(request) {
  const rawContentLength = request.headers.get("Content-Length");
  if (rawContentLength !== null) {
    const parsedLength = Number(rawContentLength);
    if (!Number.isFinite(parsedLength) || parsedLength < 0) {
      throw httpError(400, "Invalid Content-Length header", "INVALID_INPUT");
    }
    if (parsedLength > MAX_BODY_BYTES) {
      throw httpError(413, "Request body too large", "PAYLOAD_TOO_LARGE");
    }
  }

  let raw = "";
  if (request.body) {
    const reader = request.body.getReader();
    const decoder = new TextDecoder();
    let totalBytes = 0;
    try {
      while (true) {
        const { done, value } = await reader.read();
        if (done) break;
        totalBytes += value.byteLength;
        if (totalBytes > MAX_BODY_BYTES) {
          await reader.cancel();
          throw httpError(413, "Request body too large", "PAYLOAD_TOO_LARGE");
        }
        raw += decoder.decode(value, { stream: true });
      }
      raw += decoder.decode();
    } finally {
      reader.releaseLock();
    }
  }

  try {
    const parsed = JSON.parse(raw);
    if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
      throw new Error("Expected JSON object");
    }
    return parsed;
  } catch (err) {
    if (err?.status) throw err;
    throw httpError(400, "Invalid JSON payload", "INVALID_JSON");
  }
}

function requiredName(value) {
  const name = String(value || "").replace(/[\u0000-\u001F\u007F]/g, " ").replace(/\s+/g, " ").trim();
  if (!name || name.length > 32) {
    throw httpError(400, "Invalid device name", "INVALID_INPUT");
  }
  return name;
}

const FORBIDDEN_IDS = new Set(["__proto__", "constructor", "prototype"]);

function requiredId(value, label) {
  const id = String(value || "").trim();
  if (!id || id.length > 100 || !/^[A-Za-z0-9._:-]+$/.test(id) || FORBIDDEN_IDS.has(id)) {
    throw httpError(400, `Invalid ${label}`, "INVALID_INPUT");
  }
  return id;
}

function requiredToken(value) {
  const token = String(value || "").trim();
  if (token.length < 20 || token.length > 4096) {
    throw httpError(400, "Invalid push token format", "INVALID_INPUT");
  }
  return token;
}

function normalizeRoomCode(value) {
  const code = String(value || "").toUpperCase().trim();
  if (!/^[23456789A-HJ-NP-Z]{8}$/.test(code)) {
    throw httpError(400, "Invalid pairing code format", "INVALID_CODE");
  }
  return code;
}

function clampInt(value, min, max) {
  const number = Math.round(Number(value));
  if (!Number.isFinite(number) || number < min || number > max) {
    throw httpError(400, "Value out of allowed range", "INVALID_INPUT");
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

function httpError(status, message, code = "ERROR", retryAfterSec = undefined) {
  return Object.assign(new Error(message), { status, code, retryAfterSec });
}

function securityHeaders() {
  return {
    "X-Content-Type-Options": "nosniff",
    "Cache-Control": "no-store",
    "Strict-Transport-Security": "max-age=31536000; includeSubDomains",
    "Referrer-Policy": "no-referrer",
    "X-Frame-Options": "DENY",
    "Content-Security-Policy": "default-src 'none'; frame-ancestors 'none'",
    "Permissions-Policy": "camera=(), microphone=(), geolocation=()",
  };
}

function json(value, status = 200, extraHeaders = undefined) {
  return new Response(JSON.stringify(value), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      ...securityHeaders(),
      ...(extraHeaders || {}),
    },
  });
}
