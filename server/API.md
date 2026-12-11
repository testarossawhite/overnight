# Overnight backend — API contract

The phone's whole contract. Four narrow GET routes, JSON, no auth (there is
nothing private to protect and no account to protect it with), CORS `*` for
GET. This is **not a CoinGecko proxy**: nothing outside these questions is
reachable, the key lives only in server environment variables, and all sleep
mathematics runs server-side in `math.mjs` so there is exactly one tested copy
of it. The Android app should never recompute a statistic — if a screen needs
a number that is not here, it gets added here with a test.

Base URL: the production domain (also the wallet identity domain). Locally:
`node server.mjs` → `http://localhost:3000`.

Conventions the app can rely on:

- **Percent is percent.** `-37.8` means −37.8%, already rounded (2 dp for
  dips, 1 dp for shares). Thresholds are negative whole percent (`-54`).
- **Every share carries its count and n.** Print the count first
  ("25 of 33 sleeps"), the percent second, if at all.
- **Times are UTC ISO strings** (`2026-12-11T14:53:53.229Z`). The app converts
  to the phone's zone for display and keeps UTC in the method line.
- **`fetchedAtUtc` + `cache`** are on every data response. A stored verdict
  must always be shown with its age; stale never dresses as fresh.
- **Errors** are `{"error": "<human sentence>", "code": "<CODE>", ...}` with a
  real HTTP status. The sentence is written to be shown to a person as-is.
- **Attribution** (`attribution`) rides every response: "Data by CoinGecko…".
- `null` means *measured and absent* (no recovery because nothing dipped 20%;
  no control because you asked about SOL), never "failed to load".

## GET /api/check?mint=<base58>

The whole verdict in one response — Vonis, strip, Night Replay, slider, pact
and morning report need no second call. Cold: 3 CoinGecko calls (pools +
hourly 336 + 15-minute 672), +1 when the 30-minute SOL control is also cold;
10-minute cache per mint; measured cold 1.6–4.4 s, cache hit ~7 ms. Payload
~50 KB for a young coin, ~185 KB for a full 7 days (every 8-hour sleep carries
its real staircase; Vercel gzips it). Store the whole JSON on the phone.

A mint only, never a ticker. Validation is real base58 **and** 32 bytes, so a
ticker, a 44-char string of `z`, or an EVM address all fail cleanly.

