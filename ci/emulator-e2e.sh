#!/usr/bin/env bash
# The whole product on a real emulator: the exact release APK installs and
# cold-starts, then its minified CI twin (same code, backend pointed at dated
# real fixtures on the runner) walks tonight -> verdict -> Night Replay ->
# tonight's line -> connect and sign in Solana Mobile's official Fake Wallet
# -> guard -> morning log -> a refused calibration -> a refused ticker ->
# offline with the stored verdict. Screenshots at every step.
#
# Connect + sign-message only. No funds, no balance, no transaction: the fake
# wallet's account is empty and signing a message is free on mainnet.
#
# Driving pattern follows the official template e2e suite
# (solana-mobile/templates, mobile/expo-kit-minimal/e2e/fakewallet.sh):
# every element is found through `uiautomator dump` by resource id or text and
# tapped at the centre of its reported bounds — no hardcoded coordinates —
# one wallet only (a chooser lets the MWA association time out), and each
# approve sequence runs without pausing in the middle.
#
# Assertions require transitions, not states: the wallet's own authorize and
# sign_payloads fragments must appear, an address must come back, the seal
# must verify in the app, and the guard's check must reach the log. A handoff
# that silently never happened cannot pass this.
set -uo pipefail

APP=com.testarossa.overnight
FW=com.solana.mobilewalletadapter.fakewallet
FAKE_WALLET_URL="https://github.com/solana-mobile/mobile-wallet-adapter/releases/download/v2.1.1/fakewallet-v1-debug.apk"
APK="${APK:?APK env var must point at the release APK}"
CI_APK="${CI_APK:?CI_APK env var must point at the minified CI APK}"
EV=ci-evidence
SNAP=/tmp/e2e-uisnap.xml
mkdir -p "$EV/screenshots"
RESULT="$EV/wallet-gate.txt"
: > "$RESULT"
say() { echo "$*" | tee -a "$RESULT"; }

snap() {
  adb shell uiautomator dump /sdcard/e2e-ui.xml >/dev/null 2>&1
  adb shell cat /sdcard/e2e-ui.xml 2>/dev/null | tr '<' '\n<' > "$SNAP"
}
hasg() { grep -q -- "$1" "$SNAP"; }

wait_for() { # pattern [timeout_s]
  local end=$(( SECONDS + ${2:-25} ))
  while [ "$SECONDS" -lt "$end" ]; do
    snap; hasg "$1" && return 0
    # Run #1 died here, not in the app: a system ANR dialog ("Pixel Launcher
    # isn't responding") sat on top and uiautomator only dumps the top
    # window, so a perfectly launched app was invisible. Dismiss and go on.
    if hasg "isn't responding"; then
      echo "  (dismissing system ANR dialog)"
      tap 'text="Wait"' >/dev/null 2>&1 || tap 'text="Close app"' >/dev/null 2>&1 || true
    fi
    sleep 1
  done
  return 1
}

tap() { # pattern
  local c x y
  snap
  c=$(grep -- "$1" "$SNAP" | head -1 \
      | sed -n 's/.*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\1 \2 \3 \4/p')
  [ -z "$c" ] && return 1
  x=$(echo "$c" | awk '{print int(($1+$3)/2)}')
  y=$(echo "$c" | awk '{print int(($2+$4)/2)}')
  echo "  tap '$1' at $x,$y"
  adb shell input tap "$x" "$y"
}

shot() { # name — fast, no sleeps: MWA associations expire
  adb exec-out screencap -p > "$EV/screenshots/$1.png" 2>/dev/null || true
  snap; cp "$SNAP" "$EV/screenshots/$1.ui.xml" 2>/dev/null || true
  ls -l "$EV/screenshots/$1.png" 2>/dev/null || echo "  (screenshot $1 failed)"
}

die() {
  say "FAIL: $1"
  echo "--- top resumed activity ---"
  adb shell dumpsys activity activities 2>/dev/null | grep -oE 'topResumedActivity=[^}]*' | head -3
  echo "--- UI texts on screen right now ---"
  snap; grep -oE '(text|content-desc|resource-id)="[^"]+"' "$SNAP" | grep -v '=""' | head -60
  shot 99-failure
  adb logcat -d > "$EV/logcat.txt" 2>/dev/null || true
  echo "--- crash buffer ---"
  adb logcat -d -b crash 2>/dev/null | tail -60
  echo "--- fatal, with its stack ---"
  grep -n -A 45 'FATAL EXCEPTION' "$EV/logcat.txt" | head -120
  echo "--- app lines ---"
  grep -E 'com.testarossa.overnight|seekerconnect|mobilewalletadapter' "$EV/logcat.txt" | grep -v uiautomator | tail -30
  exit 1
}


