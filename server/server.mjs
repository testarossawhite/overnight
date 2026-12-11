// Overnight backend, local — zero-dependency Node (>=20). Serves the identity
// page and delegates every /api/* route (and /.well-known/assetlinks.json) to
// api-core.mjs, the same code the Vercel serverless function runs, so
// COINGECKO_API_KEY never reaches the phone, the APK or the repo on any host.
import { createServer } from "node:http";
import { readFile } from "node:fs/promises";
import { extname, join, normalize } from "node:path";
import { fileURLToPath } from "node:url";
import { handleApiSafely, sendJson, hasApiKey } from "./api-core.mjs";

const ROOT = fileURLToPath(new URL(".", import.meta.url));
const PUBLIC = join(ROOT, "public");
const PORT = Number(process.env.PORT || 3000);
const MIME = { ".html": "text/html; charset=utf-8", ".css": "text/css; charset=utf-8",
  ".js": "text/javascript; charset=utf-8", ".svg": "image/svg+xml", ".png": "image/png",
  ".ico": "image/x-icon", ".json": "application/json; charset=utf-8" };

createServer(async (req, res) => {
  try {
    const url = new URL(req.url, "http://localhost");
    if (await handleApiSafely(req, res, url)) return;
    if (req.method !== "GET") return sendJson(res, 405, { error: "GET only" });
    const rel = url.pathname === "/" ? "index.html" : normalize(url.pathname).replace(/^[/\\]+/, "");
    const file = join(PUBLIC, rel);
    if (!file.startsWith(PUBLIC)) return sendJson(res, 403, { error: "Forbidden" });
    try {
      const data = await readFile(file);
      res.writeHead(200, { "content-type": MIME[extname(file)] ?? "application/octet-stream" });
      res.end(data);
    } catch { sendJson(res, 404, { error: "Not found" }); }
  } catch (e) { sendJson(res, 500, { error: e.message ?? "Internal error", code: e.code ?? null }); }
}).listen(PORT, () => console.log(
  `Overnight backend on http://localhost:${PORT} (mode: ${hasApiKey() ? "live" : "no COINGECKO_API_KEY"})`));
