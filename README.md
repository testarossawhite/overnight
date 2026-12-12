# Overnight

**Can this coin be left alone tonight?**

A generic "−10%" price alert would have woken you on **80.0% of 8-hour sleeps
in QEPE and 4.3% in SOL** (live CoinGecko data, 2026-12-11). One threshold for
every coin is broken. Overnight measures, from CoinGecko candles, what
actually happened to people who stopped watching a Solana coin for 1 / 4 / 8 /
24 hours — the typical dip, how often they woke up down 20%, how many dips
healed themselves before morning — and then guards the night on the phone,
waking you only when a move is abnormal *for that coin itself*. Before bed you
can sign tonight's rules with your wallet; no funds move, the signature only
seals your own decision.

> **Install the APK:** https://github.com/testarossawhite/overnight/releases/tag/v1.0-seeker — replace this placeholder with the
> GitHub Release URL of the final APK (the CI run on the final commit; see
> [Testing](#testing--ci) — the APK published by CI run #14 predates the
> production-backend config and must not be the submitted one).
>
> **Live backend (the demo's data):** https://overnight-cyan.vercel.app —
> `/api/health` returns `mode: "live"`. Try one verdict in a browser:
> `https://overnight-cyan.vercel.app/api/check?mint=A5uLjxNRJEJeR7gUGYGJJePXkFC6Wijq7neJnh3s5AaL`
> (QEPE).
>
> **Demo video (≤3 min):** https://youtu.be/QmNtI70Ty-k — placeholder until the video is
> uploaded; it shows the wallet flow on an emulator with the Fake Wallet.
>
> Built for the CoinGecko × Superteam Long Tail track **Seeker Mobile Apps**
> (deadline 16 Dec 2026 07:59 WITA, results 22 Dec 2026). One project, one
> track: Overnight is only this track. It is not financial advice, not a
> score, and not a forecast — every number is a description of a coin's own
> history, with its date and its n printed next to it.

## Screenshots

From CI run #14 on an Android 14 emulator, with dated real CoinGecko data
(11 Dec 2026). The full set of 22 screenshots from that run is published in
the repo's `ci-evidence` branch (`screenshots/`) after every CI run.

| The verdict | Night Replay | Your line | The signed guard |
|---|---|---|---|
| ![The verdict: QEPE, typical 8-hour sleep dipped −38%](docs/screenshots/judge-1-verdict.png) | ![Night Replay: a real QEPE night, 02:00–10:00 UTC](docs/screenshots/judge-2-night-replay.png) | ![The threshold slider: −54%, would have woken you on 2 of 33 sleeps](docs/screenshots/judge-3-tonights-line.png) | ![The night guard: QEPE watched, rules signed 11 Dec 17:24](docs/screenshots/judge-4-guard-signed.png) |

1. **The verdict** — QEPE: the typical 8-hour sleep dipped **−38%**
   (n=33, data through 11 Dec 15:00 UTC). One mark per sleep that happened;
   tap a mark to replay that exact night. The dashed grey line is everyone's
   −10%; the lamp line is this coin's own −54%.
2. **Night Replay** — 8 hours in 8 seconds. One real night (02:00–10:00 UTC,
   11 Dec 2026): the −10% alert lit the phone once; your −54% line stayed
   quiet. Hourly closes — the price you would have seen checking every hour.
3. **Your line** — drag the threshold; the sentence underneath is counted
   history, not a guess: "This would have woken you on 2 of the 33 sleeps
   QEPE has had." Below it, one rule in your own words for 3 a.m.
4. **The signed guard** — QEPE watched, wakes below −54%, last checked
   17:25, signed 11 Dec 17:24 by `8FYG…EgsP`, verified on the phone.
   Verdict sha256 printed. No funds moved.

## What it does

- **Tonight** — live examples found by rule every 15 minutes (never pinned:
  a pinned memecoin is a corpse by judging day), or paste a mint, or share
  one in from Telegram/X. A mint only, never a ticker — tickers are refused
  with a sentence, because a ticker is not an identity.
- **The verdict** — horizons 1 / 4 / 8 / 24 hours: typical dip, bad night,
  worst, recovery, the generic −10% wake rate next to the calibrated line,
  and the same arithmetic on SOL/USDC at the same scale, so the scale means
  something. Refusals are screens, not errors: under 10 sleeps, no pool, or
  quote-only all land gracefully.
- **Night Replay** — any real sleep, played 23:00→07:00 in about 8 seconds,
  with the generic line and your line drawn on it. Typical / worst / latest,
  or the exact night you tapped on the strip.
- **The line** — the whole wake curve, −1% to −95%: the suggested line is
  the shallowest whole percent that would have woken you on at most 1 of
  every 10 sleeps (floor −3%, ceiling −90%).
- **The Night Pact** — sign tonight's rules (coin, line, its historical wake
  rate, the verdict hash, one rule in your own words) with your wallet. The
  app verifies the ed25519 signature on the phone and seals it in the local
  log. Declining to sign never locks anything: the guard runs "unsigned".
- **The night guard** — WorkManager checks the exact pool about every
  15 minutes, prints "last checked HH:MM", notifies once per episode only
  when the price crosses your line, and stands down after 8 hours.
- **Morning** — the pact against the night that actually happened, and a
  "worse than N of M sleeps" for the fresh verdict.
- **Widget (4×2), share intent, offline verdicts with their age printed.**
  Dark only, on purpose: this is opened at 23:04 and at 03:12, beside a
  pillow.

## Setup

### The Android app

```sh
git clone https://github.com/testarossawhite/overnight
cd overnight
# Android Studio (Hedgehog or newer) — or ./gradlew assembleRelease
./gradlew assembleRelease
```

No key, no account, no secret anywhere in this flow. The release APK points
at the production backend in
[`app/src/main/java/com/testarossa/overnight/Config.kt`](app/src/main/java/com/testarossa/overnight/Config.kt)
(`PRODUCTION_BASE_URL = https://overnight-cyan.vercel.app`). JDK 21, Kotlin
2.4.10, AGP 9.3.2, Gradle 9.7.1, compile/target SDK 37, min SDK 26.

**Signing, plainly:** the hackathon release APK is signed with the standard
Android debug key, so public CI can build the exact installable APK from a
clean clone with no keystore secret anywhere in this repo. That means APKs
from different CI runs carry different signatures — install fresh; do not
promise an update over an older install. A production release would use a
private keystore held outside the repo.

### The backend (optional — the app already points at the live one)

```sh
cd server
cp .env.example .env        # then put the real key in .env — never commit it
node --test test.mjs         # 31 tests, no key, no network
node server.mjs              # http://localhost:3000
```

Node ≥ 20, zero npm dependencies. Deploy is one Vercel import with Root
Directory `server`; see [`server/README.md`](server/README.md). The
`.env.example` is at [`server/.env.example`](server/.env.example) and
contains no real value.

## How CoinGecko API is used

CoinGecko is the product's only data source, and it is reached **only**
through our own narrow backend — the key lives in server environment
variables and never appears in the repo, in CI, or in the APK. The app never
calls CoinGecko directly and never recomputes a statistic: every number a
screen shows comes from the backend, with its fetch time and its n.

- `GET /api/check?mint=` — the whole verdict in one response. The backend
  calls, cold: `GET /onchain/networks/solana/tokens/{mint}/pools` (main pool
  = the mint as base token, most unique traders in 24 h, volume as tiebreak;
  reserve never decides; the quote token is printed **as read, never
  assumed** — QEPE is quoted in WBTC, not SOL), then
  `GET /onchain/networks/solana/pools/{pool}/ohlcv/hour?aggregate=1&limit=336`
  and `.../ohlcv/minute?aggregate=15&limit=672`, plus one cached SOL/USDC
  control. 3–4 upstream calls cold, ~7 ms on a cache hit (10-minute cache);
  measured cold 1.6–4.4 s on 2026-12-11.
- `GET /api/examples` — tonight's examples, found live by rule every
  15 minutes via `GET /onchain/pools/megafilter` (pools 24–168 h old,
  ≥$100k 24 h volume, ≥$20k reported reserve, ≥400 unique traders,
  repetition <15, ≥10 complete sleeps, one per symbol). 5–6 upstream calls
  per 15 minutes, shared by every phone.
- `GET /api/price?pool=` — the night guard's one cheap question (1 call,
  60-second cache, ~0.5 s). It returns `baseMint` so the phone proves it is
  still watching the same coin before it wakes anyone.
