// Dated real fixtures for CI, and nothing else.
//
// Every file in ci/fixtures/ is a verbatim response of our own backend
// (server/), captured locally on 2026-12-11 between 14:57 and 14:58 UTC from
// live CoinGecko data: tonight's examples found by rule, the full verdicts for
// those three coins plus SOL, a 4-sleep coin the backend refuses to calibrate,
// a coin with no complete sleep, the guard's price for each pool, and two real
// error answers. The CoinGecko key was in the local server's environment; it
// is not in these files, this repo, CI or any APK.
//
// Why: CI must prove the exact app on an emulator without a secret and
// without making the production backend a test dependency. The `ci` build
// type points here; release has no fixture path at all and always fetches
// live. Screenshots taken in CI therefore show real numbers with their real
// date on them — the app prints the age, so nobody can mistake them for fresh.
//
// An unknown mint gets the backend's real NO_POOL answer shape, an unknown
// pool a 404. Nothing is synthesised to make a screen look better.
import { createServer } from "node:http";
import { readFile } from "node:fs/promises";
import { join } from "node:path";
import { fileURLToPath } from "node:url";

const DIR = join(fileURLToPath(new URL(".", import.meta.url)), "fixtures");
const PORT = Number(process.env.PORT || 8787);
const safe = (s) => /^[1-9A-HJ-NP-Za-km-z]{20,60}$/.test(s || "");

createServer(async (req, res) => {
  const url = new URL(req.url, "http://fixture");
  const send = (code, body) => {
    res.writeHead(code, { "content-type": "application/json; charset=utf-8" });
    res.end(body);
  };
  const file = async (name) => { try { return await readFile(join(DIR, name), "utf8"); } catch { return null; } };
  console.log(new Date().toISOString(), req.method, url.pathname + url.search);

  if (url.pathname === "/api/examples") return send(200, await file("examples.json"));
  if (url.pathname === "/api/health") return send(200, await file("health.json"));
  if (url.pathname === "/api/check") {
    const mint = url.searchParams.get("mint") || "";
    if (!safe(mint) || mint.length < 32) return send(400, await file("error-invalid-mint.json"));
    const body = await file(`check-${mint}.json`);
    return body ? send(200, body) : send(404, await file("error-no-pool.json"));
  }
  if (url.pathname === "/api/price") {
    const pool = url.searchParams.get("pool") || "";
    const body = safe(pool) ? await file(`price-${pool}.json`) : null;
    return body ? send(200, body)
      : send(404, JSON.stringify({ error: "No fixture for that pool.", code: "NO_POOL" }));
  }
  return send(404, JSON.stringify({ error: "Unknown route.", code: "UNKNOWN_ROUTE" }));
}).listen(PORT, "0.0.0.0", () => console.log(`dated fixtures on :${PORT} (captured 2026-12-11)`));
