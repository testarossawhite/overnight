# Overnight

**Can this coin be left alone overnight?**

A generic "−10%" price alert would have woken you on most 8-hour sleeps in
some long-tail coins and almost none in SOL. Overnight measures, from
CoinGecko candles, what actually happened to people who stopped watching a
coin for 1 / 4 / 8 / 24 hours — the typical dip, how often they woke up down
20%, how many dips healed themselves before morning — and then guards the
night on-device, waking you only when a move is abnormal *for that coin
itself*. Before bed you can sign tonight's rules with your wallet; no funds
move, the signature only seals your own decision.

> Status: the app is complete and green in public CI for the CoinGecko ×
> Superteam Long Tail track (Seeker Mobile Apps), December 2026 — tonight's
> live examples, the verdict, Night Replay, a line calibrated to the coin,
> tonight's rules signed in the wallet and verified on the phone, the night
> guard, the morning log, widget, share intents, offline verdicts with their
> age. This README will be completed with setup, screenshots, the installable
> APK and the CoinGecko / Solana Mobile sections before submission. Nothing
> here is financial advice, a score, or a forecast.

## Provenance and stack

Started from the official Solana Mobile template **`kotlin-compose-minimal`**
(`solana-mobile/templates` commit `44efac7`, the template
`npx solana-mobile@latest create --template kotlin-compose-minimal` serves;
the CLI itself hung fetching `templates.json` from our network, so the same
official template was taken from a clone of that repo at that commit).
Kotlin + Jetpack Compose, single module, **Seeker Connect 0.2.0** on top of
Mobile Wallet Adapter clientlib 2.1.1.

Template holes closed on day one: the manifest had no `INTERNET` permission;
release had no signing config (an unsigned APK nobody can install) with
minify on; the wallet identity was a placeholder domain; the chain default
was devnet, while signing a message is free and balance-less on mainnet,
where a real Seeker wallet lives.

**Signing, plainly:** the hackathon release APK is signed with the standard
Android debug key, so public CI can build the exact installable APK from a
clean clone with no keystore secret anywhere in this repo. A production
release would use a private keystore held outside the repo.

## Proof, not claims

Every push runs public GitHub Actions CI
([`.github/workflows/android-emulator.yml`](.github/workflows/android-emulator.yml)):
build the minified release APK from a clean clone, boot a
hardware-accelerated Android emulator, install Solana Mobile's official Fake
Wallet (pinned `fakewallet-v1-debug.apk`, MWA v2.1.1) and the release APK,
then drive the real connect + sign-message flow through the wallet and back,
asserting that an address and a full-length signature return into the app
([`ci/emulator-e2e.sh`](ci/emulator-e2e.sh), following the official template
e2e pattern). Screenshots, UI dumps, the gate result and the APK itself are
published to the `ci-evidence` branch of this repo after every run.

Built and tested without a physical Seeker, as the track explicitly allows
("any Android device or emulator with the Fake Wallet works"). What an
emulator cannot prove — real Seed Vault behaviour, haptics, Doze over a real
night, launcher widgets on real hardware — we do not claim.

CI has no secret and does not depend on the production backend: a minified
twin of the release build points at dated, verbatim backend answers captured
from live CoinGecko data on 2026-12-11 ([`ci/fixtures/`](ci/fixtures/README.md)),
so CI screenshots show real numbers with their real date printed by the app
itself. The release APK has no fixture or demo path at all — it fetches live,
and if the backend does not answer it shows its own stored verdict with the
age on it.

Dark only, on purpose: this is opened at 23:04 and at 03:12, beside a pillow.

No CoinGecko key is in this repo, in CI, or in the APK; the app talks to our
own narrow backend ([`server/API.md`](server/API.md)), and no statistic is
recomputed on the phone. Data by [CoinGecko](https://www.coingecko.com).
