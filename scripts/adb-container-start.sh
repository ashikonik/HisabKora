#!/usr/bin/env bash
# Start the adb server inside the emulator container.
#
# The emulator's own adb server has to run inside the container; the host's
# adb talks to it over the published port. Without this the device shows up
# as "offline".
set -euo pipefail

CONTAINER_NAME="${CONTAINER_NAME:-hisabkora-emulator}"
SDK="/opt/android-sdk/platform-tools/adb"

docker exec "$CONTAINER_NAME" "$SDK" start-server
docker exec "$CONTAINER_NAME" "$SDK" devices
