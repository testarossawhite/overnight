#!/usr/bin/env bash
# Everything that runs with the emulator booted, with full logs kept in
# ci-evidence/. Actions job logs need auth to download even on public repos;
# our evidence branch does not, so a red run must explain itself there.
set -uo pipefail
mkdir -p ci-evidence

bash ci/emulator-e2e.sh 2>&1 | tee ci-evidence/e2e.log
GATE=${PIPESTATUS[0]}
[ "$GATE" -eq 0 ] || { echo "wallet gate failed ($GATE) — instrumented tests not run"; exit "$GATE"; }

./gradlew --no-daemon connectedDebugAndroidTest 2>&1 | tee ci-evidence/instrumented.log
exit "${PIPESTATUS[0]}"
