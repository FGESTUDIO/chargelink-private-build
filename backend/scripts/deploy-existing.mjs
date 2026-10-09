import { readFile } from "node:fs/promises";
import { fileURLToPath } from "node:url";
import { resolve } from "node:path";

export async function deployExisting({ accountId, apiToken, source, request = fetch }) {
  if (!accountId || !apiToken) throw new Error("Missing Cloudflare repository credentials");
  const endpoint = `https://api.cloudflare.com/client/v4/accounts/${encodeURIComponent(accountId)}/workers/scripts/charge-link-api`;
  async function api(url, options = {}) {
    const response = await request(url, {
      ...options, headers: { Authorization: `Bearer ${apiToken}` }, signal: AbortSignal.timeout(30_000),
    });
    const result = await response.json();
    if (!response.ok || !result.success) throw new Error(`Cloudflare request failed (HTTP ${response.status})`);
    return result.result;
  }
  const settings = await api(`${endpoint}/settings`);
  const bindings = settings.bindings || [];
  const kv = bindings.find(b => b.name === "CHARGE_ROOMS" && b.type === "kv_namespace");
  if (!kv?.namespace_id) throw new Error("Existing CHARGE_ROOMS binding is missing; deployment stopped");
  for (const name of ["FIREBASE_PROJECT_ID", "FIREBASE_CLIENT_EMAIL", "FIREBASE_PRIVATE_KEY"]) {
    if (!bindings.some(b => b.name === name)) throw new Error(`Existing ${name} binding is missing; deployment stopped`);
  }
  const metadata = {
    main_module: "worker.js", compatibility_date: settings.compatibility_date || "2026-08-23",
    compatibility_flags: settings.compatibility_flags || [],
    // Strictly inherit existing bindings; never create or rebind a KV namespace.
    bindings: bindings.map(b => ({ name: b.name, type: "inherit" })),
    keep_bindings: ["kv_namespace", "plain_text", "secret_text"],
    annotations: { "workers/message": "ChargeLink 0.1.6: stop-cycle sync and validated reminders" },
  };
  for (const field of ["observability", "logpush", "limits", "usage_model"]) {
    if (settings[field] !== undefined) metadata[field] = settings[field];
  }
  const form = new FormData();
  form.append("metadata", new Blob([JSON.stringify(metadata)], { type: "application/json" }), "metadata.json");
  form.append("worker.js", new Blob([source], { type: "application/javascript+module" }), "worker.js");
  await api(`${endpoint}?bindings_inherit=strict`, { method: "PUT", body: form });
  const after = await api(`${endpoint}/settings`);
  const actual = after.bindings?.find(b => b.name === "CHARGE_ROOMS" && b.type === "kv_namespace");
  if (actual?.namespace_id !== kv.namespace_id) throw new Error("CHARGE_ROOMS binding verification failed");
  return { deployed: true, existingBindingsPreserved: true };
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  try {
    const source = await readFile(new URL("../src/worker.js", import.meta.url), "utf8");
    const result = await deployExisting({
      accountId: process.env.CLOUDFLARE_ACCOUNT_ID, apiToken: process.env.CLOUDFLARE_API_TOKEN, source,
    });
    console.log("Existing ChargeLink Worker updated; KV and Firebase bindings preserved.");
    if (!result.deployed) process.exitCode = 1;
  } catch (error) {
    console.error(error.message);
    process.exitCode = 1;
  }
}