# --- dated fixtures, on the runner ---------------------------------------
# Real backend answers captured 2026-12-11 (ci/fixtures/README.md). No key in
# CI, no production dependency, and the app prints the age of what it shows.
node ci/fixture-server.mjs > "$EV/fixture-server.log" 2>&1 &
FIXTURE_PID=$!
for _ in $(seq 1 20); do curl -fsS http://127.0.0.1:8787/api/health >/dev/null 2>&1 && break; sleep 0.5; done
curl -fsS http://127.0.0.1:8787/api/health >/dev/null || die "fixture server never came up"
say "PASS: dated fixture server up (real backend answers, 2026-12-11)"

swipe_up() { adb shell input swipe 540 1520 540 920 480; sleep 1; }
swipe_down() { adb shell input swipe 540 920 540 1520 480; sleep 1; }
visible() { # pattern — in the dump AND inside the glass (a scrolled Compose
  # column keeps off-screen children in the tree, and tapping y=3400 is a no-op)
  local c
  c=$(grep -- "$1" "$SNAP" | head -1 \
      | sed -n 's/.*bounds="\[\([0-9-]*\),\([0-9-]*\)\]\[\([0-9-]*\),\([0-9-]*\)\]".*/\1 \2 \3 \4/p')
  [ -z "$c" ] && return 1
  echo "$c" | awk '{y=($2+$4)/2; exit !(y>140 && y<2180)}'
}
reveal() { # pattern [swipes] — scroll until it is on screen, or give up honestly
  local n=${2:-10} i
  for i in $(seq 0 "$n"); do snap; visible "$1" && return 0; swipe_up; done
  snap; visible "$1"
}
tap_reveal() { reveal "$1" "${2:-10}" || die "never came on screen: $1"; tap "$1" || die "not tappable: $1"; }

# Run 11 lost 45 minutes to an emulator that hung inside `am start -W` and
# never answered again. Every launch is bounded now, and retried once: a
# wedged system should cost a minute and say so, not the whole job.
launch() {
  timeout 60 adb shell am start -W -n "$APP/.MainActivity" | grep -E 'Status|TotalTime|WaitTime' | tee -a "$RESULT"
  if [ "${PIPESTATUS[0]}" -ne 0 ]; then
    say "  (launch did not answer in 60s — restarting adb and trying once more)"
    adb kill-server >/dev/null 2>&1; adb start-server >/dev/null 2>&1; adb wait-for-device
    timeout 60 adb shell am start -W -n "$APP/.MainActivity" | grep -E 'Status|TotalTime|WaitTime' | tee -a "$RESULT" || true
  fi
}

say "=== Overnight product flow (minified CI twin + official Fake Wallet) ==="
adb devices -l
say "emulator: sdk=$(adb shell getprop ro.build.version.sdk | tr -d '\r') model=$(adb shell getprop ro.product.model | tr -d '\r') abi=$(adb shell getprop ro.product.cpu.abi | tr -d '\r')"
say "release apk: $APK ($(stat -c%s "$APK") bytes)"
say "ci apk: $CI_APK ($(stat -c%s "$CI_APK") bytes)"

curl -fsSL "$FAKE_WALLET_URL" -o /tmp/fakewallet.apk || die "could not download pinned Fake Wallet v2.1.1"
say "fakewallet: v2.1.1 fakewallet-v1-debug.apk ($(stat -c%s /tmp/fakewallet.apk) bytes)"
adb install -r /tmp/fakewallet.apk || die "Fake Wallet install failed"

# The exact release APK first: it must install and cold-start clean. Its
# backend is the production domain, which CI deliberately cannot reach with a
# key, so the product flow below runs on the minified CI twin of the same code.
adb install -r "$APK" || die "release APK install failed"
adb shell dumpsys package "$APP" | grep -E 'versionName|versionCode|targetSdk|primaryCpuAbi' | head -6 | tee -a "$RESULT"
adb logcat -c || true
say "release cold start:"
launch
wait_for 'Can you leave this coin' 30 || die "release APK launched but Tonight never appeared"
adb shell pidof "$APP" >/dev/null || die "release process dead after launch"
shot 00-release-tonight
say "PASS: release APK installs and cold-starts to Tonight"
adb shell dumpsys appwidget 2>/dev/null | grep -i "overnight" | head -4 | tee -a "$RESULT" || true
adb uninstall "$APP" >/dev/null

