#!/usr/bin/env bash
# End-to-end check on the emulator: build the debug APK, install it, run the
# instrumented tests, and assert the synced row landed in Postgres.
#
# The emulator runs in a container (see scripts/emulator-up.sh for why). It
# needs ~3.2 GiB of RAM, and this host has 7.6 GiB with no swap, so the
# Gradle build happens BEFORE the emulator starts and the emulator is torn
# down afterwards. Never run a full Gradle build and the emulator at once.
#
# The Postgres assertion is the authoritative one: only the database can say
# whether the row the device pushed really landed. It fails the script.
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ANDROID_DIR="$REPO_ROOT/android"
SDK_DIR="$REPO_ROOT/.tooling/android-sdk"

export ANDROID_SDK_ROOT="$SDK_DIR"
export ANDROID_HOME="$SDK_DIR"

PG_CONTAINER="${PG_CONTAINER:-hisabkora-postgres-1}"
PG_USER="${PG_USER:-hisabkora}"
PG_DB="${PG_DB:-hisabkora}"

# The merchant the instrumented test saves. Both the test and the query
# below name it, so a change to one is a change to the other's contract.
E2E_MERCHANT="${E2E_MERCHANT:-E2E Merchant}"

log() { printf '\n=== %s ===\n' "$1"; }
fail() { printf '\nerror: %s\n' "$1" >&2; exit 1; }

cleanup() {
  docker rm -f hisabkora-emulator >/dev/null 2>&1 || true
}
trap cleanup EXIT

log "building the debug APK (before the emulator starts, to stay inside RAM)"
cd "$ANDROID_DIR"
./gradlew assembleDebug

APK="$ANDROID_DIR/app/build/outputs/apk/debug/app-debug.apk"
if [ ! -f "$APK" ]; then
  fail "expected APK at $APK"
fi

log "starting the emulator"
"$REPO_ROOT/scripts/emulator-up.sh"

log "starting adb inside the container"
"$REPO_ROOT/scripts/adb-container-start.sh" >/dev/null

log "installing the APK"
"$REPO_ROOT/scripts/adb-container.sh" install -r "$APK"

# connectedAndroidTest drives the tests through Gradle rather than by hand.
# It needs the device reachable from the host's adb, so the container's adb
# server is forwarded onto the host's 5037.
#
# The instrumented suite has two tests:
#   - OcrRecognitionTest — ML Kit reads docs/sample-receipt.png and the
#     parser extracts the pinned fields. Device-bound, no backend needed.
#   - E2ESyncTest — registers, saves a transaction, and the row is
#     asserted in Postgres below.
log "running the instrumented tests"
cd "$ANDROID_DIR"
ANDROID_SERIAL=emulator-5554 ./gradlew connectedDebugAndroidTest

log "asserting the synced row in Postgres"
ROW_COUNT="$(docker exec "$PG_CONTAINER" psql -U "$PG_USER" -d "$PG_DB" -tAc \
  "SELECT count(*) FROM transactions WHERE merchant = '$E2E_MERCHANT';")"

echo "rows with merchant '$E2E_MERCHANT': $ROW_COUNT"

if [ "$ROW_COUNT" -lt 1 ]; then
  fail "the transaction never reached Postgres — the sync path is broken"
fi

log "the row landed:"
docker exec "$PG_CONTAINER" psql -U "$PG_USER" -d "$PG_DB" -c \
  "SELECT id, kind, amount_minor, merchant, occurred_at FROM transactions WHERE merchant = '$E2E_MERCHANT' ORDER BY created_at DESC LIMIT 5;"

echo
echo "e2e run complete"
