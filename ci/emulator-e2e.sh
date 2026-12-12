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

# --- notification-proof helpers (Lane 2, 2026-12-12) -------------------------
# The Pact slider is a Compose Slider, exposed to uiautomator as a SeekBar.
# Its big number sits at y 706..916 (run 17 dump); read the digits only, so
# the U+2212 minus in the text never matters to the comparison.
slider_value() { # prints the slider's whole-percent depth as digits, e.g. 54
  snap
  grep 'bounds="\[53,706\]' "$SNAP" | head -1 \
    | sed -n 's/.*text="\([^"]*\)".*/\1/p' | tr -cd '0-9'
}

set_shallow_line() { # drag/tap the Pact slider to its shallow end (<= 5%)
  local i v b x1 y1 x2 y2 y tx
  for i in 1 2 3; do
    snap
    b=$(grep 'class="android.widget.SeekBar"' "$SNAP" | head -1 \
        | sed -n 's/.*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\1 \2 \3 \4/p')
    [ -z "$b" ] && return 1
    read -r x1 y1 x2 y2 <<< "$b"
    y=$(( (y1 + y2) / 2 )); tx=$(( x1 + (x2 - x1) / 50 ))
    # A tap on the track moves the thumb there (M3 Slider press-to-set).
    adb shell input tap "$tx" "$y"
    sleep 2
    v=$(slider_value)
    echo "  slider now: -${v:-?}% (attempt $i)"
    [ -n "$v" ] && [ "$v" -le 5 ] && return 0
    # The tap did not move it: drag from the thumb to the left end instead.
    snap
    b=$(grep -A1 'class="android.widget.SeekBar"' "$SNAP" | grep 'class="android.view.View"' \
        | head -1 | sed -n 's/.*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\1 \2 \3 \4/p')
    [ -n "$b" ] && {
      read -r x1 y1 x2 y2 <<< "$b"
      adb shell input swipe $(( (x1 + x2) / 2 )) $(( (y1 + y2) / 2 )) "$tx" "$y" 400
      sleep 2
      v=$(slider_value)
      echo "  slider now: -${v:-?}% (drag attempt $i)"
      [ -n "$v" ] && [ "$v" -le 5 ] && return 0
    }
  done
  return 1
}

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
# Lane 2 (notification proof): the line for tonight is the shallowest one,
# not the coin's own -54%. The fixture price holds its recorded value for
# 150 s after the guard's first price call, then serves a second real
# observation 9.43% lower — so a shallow line is calm on the first check and
# crossed on the next one. The slider is a lookup: -1%..-5% all read
# "29 of the 33 sleeps" for QEPE.
set_shallow_line || die "could not drag the slider to a shallow line"
wait_for 'woken you on 29 of the 33 sleeps' 15 || die "shallow line sentence never appeared"
shot 07-line
say "PASS: the slider sentence is counted history under the thumb (shallow line: -$(slider_value)%)"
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
# The line is shallow (-1%..-5%, set on the Pact screen). The fixture price
# holds the recorded 2026-12-11 value for 150 s after the guard's first price
# call, then serves a second real observation of the same pool, 9.43% lower
# (ci/fixtures/README.md). So the first check is calm and the next one, after
# the window, wakes. ARM_AT is taken after the arm tap: the snapshot price is
# fetched by armGuard() the moment the tap lands.
tap_reveal 'text="Start the night guard"' 4
ARM_AT=$SECONDS
wait_for 'is being watched' 30 || die "guard screen never appeared"
# Let the first real check land before the photograph: a guard with 0 checks
# is honest but it is not the product.
wait_for 'Last checked' 10 || true
for _ in $(seq 1 15); do snap; hasg 'first check on its way' || break; sleep 2; done
shot 11-guard
say "PASS: guard armed with a snapshot of the exact pool"
# One real WorkManager check against the fixture price, written to the log.
tap 'text="Morning"' || die "Morning tab not tappable"
CALM=0
if wait_for 'Above your' 60; then
  shot 12-morning-log
  say "PASS: WorkManager check ran, pool mint proved, log written, nobody woken for a normal night"
  CALM=1
