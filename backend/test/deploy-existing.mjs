import assert from "node:assert/strict";
import { deployExisting } from "../scripts/deploy-existing.mjs";

const bindings = [
  { name: "CHARGE_ROOMS", type: "kv_namespace", namespace_id: "original-namespace" },
  { name: "FIREBASE_PROJECT_ID", type: "plain_text", text: "test-project" },
  { name: "FIREBASE_CLIENT_EMAIL", type: "secret_text" },
  { name: "FIREBASE_PRIVATE_KEY", type: "secret_text" },
  { name: "ALERT_WEBHOOK_URL", type: "secret_text" },
  { name: "ALERT_WEBHOOK_SECRET", type: "secret_text" },
];
let writes = 0;
const request = async (url, options) => {
  if (options.method === "PUT") {
    writes++;
    assert.ok(url.endsWith("?bindings_inherit=strict"));
    const metadata = JSON.parse(await options.body.get("metadata").text());
    assert.equal(metadata.main_module, "worker.js");
    assert.deepEqual(metadata.bindings, bindings.map(b => ({ name: b.name, type: "inherit" })));
    assert.ok(metadata.keep_bindings.includes("secret_text"));
    assert.equal(await options.body.get("worker.js").text(), "export default {};");
    return Response.json({ success: true, result: {} });
  }
  return Response.json({ success: true, result: { bindings, compatibility_date: "2026-08-23" } });
};
const res = await deployExisting({ accountId: "test", apiToken: "fake-test-token", source: "export default {};", request });
assert.equal(res.deployed, true);
assert.equal(res.existingBindingsPreserved, true);
assert.ok(res.preservedBindings.includes("ALERT_WEBHOOK_URL"));
assert.ok(res.preservedBindings.includes("ALERT_WEBHOOK_SECRET"));
assert.equal(writes, 1);

// Post-deploy verification must fail if a pre-existing webhook secret disappears after PUT
let getCount = 0;
await assert.rejects(
  deployExisting({
    accountId: "test",
    apiToken: "fake",
    source: "export default {};",
    request: async (_url, options) => {
      if (options.method === "PUT") return Response.json({ success: true, result: {} });
      getCount++;
      return Response.json({
        success: true,
        result: { bindings: getCount === 1 ? bindings : bindings.filter(b => b.name !== "ALERT_WEBHOOK_URL") },
      });
    },
  }),
  /ALERT_WEBHOOK_URL/,
);

await assert.rejects(deployExisting({ accountId: "test", apiToken: "fake", source: "", request: async () => Response.json({ success: true, result: { bindings: [] } }) }), /CHARGE_ROOMS/);
await assert.rejects(deployExisting({ accountId: "test", apiToken: "fake", source: "", request: async () => Response.json({ success: true, result: { bindings: bindings.slice(0, 2) } }) }), /FIREBASE_CLIENT_EMAIL/);
assert.equal(writes, 1, "missing existing bindings must prevent upload");
console.log("Existing Worker deployment preservation tests passed");
