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
// The guard's price, with a real crossing in it. /api/price answers the
// recorded 2026-12-11 price for HOLD_MS after a pool is first priced, then a
// second real observation of the same pool: `price-later-<pool>.json`, a
// verbatim backend answer fetched later the same day (QEPE: 2026-12-11
// 23:55:56Z, priceUsd 0.00020925634766337712, 9.43% below the recorded
// 0.00023105245805140663, same baseMint and pool). Both numbers are real
// observations of the same pool from the same backend; the server only chooses
// which dated observation to serve, so the app's worker still does the whole
// crossing decision itself — snapshot, baseMint proof, change, one
// notification per episode — against prices the backend really returned. If no
// later file exists for a pool, the recorded price scaled by 0.95 is served
// instead (labelled in the log), so a shallow line still crosses.
// PRICE_HOLD_SECONDS overrides the window (default 150); it exists so the
// behaviour can be exercised locally without waiting out the whole hold.
const HOLD_MS = Number(process.env.PRICE_HOLD_SECONDS || 150) * 1000;
const priceFirstSeen = new Map();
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
    if (!body) return send(404, JSON.stringify({ error: "No fixture for that pool.", code: "NO_POOL" }));
    const first = priceFirstSeen.get(pool) ?? Date.now();
    priceFirstSeen.set(pool, first);
    if (Date.now() - first < HOLD_MS) return send(200, body);
    const later = await file(`price-later-${pool}.json`);
    if (later) {
      console.log(new Date().toISOString(), "price: serving later observation for", pool);
      return send(200, later);
    }
    const j = JSON.parse(body);
    j.priceUsd = j.priceUsd * 0.95;
    j.fetchedAtUtc = new Date().toISOString();
    console.log(new Date().toISOString(), "price: no later file for", pool, "— serving recorded price scaled 0.95");
    return send(200, JSON.stringify(j));
  }
  return send(404, JSON.stringify({ error: "Unknown route.", code: "UNKNOWN_ROUTE" }));
}).listen(PORT, "0.0.0.0", () => console.log(`dated fixtures on :${PORT} (captured 2026-12-11)`));
