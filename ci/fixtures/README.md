# Dated real fixtures (CI only)

Verbatim responses of `server/` captured locally **2026-12-11 14:57–14:58 UTC**
from live CoinGecko data. Data by CoinGecko; sleep distributions, thresholds
and replays are Overnight's own arithmetic over CoinGecko candles.

- `examples.json` — that night's examples, found by rule (UEI, TWO, QEPE) + SOL control
- `check-<mint>.json` — UEI (59 sleeps), TWO (31), QEPE (33, typical −37.8%, quoted in WBTC),
  SOL (162, typical −1.6%), SB (4 sleeps — calibration refused), Capsule (0 complete sleeps)
- `price-<pool>.json` — the guard's price answer for each measured pool
- `error-invalid-mint.json`, `error-no-pool.json`, `health.json` — real answers, unedited

CI serves these on the runner (`ci/fixture-server.mjs`) and the `ci` build type
points at `10.0.2.2`. The release APK has no fixture or demo path: it fetches
live from the production backend, and if that fails it shows its own stored
verdict with the date on it. CI screenshots therefore show real numbers from
2026-12-11, with their age printed by the app itself.

No API key is in any of these files. The key lived in the local server's
environment during capture.
