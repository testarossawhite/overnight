#!/usr/bin/env bash
# Wallet gate: the exact release APK judges would install, on a real emulator,
# handing off to Solana Mobile's official Fake Wallet and back.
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
# Assertions require transitions, not states: the connect button must be seen
# first, the wallet's own authorize fragment must appear, an address must come
# back, then the wallet's sign_payloads fragment must appear and a full-length
# base58 signature must come back into our UI. A handoff that silently never
# happened cannot pass this.
set -uo pipefail

APP=com.testarossa.overnight
FW=com.solana.mobilewalletadapter.fakewallet
FAKE_WALLET_URL="https://github.com/solana-mobile/mobile-wallet-adapter/releases/download/v2.1.1/fakewallet-v1-debug.apk"
APK="${APK:?APK env var must point at the release APK}"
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
  adb logcat -d 2>/dev/null | grep -E 'FATAL EXCEPTION|AndroidRuntime|overnight|seekerconnect|mobilewalletadapter' | tail -40
  exit 1
}

say "=== Overnight wallet gate (release APK + official Fake Wallet) ==="
adb devices -l
say "emulator: sdk=$(adb shell getprop ro.build.version.sdk | tr -d '\r') model=$(adb shell getprop ro.product.model | tr -d '\r') abi=$(adb shell getprop ro.product.cpu.abi | tr -d '\r')"
say "apk: $APK ($(stat -c%s "$APK") bytes)"

curl -fsSL "$FAKE_WALLET_URL" -o /tmp/fakewallet.apk || die "could not download pinned Fake Wallet v2.1.1"
say "fakewallet: v2.1.1 fakewallet-v1-debug.apk ($(stat -c%s /tmp/fakewallet.apk) bytes)"
adb install -r /tmp/fakewallet.apk || die "Fake Wallet install failed"
adb install -r "$APK" || die "release APK install failed"
say "PASS: Fake Wallet and release APK installed"
adb shell dumpsys package "$APP" | grep -E 'versionName|versionCode|targetSdk|primaryCpuAbi' | head -6 | tee -a "$RESULT"

adb logcat -c || true
adb shell am start -W -n "$APP/.MainActivity" | grep -E 'Status|TotalTime|WaitTime' | tee -a "$RESULT"
wait_for 'text="Connect with Seeker"' 30 || die "app launched but the Seeker Connect button never appeared"
adb shell pidof "$APP" >/dev/null || die "app process dead after launch"
shot 01-launch
say "PASS: cold launch, disconnected baseline on screen"

# --- connect -------------------------------------------------------------
tap 'text="Connect with Seeker"' || die "connect button not tappable"
wait_for 'id/authorize"' 30 || die "wallet never reached its authorize fragment (handoff did not happen)"
shot 02-wallet-authorize
tap 'id/btn_authorize"' || die "wallet authorize button not found"
if ! wait_for 'text="Connected:' 25; then
  adb shell am start -n "$APP/.MainActivity" >/dev/null 2>&1
  wait_for 'text="Connected:' 20 || die "authorized in the wallet but no address came back into the app"
fi
CONNECTED=$(grep -oE 'text="Connected: [^"]+"' "$SNAP" | head -1)
shot 03-connected
say "PASS: connect bound an account — $CONNECTED"

# --- sign message ---------------------------------------------------------
wait_for 'text="Sign message"' 15 || die "connected but no sign button"
tap 'text="Sign message"' || die "sign button not tappable"
wait_for 'id/sign_payloads"' 30 || die "wallet never reached its sign_payloads fragment"
shot 04-wallet-sign
tap 'id/btn_authorize"' || die "wallet sign-approve button not found"
if ! wait_for 'text="Signature:' 25; then
  adb shell am start -n "$APP/.MainActivity" >/dev/null 2>&1
  wait_for 'text="Signature:' 20 || die "approved in the wallet but no signature came back into the app"
fi
SIG=$(grep -oE 'text="Signature: [1-9A-HJ-NP-Za-km-z]+"' "$SNAP" | head -1 | sed 's/.*Signature: //; s/"$//')
shot 05-signed
[ -n "$SIG" ] || die "signature label present but not base58"
# An ed25519 signature is 64 bytes = 87-88 base58 chars. Anything much shorter
# is not a signature, whatever the label says.
[ "${#SIG}" -ge 80 ] || die "signature too short to be ed25519 (${#SIG} chars): $SIG"
say "PASS: sign message returned a ${#SIG}-char base58 signature"
say "signature: $SIG"

adb logcat -d 2>/dev/null | grep -E 'FATAL EXCEPTION' && die "FATAL EXCEPTION in logcat during the flow"
say "PASS: no fatal exceptions"
say "=== WALLET GATE GREEN: install + launch + connect + sign, mainnet, zero balance ==="