- **Method, honestly:** hourly closes, never candle lows. Thin pools print
  anomalous wicks — a ~$3.34 tokenised stock printed a low of $0.00014858
  (11 of 336 candles); we count those wicks, print them, and never use them.
  A sleep is a complete 1/4/8/24-hour window starting every hour over the
  last 7 days or the coin's whole life; windows overlap and every number
  carries its n. Dips are path dips (the lowest hourly close along the way),
  recovery means back above −5% by morning. No 0–100 score, no probability,
  no forecast.
- **Limits of the data, printed in every verdict:** pool coverage is the
  first page of `tokens/{mint}/pools` (≤20 pools); caches are in-memory per
  serverless instance (a cold instance pays the cold cost again — correctness
  never depends on cache); a CoinGecko 429 is a hard stop, passed through
  as-is and never retried in a loop. The full contract, with a real truncated
  response, is [`server/API.md`](server/API.md).

**Data by CoinGecko.** Sleep distributions, thresholds and replays are
Overnight's own arithmetic over CoinGecko candles, not a CoinGecko field.
That attribution rides every API response and appears wherever data is shown.

### Numbers, dated (2026-12-11)

| | QEPE | SOL (control) |
|---|---|---|
| Typical 8-hour dip (median) | **−37.8%**, n=33 (fetched 14:53 UTC) | −1.62%, n=162 |
| Generic −10% alert would have woken you | 25 of 33 (75.8%) | 7 of 162 (4.3%) |
| Suggested line | **−54%** (2 of 33) | −5% |
| Of sleeps that dipped ≥20%, recovered by morning | 1 of 24 (4.2%) | — |

