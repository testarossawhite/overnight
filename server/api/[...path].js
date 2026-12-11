// Vercel serverless entry: every /api/* route, handled by the same
// api-core.mjs the local Node server and the tests run. Static identity page
// from public/; COINGECKO_API_KEY from project env vars, server-side only.
// /.well-known/assetlinks.json is rewritten here by vercel.json so the
// Android fingerprint can come from an env var instead of a commit.
import { handleApiSafely } from "../api-core.mjs";

export default async function handler(req, res) {
  const url = new URL(req.url, "http://localhost");
  if (!(await handleApiSafely(req, res, url))) {
    res.writeHead(404, { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" });
    res.end(JSON.stringify({ error: "Unknown API route." }));
  }
}