elif wait_for 'You were woken' 10; then
  # The first check was slow (or the periodic worker got there first) and
  # already saw the crossing. Nothing is lost: the wake proof below stands
  # on the notification itself, not on which check fired first.
  say "NOTE: the first check already saw the crossing — going straight to the wake proof"
else
  reveal 'Above your' 5 || die "the guard's first check never reached the log"
fi

# --- the crossing: the coin slips, the guard wakes ---------------------------
# Wait out the fixture's 150 s hold (counted from the arm tap, when the
# snapshot price was fetched), then ask for one more check on purpose. Which
# worker wakes does not matter — the periodic one may get there first — so
# the assertions below are on the wake itself, never on which check fired.
if [ "$CALM" = 1 ]; then
  tap 'text="Guard"' || die "Guard tab not tappable"
  wait_for 'is being watched' 20 || die "back on the guard screen failed"
  while [ $((SECONDS - ARM_AT)) -lt 160 ]; do sleep 5; done
  # Run 18 died here with plain tap: the button sits below the fold on the
  # Guard screen and uiautomator only dumps nodes that intersect the visible
  # window, so it is not in the tree at all until the column is scrolled.
  tap_reveal 'text="Check now"' 6 || die "Check now button not tappable"
else
  # The wake already happened: go to the guard screen for the photograph.
  tap 'text="Guard"' || die "Guard tab not tappable"
  wait_for 'is being watched' 20 || die "back on the guard screen failed"
fi
# The column is scrolled down from revealing Check now; back to the top so
# the wake sentence is on screen. The guard screen refreshes itself every
# few seconds while active, so the sentence below is the worker's decision
# made visible — the first gate.
swipe_down; swipe_down
wait_for 'You were woken once' 90 || die "the worker never reported a wake after the crossing"
say "PASS: the guard woke — one notification for the episode, then silence"
# dumpsys is saved for the record, but it is NOT the gate: run 19 proved the
# worker wakes (logcat shows the heads-up appearing, CUJ NOTIFICATION_HEADS_UP_APPEAR)
# while dumpsys never printed the title on this AOSP build. The gate is the
# shade itself — the thing a person actually sees.
adb shell dumpsys notification > "$EV/notification-dumpsys.txt" 2>/dev/null || true
if grep -q 'QEPE is below your line' "$EV/notification-dumpsys.txt"; then
  say "NOTE: the title is also in dumpsys notification"
else
  say "NOTE: the title is not in dumpsys notification on this build (run 19) — the shade below is the proof"
fi
shot 12a-guard-woken
adb shell cmd statusbar expand-notifications >/dev/null 2>&1
sleep 2
shot 12b-notification-shade
hasg 'QEPE is below your line' || die "notification not visible in the shade"
say "PASS: notification visible in the shade (12b-notification-shade.png)"
# Tapping it should open the 3 a.m. screen. Best effort: the shade screenshot
# and dumpsys above are the proof; a missed tap must not fail the run.
if tap 'text="QEPE is below your line"'; then
  if wait_for 'is below your line' 20; then
    shot 12c-night-screen
    say "PASS: notification opens the 3 a.m. screen"
  else
    say "NOTE: notification tap did not land on the night screen — shade + dumpsys stand"
    adb shell cmd statusbar collapse >/dev/null 2>&1
    adb shell am start -n "$APP/.MainActivity" >/dev/null 2>&1
  fi
else
  say "NOTE: notification not tappable in the shade dump — shade + dumpsys stand"
  adb shell cmd statusbar collapse >/dev/null 2>&1
  adb shell am start -n "$APP/.MainActivity" >/dev/null 2>&1
fi
tap 'text="Morning"' || die "Morning tab not tappable (after wake)"
if ! wait_for 'You were woken' 60; then
  reveal 'You were woken' 5 || die "the wake never reached the log"
fi
shot 12d-morning-log-wake
say "PASS: wake entry in the log — one notification for the episode, then silence"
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
say "=== PRODUCT FLOW GREEN: tonight, verdict, replay, line, signed pact, guard, wake notification, morning, refusal, offline ==="

# CI note: an empty commit does not pass paths-ignore; retry with a real file.