Live examples the same evening (14:54 UTC): UEI −18.14% (n=59), TWO −7.91%.
The spike that started it (11:56–11:58 UTC, 24 calls, no 429): the generic
−10% alert wakes 80.0% of QEPE sleeps vs 4.3% of SOL sleeps; TWO's ≥20%
dips recovered 42.9% of the time, QEPE's 4.3%, UEI's 0%.

Numbers move — that is the point. A production recheck on 2026-12-11 21:39
UTC (cache hit, 0 upstream calls) already showed QEPE at n=40, median
−27.5%, suggested −53% (4 of 40), and examples TWO / QLAUDIA / QEPE. The
app re-fetches; nothing in it is pinned to 11 December.

## How Solana Mobile is used

Started from the official Solana Mobile template **`kotlin-compose-minimal`**
(`solana-mobile/templates` commit
`44efac78c3391a896c84e4521917995bc7f057cf`, 2026-12-01 — the template
`npx solana-mobile@latest create --template kotlin-compose-minimal` serves;
the CLI hung fetching `templates.json` from our network, so the same official
template was taken from a clone of that repo at that commit). Kotlin +
Jetpack Compose, single module, **Seeker Connect 0.2.0** on top of Mobile
Wallet Adapter clientlib 2.1.1.

- **Connect + sign, the required flow, is the product's heart, not a
  settings button.** Before the guard is armed, the app builds tonight's
  rules in plain language and the user signs them with their wallet
  (`authorize` + `signMessages`). The message is human-readable, states "No
  funds move. This signature only seals my own decision.", and the app
  verifies the ed25519 signature **on the phone** before sealing it: Seeker
  Connect returns the original message plus the 64-byte signature appended,
  so verification strips the last 64 bytes as the signature and checks the
  rest byte-for-byte against the message sent. No transaction, no SOL, no
  faucet — signing a message is free and balance-less, on mainnet
  (`solana:mainnet`). Declining to sign runs the guard "unsigned"; the app
  is fully useful before any wallet connects.
- **The wallet is a pen, not the subject.** No swaps, no transfers, no
  holdings screen: a judge's empty wallet is not an empty product.