| Field | What the app does with it |
|---|---|
| `token` `pool` | Name/symbol; pool address (the guard watches **this**), DEX, **quote token as read, never assumed** (QEPE quotes WBTC — print it), age, traders, reported reserve (label it reported), price, 1 h/24 h change, and `pool.selection` (rule + pools seen/as-base/as-quote + coverage) for the method screen |
| `fetchedAtUtc` `dataThroughUtc` `period` | Age cap, "data through", last-7-days vs whole-life label, `overlappingWindows: true` |
| `candles` | Hourly count, span, missing hours, `deadHours7d` (hours the pool existed and did not trade), `anomalousWicks` count/of/definition + the single worst real candle, dated, for the method screen |
| `confidence` | `none` / `too-few` / `young` / `limited` / `established` + a printed label. Never hide it |
| `normalHour` | p50/p90 absolute hourly move + n — "a normal hour here is ±15.1%" |
| `headline` | Mechanically written lines (`typicalDipPct`, `line`, `genericLine`, `recoveryLine`). Use or re-voice; the numbers in them are the fields below |
| `horizons."1"/"4"/"8"/"24"` | `stats` (or `null` + `note` when refused), `candleMinutes` (15 for 1 h), `strip[]` = one `{startUtc, dipPct, endPct}` per real window, chronological. Sort a copy for the strip; identity travels with the mark |
| `horizons.*.stats` | `n`, `dipMedianPct`, `dipP10Pct` (a bad night), `dipP90Pct`, `dipWorstPct`, `peakMedianPct`, `endMedianPct`, `dipped20/30/50`, `wokeDown20`, `wokeUp20`, `recovered` (`{count, of, sharePct}` or `null`), `genericAlert`, `windowsWithDeadHours` |
| `sleeps8[]` | **Every** 8-hour sleep: start, dip/peak/end, candles vs expected, `path[]` = `{offsetHours, atUtc, changePct}` starting at 0, one point per close that exists. Dead hours are absent points with real offsets — draw the staircase, never interpolate. Tapping a strip mark replays that night from here, offline |
| `history8` | All fetched history (≤336 h) beside the last 7 days, or `null` when it would say nothing more |
| `wakeCurve8[]` | The slider's whole curve, −1% to −95% whole percent: `{thresholdPct, wakes, n, sharePct}`, monotone. The sentence under the thumb is a lookup, not arithmetic |
| `suggestedThreshold` | `thresholdPct` + `wakes/n/sharePct` + `reason` (printed), `floored`/`capped` flags — or `refused: true, thresholdPct: null` with the refusal sentence when fewer than 10 sleeps have ever happened. **A refusal is a screen, not an error** |
| `genericAlert` | The −10% line everyone else ships, on this coin: wakes/n/share |
| `replays` | `typical` / `worst` / `latest`, each chosen by the printed `rule`, with path, dip/end, `deeperThan` + `n` (for the morning report's "worse than 19 of 30"), and `genericAlert` / `calibratedAlert` crossings: `episodes` (times it would have woken you, counted as episodes below the line), first crossing offset + UTC, `endedBelow`. `calibratedAlert` is `null` when calibration was refused |
| `control` | SOL/USDC, same arithmetic, cached 30 min: median dip, n, generic wakes, `stripDipPct` for the same-scale comparison. `null` when the mint is SOL itself |
| `verdictHash` | `sha256` + the exact `input` string. The signed night pact includes the hash, so "the numbers I decided on" can be rechecked later. A hash nobody can recompute is decoration, hence the input |
| `method` | Path/windows definitions, five printed limits, CoinGecko endpoints — the method screen, verbatim if wanted |
| `cost` `cache` | Upstream calls this response actually cost (0 on a hit) + endpoints; cache hit/age/TTL |

Real response, truncated (QEPE, fetched 2026-12-11T14:53:53Z, local server;
numbers move — the shape does not):

```json
{
 "service": "overnight",
 "mint": "A5uLjxNRJEJeR7gUGYGJJePXkFC6Wijq7neJnh3s5AaL",
 "token": {
  "name": "Quantum Pepe",
  "symbol": "QEPE",
  "imageUrl": "https://coin-images.coingecko.com/coins/images/102180650/large/sw0fw9thlxak2tzzevt84bio2smz.?1796974878"
 },
 "pool": {
  "address": "ctAdHpqLb6XFdKMjhKHRnv28uP6pe3f66ABUDv7CKhG",
  "name": "QEPE / WBTC",
  "dex": "pumpswap",
  "dexName": "PumpSwap",
  "quote": {
   "mint": "3NZ9JMVBmGAqocybic2c7LQCJScmgsAZ6vQqTDzcqmJh",
   "symbol": "WBTC",
   "name": "Wrapped BTC (Wormhole)"
  },
  "createdAtUtc": "2026-12-09T23:20:45Z",
  "ageHours": 39.6,
  "reserveUsdReported": 49373.6132,
  "volume24hUsd": 1396801.57152774,
  "uniqueTraders24h": 5233,
  "priceUsd": 0.0002342630657,
  "change1hPct": 1.56,
  "change24hPct": -61.05,
  "selection": {
   "rule": "Mint as base token, most unique traders in 24 h, 24 h volume as tiebreak. Reserve never decides.",
   "poolsSeen": 20,
   "poolsWithMintAsBase": 4,
   "poolsWithMintAsQuote": 16,
   "coverage": "First page of CoinGecko tokens/{mint}/pools (up to 20 pools)."
  }
 },
 "fetchedAtUtc": "2026-12-11T14:53:53.229Z",
 "dataThroughUtc": "2026-12-11T15:00:00.000Z",
 "period": {
  "label": "the coin's whole life (younger than 7 days)",
  "youngerThan7d": true,
  "primaryHorizonHours": 8,
  "overlappingWindows": true
 },
 "candles": {
  "hourly": 40,
  "spanHours": 40,
  "firstUtc": "2026-12-09T23:00:00.000Z",
  "lastUtc": "2026-12-11T14:00:00.000Z",
  "missingHours": 0,
  "deadHours7d": 128,
  "anomalousWicks": {
   "count": 0,
   "of": 40,
   "definition": "low below half of min(open, close), or high above twice max(open, close). Counted and printed, never used.",
   "worst": null
  }
 },
 "confidence": {
  "level": "young",
  "label": "A young coin: 33 overlapping sleeps over 40 hours. The regime can change overnight."
 },
 "normalHour": {
  "p50Pct": 15.13,
  "p90Pct": 38.51,
  "n": 39,
  "note": "Absolute hourly close-to-close move, last 7 days, consecutive hours only."
 },
 "headline": {
  "typicalDipPct": -37.8,
  "line": "33 8-hour sleeps have ever happened in QEPE. The typical dip was -37.8%.",
  "genericLine": "A generic -10% alert would have woken you on 25 of 33 of them — and on 7 of 162 sleeps in SOL.",
  "recoveryLine": "Of the 24 sleeps that dipped at least 20%, 1 had recovered above -5% by morning."
 },
 "horizons": {
  "8": {
   "hours": 8,
   "candleMinutes": 60,
   "note": null,
   "stats": {
    "n": 33,
    "dipMedianPct": -37.8,
    "dipP10Pct": -53.34,
    "dipP90Pct": 5.99,
    "dipWorstPct": -57.75,
    "peakMedianPct": 21.51,
    "endMedianPct": -19.76,
    "dipped20": {
     "count": 24,
     "sharePct": 72.7
    },
    "dipped30": {
     "count": 19,
     "sharePct": 57.6
    },
    "dipped50": {
     "count": 7,
     "sharePct": 21.2
    },
    "wokeDown20": {
     "count": 16,
     "sharePct": 48.5
    },
    "wokeUp20": {
     "count": 7,
     "sharePct": 21.2
    },
    "recovered": {
     "count": 1,
     "of": 24,
     "sharePct": 4.2
    },
    "genericAlert": {
     "thresholdPct": -10,
     "wakes": 25,
     "n": 33,
     "sharePct": 75.8
    },
    "windowsWithDeadHours": 0
   },
   "strip": [
    {
     "startUtc": "2026-12-09T23:00:00.000Z",
     "dipPct": 196.92,
     "endPct": 1384.58
    },
    {
     "startUtc": "2026-12-10T00:00:00.000Z",
     "dipPct": 155.96,
     "endPct": 378.35
    }
   ]
  },
  "1, 4, 24": "(same shape)"
 },
 "sleeps8": [
  {
   "startUtc": "2026-12-09T23:00:00.000Z",
   "dipPct": 196.92,
   "peakPct": 2269.72,
   "endPct": 1384.58,
   "candles": 8,
   "expectedCandles": 8,
   "path": [
    {
     "offsetHours": 0,
     "atUtc": "2026-12-09T23:00:00.000Z",
     "changePct": 0
    },
    {
     "offsetHours": 1,
     "atUtc": "2026-12-10T00:00:00.000Z",
     "changePct": 196.92
    },
    {
     "offsetHours": 2,
     "atUtc": "2026-12-10T01:00:00.000Z",
     "changePct": 723.45
    },
    {
     "offsetHours": 3,
     "atUtc": "2026-12-10T02:00:00.000Z",
     "changePct": 660
    },
    {
     "offsetHours": 4,
     "atUtc": "2026-12-10T03:00:00.000Z",
     "changePct": 1832.26
    },
    {
     "offsetHours": 5,
     "atUtc": "2026-12-10T04:00:00.000Z",
     "changePct": 2269.72
    },
    {
     "offsetHours": 6,
     "atUtc": "2026-12-10T05:00:00.000Z",
     "changePct": 1911.29
    },
    {
     "offsetHours": 7,
     "atUtc": "2026-12-10T06:00:00.000Z",
     "changePct": 1741.2
    },
    {
     "offsetHours": 8,
     "atUtc": "2026-12-10T07:00:00.000Z",
     "changePct": 1384.58
    }
   ]
  },
  "... 32 more, each with its real path"
 ],
 "history8": null,
 "wakeCurve8": [
  {
   "thresholdPct": -10,
   "wakes": 25,
   "n": 33,
   "sharePct": 75.8
  },
  {
   "thresholdPct": -30,
   "wakes": 19,
   "n": 33,
   "sharePct": 57.6
  },
  {
   "thresholdPct": -54,
   "wakes": 2,
   "n": 33,
   "sharePct": 6.1
  },
  "... whole percent -1 to -95"
 ],
 "suggestedThreshold": {
  "thresholdPct": -54,
  "refused": false,
  "floored": false,
  "capped": false,
  "wakes": 2,
  "n": 33,
  "sharePct": 6.1,
  "reason": "The shallowest whole-percent line that would have woken you on at most 1 of every 10 of these 33 sleeps. On the sleeps that happened it wakes 2 of 33. It is a description of this coin's own history, not a prediction for tonight."
 },
 "genericAlert": {
  "thresholdPct": -10,
  "wakes": 25,
  "n": 33,
  "sharePct": 75.8
 },
 "replays": {
  "typical": {
   "rule": "The sleep whose dip is closest to the median dip (latest one on a tie).",
   "startUtc": "2026-12-11T02:00:00.000Z",
   "endUtc": "2026-12-11T10:00:00.000Z",
   "dipPct": -37.8,
   "peakPct": 8.28,
   "endPct": -24.49,
   "candles": 8,
   "expectedCandles": 8,
   "deeperThan": 16,
   "n": 33,
   "path": [
    {
     "offsetHours": 0,
     "atUtc": "2026-12-11T02:00:00.000Z",
     "changePct": 0
    },
    {
     "offsetHours": 1,
     "atUtc": "2026-12-11T03:00:00.000Z",
     "changePct": -32.3
    },
    {
     "offsetHours": 2,
     "atUtc": "2026-12-11T04:00:00.000Z",
     "changePct": -34.47
    },
    {
     "offsetHours": 3,
     "atUtc": "2026-12-11T05:00:00.000Z",
     "changePct": -37.8
    },
    {
     "offsetHours": 4,
     "atUtc": "2026-12-11T06:00:00.000Z",
     "changePct": -28.77
    },
    {
     "offsetHours": 5,
     "atUtc": "2026-12-11T07:00:00.000Z",
     "changePct": -14
    },
    {
     "offsetHours": 6,
     "atUtc": "2026-12-11T08:00:00.000Z",
     "changePct": 8.28
    },
    {
     "offsetHours": 7,
     "atUtc": "2026-12-11T09:00:00.000Z",
     "changePct": -34.08
    },
    {
     "offsetHours": 8,
     "atUtc": "2026-12-11T10:00:00.000Z",
     "changePct": -24.49
    }
   ],
   "genericAlert": {
    "thresholdPct": -10,
    "episodes": 2,
    "firstOffsetHours": 1,
    "firstAtUtc": "2026-12-11T03:00:00.000Z",
    "endedBelow": true
   },
   "calibratedAlert": {
    "thresholdPct": -54,
    "episodes": 0,
    "firstOffsetHours": null,
    "firstAtUtc": null,
    "endedBelow": false
   }
  },
  "worst": "(same shape)",
  "latest": "(same shape)",
  "note": "Real hourly closes from the candles already fetched. The staircase is the data; nothing is smoothed or interpolated."
 },
 "control": {
  "symbol": "SOL",
  "quoteSymbol": "USDC",
  "pool": "HTvjzsfX3yU6BUodCjZ5vZkUrAxMDTrBs3CJaq43ashR",
  "fetchedAtUtc": "2026-12-11T14:53:53.228Z",
  "dataThroughUtc": "2026-12-11T15:00:00.000Z",
  "n": 162,
  "dipMedianPct": -1.62,
  "dipWorstPct": -13.77,
  "genericAlert": {
   "thresholdPct": -10,
   "wakes": 7,
   "n": 162,
   "sharePct": 4.3
  },
  "stripDipPct": [
   -7.86,
   -12.75,
   -12.08,
   -12.58,
   "..."
  ],
  "note": "The same 8-hour arithmetic on SOL/USDC, so the scale on screen means something."
 },
 "verdictHash": {
  "sha256": "e4ce58f392fa55c31832e268310022ce0088801da64f2e25443f71ccd0f8ee3e",
  "input": "overnight-verdict-v1|A5uLjxNRJEJeR7gUGYGJJePXkFC6Wijq7neJnh3s5AaL|ctAdHpqLb6XFdKMjhKHRnv28uP6pe3f66ABUDv7CKhG|2026-12-11T14:00:00.000Z|n8=33..."
 },
 "method": {
  "path": "Hourly closes (15-minute closes for the 1-hour horizon) — the price you would ha...",
  "windows": "...",
  "limits": [
   "... 5 printed limits"
  ],
  "endpoints": [
   "GET /onchain/networks/solana/tokens/{mint}/pools",
   "GET /onchain/networks/solana/pools/{pool}/ohlcv/hour?aggregate=1&limit=336",
   "GET /onchain/networks/solana/pools/{pool}/ohlcv/minute?aggregate=15&limit=672",
   "GET /onchain/pools/megafilter (live examples only)",
   "GET /onchain/networks/solana/pools/{pool} (night guard price)"
  ]
 },
 "cost": {
  "upstreamCalls": 4,
  "endpoints": [
   "/onchain/networks/solana/tokens/{mint}/pools",
   "/onchain/networks/solana/pools/{pool}/ohlcv/hour",
   "/onchain/networks/solana/pools/{pool}/ohlcv/minute",
   "/onchain/networks/solana/pools/{pool}/ohlcv/hour"
  ],
  "note": "3 calls for a cold mint (pools + hourly + 15-minute), plus 1 when the cached SOL control is also cold. A cache hit costs 0."
 },
 "attribution": "Data by CoinGecko. Sleep distributions, thresholds and replays are Overnight's own arithmetic over CoinGecko candles, not a CoinGecko field.",
 "cache": {
  "hit": false,
  "ageSeconds": 0,
  "ttlSeconds": 600
 }
}
```

## GET /api/examples

Tonight's live examples, **found by rule every 15 minutes, never pinned** — a
pinned memecoin is a corpse by judging day. The rule is printed in the
response (megafilter band 24–168 h old, ≥$100k volume, ≥$20k reported reserve,
then ≥400 unique traders, repetition <15, showable name, ≥10 complete sleeps,
one per symbol — two mints shared the ticker TWO the night this was written).
Each example carries mint, symbol, quote, traders, n, median/worst dip,
generic-alert wakes and `stripDipPct` for the mini strip, so the home screen
is one call and tapping an example is one `/api/check`. `control` rides along.
Cold ~4 s, 5–6 upstream calls, shared by every phone for 15 minutes. Fewer
than 3 examples is possible on a strange day; `examples: []` must render as an
honest empty state, not a spinner.

```json
{
 "service": "overnight",
 "fetchedAtUtc": "2026-12-11T14:54:24.710Z",
 "rule": "Found live, never pinned: Solana pools 24-168 hours old, at least $100k 24 h volume and $20k reported reserve (CoinGecko megafilter, 2 pages), then at least 400 unique traders, trader repetition under 15 so machine pools do not contaminate the volatility, a showable name, and at least 10 complete 8-hour sleeps. Most unique traders first.",
 "poolsSeen": 40,
 "credibleCandidates": 6,
 "examples": [
  {
   "mint": "9djms1XRzFfGYBbZAnBKHtFHemJtmat9DDq2N4rZpump",
   "symbol": "UEI",
   "name": "Universal Epic Income",
   "quoteSymbol": "SOL",
   "dexName": "PumpSwap",
   "pool": "ChnkwCm9vQZwNJgaYV4eQM95rn3PFFEa26CCHq8i9o2T",
   "uniqueTraders24h": 9901,
   "volume24hUsd": 424342.00755258,
   "change24hPct": 6.63,
   "createdAtUtc": "2026-12-08T21:52:19Z",
   "n": 59,
   "dipMedianPct": -18.14,
   "dipWorstPct": -83.7,
   "genericAlert": {
    "thresholdPct": -10,
    "wakes": 44,
    "n": 59,
    "sharePct": 74.6
   },
   "stripDipPct": [
    119.27,
    421.09,
    -25.2,
    -13.18,
    -18.14,
    "..."
   ],
   "confidence": {
    "level": "limited",
    "label": "59 overlapping sleeps. Real, but a short history."
   },
   "dataThroughUtc": "2026-12-11T15:00:00.000Z"
  },
  "... 2 more"
 ],
 "control": {
  "symbol": "SOL",
  "quoteSymbol": "USDC",
  "pool": "HTvjzsfX3yU6BUodCjZ5vZkUrAxMDTrBs3CJaq43ashR",
  "fetchedAtUtc": "2026-12-11T14:54:25.288Z",
  "dataThroughUtc": "2026-12-11T15:00:00.000Z",
  "n": 162,
  "dipMedianPct": -1.62,
  "dipWorstPct": -13.77,
  "genericAlert": {
   "thresholdPct": -10,
   "wakes": 7,
   "n": 162,
   "sharePct": 4.3
  },
  "stripDipPct": [
   "..."
  ],
  "note": "The same 8-hour arithmetic on SOL/USDC, so the scale on screen means something."
 },
 "cost": {
  "upstreamCalls": 6,
  "endpoints": [
   "/onchain/pools/megafilter",
   "/onchain/pools/megafilter",
   "/onchain/networks/solana/pools/{pool}/ohlcv/hour",
   "/onchain/networks/solana/pools/{pool}/ohlcv/hour",
   "/onchain/networks/solana/pools/{pool}/ohlcv/hour",
   "/onchain/networks/solana/pools/{pool}/ohlcv/hour"
  ]
 },
 "attribution": "Data by CoinGecko. Sleep distributions, thresholds and replays are Overnight's own arithmetic over CoinGecko candles, not a CoinGecko field.",
 "cache": {
  "hit": false,
  "ageSeconds": 0,
  "ttlSeconds": 900
 }
}
```

## GET /api/price?pool=<base58>  ·  ?pools=<a,b,…> (max 5)

The night guard's one cheap question: current USD price of the **exact pool
the verdict measured**, 60-second cache, 1 upstream call cold (~0.5 s
measured). `baseMint` comes back so the phone can prove it is still watching
the same coin before it wakes anyone; if it ever disagrees with the pact, do
not notify — log it. Also `change1hPct`, `change24hPct`, reported reserve,
volume, traders, `fetchedAtUtc`. The guard compares `priceUsd` against the
snapshot taken when it was armed; the threshold and the wake sentence were
already decided by `/api/check`, so this route does no statistics at all.
WorkManager periodic work is ≥15 minutes and subject to Doze — the app prints
"last checked HH:MM", never promises real time.

## GET /api/health

`ok`, `hasApiKey`, `mode`, package, `assetlinksConfigured`, routes, the full
`rules` object the mathematics runs on, cache TTLs. No upstream call. Use it
for CI smoke and the method screen's constants if wanted.

## Identity (wallet approval screen)

- `GET /` — identity page: name, icon, what the app is, no-funds statement.
- `GET /favicon.ico`, `/icon-512.png`, `/apple-touch-icon.png` — the icon the
  wallet shows. The app's `DappIdentity` icon path is `favicon.ico`, relative
  to this domain, so pointing the identity here is the whole fix.
- `GET /.well-known/assetlinks.json` — Digital Asset Links for
  `com.testarossa.overnight`. **Honest state:** CI debug signing is born per
  runner, so no fingerprint is baked in and this returns `[]` until the final
  APK exists. Then, one line: set env `OVERNIGHT_ANDROID_CERT_SHA256` to the
  output of `apksigner verify --print-certs overnight-release.apk | grep -i
  SHA-256` (colons optional, comma-separated for several) and redeploy — no
  code change, and `/api/health` flips `assetlinksConfigured` to true. Until
  then wallets may show "verification failed" and let the user decide, exactly
  as the official Fake Wallet did in our CI gate; we do not claim otherwise.
- `GET /privacy.html` — no accounts, no analytics; the pact and log never
  leave the phone.

## Errors

| HTTP | Code | When | App behaviour |
|---|---|---|---|
| 400 | `INVALID_MINT` / `INVALID_POOL` | Not base58-32-bytes (tickers included) | Inline sentence, keep the text for fixing |
| 404 | `NO_POOL` | Mint has no tracked Solana pool | Designed empty state + live examples |
| 404 | `QUOTE_ONLY` | Mint only appears as other pairs' quote | Say exactly that; it is a real finding |
| 404 | `NO_CANDLES` | Pool exists, no hourly candles yet | "Too new to have a sleep history" |
| 404 | `UNKNOWN_ROUTE` | Anything else | A bug in the app; log it |
| 429 | `RATE_LIMITED` | CoinGecko said 429. **Hard stop, passed through as-is, never retried in a loop** | Stored verdict + its age, "try again in a minute" |
| 429 | `CLIENT_RATE_LIMITED` | This client: 60 tokens/min bucket (check/examples cost 2, price 1) | Same as above |
| 502 | `UPSTREAM` | CoinGecko error other than 429/404 | Stored verdict + age, retry button |
| 503 | `NO_API_KEY` | Server misconfigured | Honest "backend not configured"; never a fake demo |

There is no demo mode and no fixture fallback in production code. If the data
is not live, the app shows its own stored verdict with the date on it.

## Costs and ceilings, stated plainly

- Cold check 3 calls (+1 control), examples 5–6 per 15 min shared, guard 1
  per check per pool. A judge exploring hard for ten minutes costs tens of
  calls, not thousands.
- Caches are **in-memory per serverless instance**. On Vercel a cold instance
  starts empty, so the first phone after a quiet spell pays the cold time and
  the calls again. Correctness never depends on the cache; only cost does.
- Pool coverage is the first page of `tokens/{mint}/pools` (≤20 pools),
  printed in every verdict. For a mint in hundreds of pools the main pool by
  traders has so far always been on that page (SOL included, checked
  2026-12-11), but the coverage line stays because "so far" is not "always".
- Rate limiting is per instance too. It stops accidents and loops, not a
  determined abuser; the narrow routes are the real protection.