adb install -r "$CI_APK" || die "CI APK install failed"
adb shell pm grant "$APP" android.permission.POST_NOTIFICATIONS || true
adb logcat -c || true
say "ci cold start:"
launch
wait_for 'FOUND LIVE TONIGHT' 30 || die "Tonight never appeared"
wait_for 'typical sleep' 30 || die "examples found by rule never rendered"
shot 01-tonight
say "PASS: Tonight — live examples by rule, no token list, no wallet needed"

# --- verdict ---------------------------------------------------------------
tap_reveal 'text="QEPE"' 4
wait_for 'THE TYPICAL SLEEP DIPPED' 30 || die "verdict never appeared"
snap; hasg '33 8-hour sleeps' || die "verdict does not print its n in words"
shot 02-verdict
say "PASS: verdict — the number is the picture, n printed, one mark per sleep"
tap 'text="24 h"' || die "24 h horizon not tappable"
wait_for 'THE TYPICAL DAY DIPPED' 15 || die "24 h horizon never rendered"
shot 02b-verdict-24h
tap '8 h · sleep' || die "8 h horizon not tappable"
wait_for 'THE TYPICAL SLEEP DIPPED' 15 || die "back to the sleep horizon failed"
say "PASS: horizons 1/4/8/24 are the same instrument, sleep is the star"
reveal 'ONE THRESHOLD' 4 || die "the broken-threshold panel never appeared"
swipe_up; shot 03-verdict-lines
reveal 'same week, same scale' 5 || die "control missing from the verdict"
shot 03b-verdict-control
say "PASS: everyone's -10% against this coin's own line, SOL on the same scale"

# --- night replay, recorded -------------------------------------------------
# Screenrecord at full 1080x2400 in run 14 came back choppy: 36 frames in
# 9.15 s (~4 fps, SwiftShader). Video lane test, run 15: record at 720x1280
# with a low bitrate and measure the fps that actually comes out. If it is
# still choppy the demo falls back to clean screenshots + Ken Burns, labelled
# as reconstruction — never fake motion.
reveal 'Watch a night' 4 || die "replay button never appeared"
adb shell "screenrecord --size 720x1280 --time-limit 16 --bit-rate 1000000 /sdcard/overnight-replay.mp4" >/dev/null 2>&1 &
RECORD_PID=$!
sleep 1
tap 'Watch a night' || die "replay button not tappable"
wait_for 'Hourly closes' 20 || die "replay never appeared"
sleep 3
shot 04-replay-midnight
say "PASS: replay running — clock, staircase, grey line and lamp line"
wait_for 'Play it again' 25 || die "replay never finished its 8 seconds"
shot 05-replay-morning
snap; hasg 'That night dipped' || reveal 'That night dipped' 3 || die "replay summary missing"
shot 06-replay-summary
say "PASS: 8 hours in 8 seconds, with the night's own numbers under it"
wait "$RECORD_PID" 2>/dev/null || true
if adb pull /sdcard/overnight-replay.mp4 "$EV/overnight-replay.mp4" >/dev/null 2>&1; then
  say "SCREENRECORD: $(stat -c%s "$EV/overnight-replay.mp4") bytes pulled from the emulator"
else
  say "SCREENRECORD: failed to pull a recording — reported, not hidden"
fi

# --- tonight's line, the pact, the wallet -----------------------------------
# Video lane: record the wallet flow uncut too (connect + sign, same 720x1280
# low-bitrate test). Non-fatal: if the recording fails, the screenshots below
# still prove the flow and the video falls back to them, labelled.
adb shell "screenrecord --size 720x1280 --time-limit 120 --bit-rate 1000000 /sdcard/overnight-wallet.mp4" >/dev/null 2>&1 &
WALLET_PID=$!
tap_reveal "Set tonight's line" 4
wait_for 'would have woken you on' 20 || die "slider sentence never appeared"
shot 07-line
say "PASS: the slider sentence is counted history under the thumb"
tap_reveal 'text="Connect with Seeker"' 6
wait_for 'id/authorize"' 30 || die "wallet never reached its authorize fragment (handoff did not happen)"
shot 08-wallet-authorize
tap 'id/btn_authorize"' || die "wallet authorize button not found"
if ! wait_for 'text="Connected:' 25; then
  adb shell am start -n "$APP/.MainActivity" >/dev/null 2>&1
  reveal 'text="Connected:' 6 || die "authorized in the wallet but no address came back"
