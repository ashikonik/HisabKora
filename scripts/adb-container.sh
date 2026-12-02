#!/usr/bin/env bash
# Run adb against the containerised emulator.
#
# Everything goes through the container: the emulator's adb server runs
# there, and forwarding its port to the host does not work cleanly because
# the host already has an adb server on 5037 and the forwarded socket resets
# on version negotiation.
set -euo pipefail

CONTAINER_NAME="${CONTAINER_NAME:-hisabkora-emulator}"
SDK="/opt/android-sdk/platform-tools/adb"

docker exec "$CONTAINER_NAME" "$SDK" "$@"
