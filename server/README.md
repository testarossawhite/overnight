# Overnight backend

Can you leave this coin alone tonight? This is the thin server behind the
native Android app in the repo root: it holds the CoinGecko key so the APK
never does, runs all the sleep mathematics in one tested place, and serves the
wallet identity domain. Zero npm dependencies, Node ≥ 20.

```
math.mjs        pure sleep mathematics — distributions, wake curve,
                calibrated threshold, replays, verdict hash. No network.
api-core.mjs    four narrow routes, cache, per-client rate limit, 429 hard
                stop. Not a proxy.
server.mjs      local Node server (identity page + API)
api/[...path].js  the same core as a Vercel serverless function
public/         identity page, privacy, icon, favicon
test.mjs        31 tests: every 2026-12-11 spike number reproduced exactly
                from dated real fixtures, plus synthetic edges
API.md          the phone's contract, with real truncated responses
```

## Run and test

```sh
cd server
node --test test.mjs          # no key, no network
COINGECKO_API_KEY=... node server.mjs   # or a local .env, see .env.example
```

## Deploy (Vercel)

The repo root is the Android app, so the Vercel project's **Root Directory
must be `server`** — that is the only non-default setting.

1. Vercel → Add New Project → import `testarossawhite/overnight`.
2. **Root Directory: `server`**. Framework preset: Other (vercel.json already
   pins `framework: null`, `outputDirectory: public`, function duration and
   the `/.well-known/assetlinks.json` rewrite). No build command, no install
   command needed — there are no dependencies.
3. Environment Variables: `COINGECKO_API_KEY` (Production + Preview).
   Optionally later, when the final APK exists:
   `OVERNIGHT_ANDROID_CERT_SHA256` (see `.env.example`; this is what turns
   assetlinks from an honest `[]` into a verifiable statement).
4. Deploy, then check `/api/health` (`mode: "live"`), `/` (identity + icon),
   `/favicon.ico`, and one real `/api/check?mint=…`.
5. Point the Android app's base URL **and** its `DappIdentity` URI at the
   production domain (identity icon stays `favicon.ico`, relative).

Free tier is enough: a cold mint check is 3 CoinGecko calls, examples are
shared for 15 minutes, the night guard is 1 call per check, and caches are
in-memory per instance (a cold instance simply pays the cold cost again —
correctness never depends on them).

## Method in one paragraph

Hourly closes, never candle lows (thin pools print anomalous wicks — a ~$3.34
tokenised stock printed $0.00014858; we count and print those wicks instead of
believing them). A sleep is a complete 1/4/8/24-hour window starting every
hour, last 7 days or the coin's whole life; windows overlap and every number
carries its n. Dip, recovery, the whole wake-rate curve, a mechanically
calibrated threshold (at most 1 sleep in 10, refused under 10 sleeps), and
three real-night replays chosen by printed rules. Descriptive, never a
forecast, no score. Full contract and limits: [API.md](API.md).

Data by CoinGecko. Sleep distributions, thresholds and replays are
Overnight's own arithmetic over CoinGecko candles.