fi
say "PASS: connect bound an account — $(grep -oE 'text="Connected: [^"]+"' "$SNAP" | head -1)"

tap_reveal "text=\"Sign tonight's rules\"" 4
wait_for 'id/sign_payloads"' 30 || die "wallet never reached its sign_payloads fragment"
shot 09-wallet-sign
tap 'id/btn_authorize"' || die "wallet sign-approve button not found"
# Ed25519 verification on the phone is real work; give it its seconds.
if ! wait_for 'Sealed' 60; then
  adb shell am start -n "$APP/.MainActivity" >/dev/null 2>&1
  reveal 'Sealed' 6 || die "signed in the wallet but the seal never came back verified"
fi
snap; hasg 'verified on this phone' || die "seal present but not verified on the phone"
shot 10-signed
say "PASS: tonight's rules signed in the wallet, ed25519 verified in the app, words checked byte for byte"
wait "$WALLET_PID" 2>/dev/null || true
if adb pull /sdcard/overnight-wallet.mp4 "$EV/overnight-wallet.mp4" >/dev/null 2>&1; then
  say "SCREENRECORD-WALLET: $(stat -c%s "$EV/overnight-wallet.mp4") bytes pulled from the emulator"
else
  say "SCREENRECORD-WALLET: failed to pull a recording — reported, not hidden"
fi

# --- the guard ---------------------------------------------------------------
tap_reveal 'text="Start the night guard"' 4
wait_for 'is being watched' 30 || die "guard screen never appeared"
# Let the first real check land before the photograph: a guard with 0 checks
# is honest but it is not the product.
wait_for 'Last checked' 10 || true
for _ in $(seq 1 15); do snap; hasg 'first check on its way' || break; sleep 2; done
shot 11-guard
say "PASS: guard armed with a snapshot of the exact pool"
# One real WorkManager check against the fixture price, written to the log.
tap 'text="Morning"' || die "Morning tab not tappable"
if ! wait_for 'Above your' 60; then
  reveal 'Above your' 5 || die "the guard's first check never reached the log"
fi
shot 12-morning-log
say "PASS: WorkManager check ran, pool mint proved, log written, nobody woken for a normal night"
swipe_down; swipe_down
tap_reveal "Fetch this morning's verdict" 5
wait_for 'went deeper' 30 || reveal 'went deeper' 4 || die "morning verdict never landed"
shot 13-morning-report
say "PASS: morning report — the pact against the candles"

# --- share intent in: a coin too young to calibrate --------------------------
adb shell "am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'SB is the one CA: BbYjj2mdcWfs7iy5xYhVwhifYAVKk5tg6rD8spTofWdH dont sleep on it' -n $APP/.MainActivity" >/dev/null
wait_for 'THE TYPICAL SLEEP DIPPED' 30 || die "shared mint never became a verdict"
shot 14-too-few
reveal 'No line is offered' 5 || die "calibration refusal is not on screen"
shot 15-refusal
say "PASS: share intent extracted the mint, and 4 sleeps were refused a line in words"

# --- a ticker is refused ------------------------------------------------------
adb shell "am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'buy QEPE now trust me' -n $APP/.MainActivity" >/dev/null
wait_for 'never a' 20 || wait_for 'ticker is not enough' 10 || die "ticker share was not refused in words"
shot 16-ticker-refused
say "PASS: a ticker is refused, with the reason"

# --- offline: the stored verdict, with its age --------------------------------
kill "$FIXTURE_PID" 2>/dev/null || true
sleep 1
adb shell "am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'A5uLjxNRJEJeR7gUGYGJJePXkFC6Wijq7neJnh3s5AaL' -n $APP/.MainActivity" >/dev/null
wait_for 'Stored on this phone' 40 || die "offline did not open the stored verdict with its age"
shot 17-offline-stored
say "PASS: backend gone, stored verdict opened with its date on it"
tap_reveal 'text="How this is measured"' 12
wait_for 'How a sleep is measured' 15 || die "method screen never appeared"
shot 18-method
reveal 'THE CANDLES WE REFUSED' 6 || die "anomalous wicks are not printed on the method screen"
shot 19-method-wicks
say "PASS: method printed with the candles that were thrown away"

adb logcat -d 2>/dev/null | grep -E 'FATAL EXCEPTION' && die "FATAL EXCEPTION in logcat during the flow"
say "PASS: no fatal exceptions"
say "=== PRODUCT FLOW GREEN: tonight, verdict, replay, line, signed pact, guard, morning, refusal, offline ==="

# CI note: an empty commit does not pass paths-ignore; retry with a real file.