- **Identity:** `DappIdentity` points at the production domain
  (https://overnight-cyan.vercel.app) with the icon at `favicon.ico` — the
  same domain that serves the API, the identity page and
  `/.well-known/assetlinks.json` (see below).
- **On-device, phone-only loop:** WorkManager (~15-minute checks, Doze
  acknowledged), a 4×2 home-screen widget, share intents that catch a mint
  from Telegram/X, and a local log. None of this exists on a website; that
  is the track's lens, and the whole app is built for it.

## Testing & CI

Every push to `main` runs public GitHub Actions CI
([`.github/workflows/android-emulator.yml`](.github/workflows/android-emulator.yml)):
build the minified release APK (R8 on) from a clean clone, boot a
hardware-accelerated Android 14 emulator, install Solana Mobile's official
Fake Wallet (pinned, MWA v2.1.1) and the release APK, then drive the real
connect + sign-message flow through the wallet and back, asserting that an
address and a full-length signature return into the app
([`ci/emulator-e2e.sh`](ci/emulator-e2e.sh)). Screenshots, UI dumps, the gate
result and the APK itself are published to the `ci-evidence` branch after
every run; unit tests (5/5, including an ed25519 test vector) and
instrumented tests (5/5) run in the same workflow.

**Latest green run: #14** —
https://github.com/testarossawhite/overnight/actions/runs/48834307914
(sha `33a3baa`, 2026-12-12 ~01:25 WITA). APK release 1,436,886 bytes,
universal (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`), min 26 / target 37,
cold start 940–2,795 ms across runs. Backend tests: 31/31 green, no key, no
network (`cd server && node --test test.mjs`).

> ⚠️ Read this before taking the APK: run #14's APK predates commit
> `c332061` ("Config: point release at production backend"), which pointed
> the release build at https://overnight-cyan.vercel.app. **The submitted
> APK must come from the CI run on the final commit** (or later), and its
> fingerprint is the one that belongs in `assetlinks.json`. Do not submit
> the run #14 APK — it still points at the placeholder backend.

CI has no secret and does not depend on the production backend: a minified
twin of the release build points at dated, verbatim backend answers captured
from live CoinGecko data on 2026-12-11 ([`ci/fixtures/`](ci/fixtures/README.md)),
so CI screenshots show real numbers with their real date printed by the app
itself. The release APK has no fixture or demo path at all — it fetches
live, and if the backend does not answer it shows its own stored verdict
with the age on it.

## dApp Store readiness

Ready to submit, not submitted: app icon 512×512
([`server/public/icon-512.png`](server/public/icon-512.png) — a staircase
cutting a crescent moon, lamp dot at the low), banner 1200×600
([`banner-1200x600.png`](banner-1200x600.png) — the same icon plus one real
QEPE night, 02:00–10:00 UTC 11 Dec 2026), 4 screenshots above (9:16, from
the emulator), short description ≤50 characters: *"Can you leave this coin
alone tonight?"* (40), privacy page at
https://overnight-cyan.vercel.app/privacy.html (no accounts, no analytics;
the pact and log never leave the phone).

**Done 2026-12-12:** `/.well-known/assetlinks.json` serves the submitted
APK's fingerprint (`OVERNIGHT_ANDROID_CERT_SHA256` set from `apksigner
verify --print-certs` of the release APK, redeployed; `/api/health` reports
`assetlinksConfigured: true`). CI debug signing is born per runner, so a
fresh CI build would carry a different fingerprint — the submitted APK is
the one registered. Whether a real wallet shows the identity as verified
on a fresh install of the submitted APK has not yet been observed on a
screen (see Lane 1 note in STATUS.md); the Fake Wallet in our CI gate
showed "verification failed" before assetlinks was wired up. No SKR
or Genesis Token claim, no publisher KYC, no publish step — those need a
real Seeker and a publisher account, and are not claimed here.

## Honest limits

Read before you judge — we would rather say these plainly than have you
find them:

- **No real Seeker, no real wallet, no physical phone.** Built and tested
  on a hardware-accelerated Android 14 emulator in public CI, with Solana
  Mobile's official Fake Wallet, as the track explicitly allows. A real
  wallet's Seed Vault behaviour, and the "verification failed" identity
  warning above, are untested.
- **No real overnight.** Doze over a real night is untested; the guard is
  WorkManager at ~15-minute intervals, stretched by Doze, and prints "last
  checked HH:MM" instead of promising real time. The threshold-crossing
  notification was proven end-to-end in CI run #20 (2026-12-12, sha
  e2cde04): a −2% line on QEPE fired "QEPE is below your line" at −9.4%,
  seen in the notification shade, heads-up banner, Guard screen and
  morning log. This app is not a stop-loss and never claims
  to be one.
- **Widget registered, not photographed on a home screen.** It is registered
  with the system (verified via dumpsys + tests) and renders; we have no
  screenshot of it on a real launcher.
- **Haptics unproven.** The slider asks for a light haptic on crossing; it
  has never been felt on hardware.
- **API 35/36 untested.** CI runs API 34; min SDK is 26, so it installs on
  older phones, but notification/WorkManager behaviour on newer APIs is
  unverified.
- **Descriptive, not predictive.** Sleeps overlap, so n=33 is not 33
  separate nights; a coin's trend is inside its dips; a young coin's regime
  can change overnight. The suggested line describes history; tonight can
  break it.
- **Examples rot in hours.** Every live example is found by rule and
  re-fetched; the QEPE/TWO/UEI numbers above are dated 2026-12-11 and will
  have moved.
- **Coverage:** first page of CoinGecko pools (≤20). For a mint in hundreds
  of pools the main pool by traders has so far always been on that page
  (SOL included, checked 2026-12-11) — "so far" is not "always", and the
  coverage line is printed in every verdict.
- **Screen recording is fragile:** the emulator's `screenrecord` at full
  resolution produced only ~4 fps under SwiftShader; screenshots are clean
  1080×2400. The demo video uses the best honest capture available, not a
  mockup.
- **Debug-key signing** (see Setup): install fresh, do not expect updates.
- **No 24/7 claim.** The guard runs on the phone while it is armed; the
  backend is free-tier serverless with in-memory caches. If the backend is
  down, the app shows its stored verdict with its age — never a fake fresh
  number.

## Provenance

Template holes closed on day one: the manifest had no `INTERNET`
permission; release had no signing config (an unsigned APK nobody can
install) with minify on; the wallet identity was a placeholder domain; the
chain default was devnet. One real R8 catch on the way (run 8): the app died
before its first frame — `NoSuchMethodException: WorkDatabase_Impl.<init>` —
fixed with keep rules in `app/proguard-rules.pro`, minify staying on. CI
flakiness is real (1 of the first 3 runs died transiently; one emulator hung
45 minutes in `am start` before launch was bounded and retried), so submit
timing never depends on a single run.

Data by [CoinGecko](https://www.coingecko.com). Not financial advice.
