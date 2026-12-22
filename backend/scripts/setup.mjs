#!/usr/bin/env node
/**
 * Interactive one-command self-hosting setup wizard for ChargeLink Cloudflare Worker.
 * Guides open-source users through Wrangler login, Firebase Service Account secret upload,
 * optional SERVER_ACCESS_KEY protection, and Worker deployment without hardcoding secrets.
 */
import { createInterface } from "node:readline/promises";
import { stdin as input, stdout as output } from "node:process";
import { readFile } from "node:fs/promises";
import { spawnSync } from "node:child_process";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const backendDir = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const npxBin = process.platform === "win32" ? "npx.cmd" : "npx";
const rl = createInterface({ input, output });

function runWrangler(args, stdinText = undefined) {
  const res = spawnSync(npxBin, ["wrangler", ...args], {
    cwd: backendDir,
    input: stdinText,
    stdio: stdinText === undefined ? "inherit" : ["pipe", "inherit", "inherit"],
    encoding: "utf8",
  });
  if (res.error) {
    throw new Error(`Failed to invoke wrangler: ${res.error.message}`);
  }
  if (res.status !== 0) {
    throw new Error(`wrangler ${args[0]} failed with exit code ${res.status}`);
  }
}

async function main() {
  console.log("\n⚡ ChargeLink Cloudflare Worker Self-Hosting Wizard (FGESTUDIO)\n");
  console.log("This script deploys ChargeLink to YOUR Cloudflare account.");
  console.log("No credentials are stored in git or sent anywhere outside Cloudflare.\n");

  const doLogin = (await rl.question("Step 1/4: Run `wrangler login` now? (Y/n): ")).trim().toLowerCase();
  if (doLogin !== "n") {
    runWrangler(["login"]);
  }

  console.log("\nStep 2/4: Deploy Worker & bind CHARGE_ROOMS KV namespace...");
  runWrangler(["deploy"]);

  console.log("\nStep 3/4: Upload Firebase Service Account secrets to Cloudflare Worker");
  const jsonPath = (await rl.question("Path to your Firebase service account JSON file (or press Enter to skip): ")).trim();
  if (jsonPath) {
    const cleaned = jsonPath.replace(/^['"]|['"]$/g, "");
    const sa = JSON.parse(await readFile(cleaned, "utf8"));
    if (!sa.project_id || !sa.client_email || !sa.private_key) {
      throw new Error("Invalid Firebase service account JSON: missing project_id, client_email, or private_key.");
    }
    runWrangler(["secret", "put", "FIREBASE_PROJECT_ID"], sa.project_id);
    runWrangler(["secret", "put", "FIREBASE_CLIENT_EMAIL"], sa.client_email);
    runWrangler(["secret", "put", "FIREBASE_PRIVATE_KEY"], sa.private_key);
    console.log("✓ Firebase secrets uploaded to Cloudflare Worker. You may safely delete the local JSON file.");
  } else {
    console.log("Skipped Firebase secrets. Run `npx wrangler secret put FIREBASE_PROJECT_ID / FIREBASE_CLIENT_EMAIL / FIREBASE_PRIVATE_KEY` later.");
  }

  console.log("\nStep 4/4: Optional private SERVER_ACCESS_KEY (strongly recommended)");
  const accessKey = (await rl.question("Enter a private access passphrase (or press Enter to skip): ")).trim();
  if (accessKey) {
    runWrangler(["secret", "put", "SERVER_ACCESS_KEY"], accessKey);
    console.log("✓ SERVER_ACCESS_KEY configured. Enter this same passphrase in the ChargeLink app.");
  }

  console.log("\n✅ Done! Open https://<your-worker>.workers.dev/health to verify `ok: true` and `firebaseConfigured: true`.\n");
}

main()
  .catch((err) => {
    console.error(`\n❌ Setup stopped: ${err.message}`);
    process.exitCode = 1;
  })
  .finally(() => rl.close());
