#!/usr/bin/env bash
# Create the HisabKora emulator AVD if it does not already exist.
#
# Why a script: the AVD is a build prerequisite for Phase 4 (the emulator E2E
# test), so it needs to be reproducible and documented rather than a one-off
# command someone has to remember.
#
# The system image (android-34;google_apis;x86_64) is already installed in the
# in-repo SDK at .tooling/android-sdk, so this only writes the AVD definition.
set -euo pipefail

SDK_ROOT="${ANDROID_SDK_ROOT:-$PWD/.tooling/android-sdk}"
AVD_NAME="${AVD_NAME:-hisabkora_api34}"
IMAGE="${IMAGE:-system-images;android-34;google_apis;x86_64}"

if [ ! -d "$SDK_ROOT" ]; then
  echo "error: Android SDK not found at $SDK_ROOT" >&2
  echo "       run scripts/install-android-toolchain.sh first" >&2
  exit 1
fi

export ANDROID_HOME="$SDK_ROOT"
export ANDROID_SDK_ROOT="$SDK_ROOT"

AVDMANAGER="$SDK_ROOT/cmdline-tools/latest/bin/avdmanager"
if [ ! -x "$AVDMANAGER" ]; then
  echo "error: avdmanager not found at $AVDMANAGER" >&2
  exit 1
fi

if "$AVDMANAGER" list avd 2>/dev/null | grep -q "Name: $AVD_NAME"; then
  echo "avd '$AVD_NAME' already exists — nothing to do"
  exit 0
fi

echo "creating avd '$AVD_NAME' from $IMAGE"
# avdmanager asks "Do you wish to create a custom hardware profile?" — answer no.
printf 'no\n' | "$AVDMANAGER" create avd \
  -n "$AVD_NAME" \
  -k "$IMAGE" \
  -d pixel_5

# RAM-tuned for this host: 7.6 GiB total with no swap, and the Gradle build
# needs ~2.5 GiB. Keep the emulator small and never run both at once.
CONFIG_DIR="$HOME/.android/avd/$AVD_NAME.avd"
if [ -f "$CONFIG_DIR/config.ini" ]; then
  for kv in "hw.ramSize=1536" "vm.heapSize=256"; do
    key="${kv%%=*}"
    if grep -q "^$key=" "$CONFIG_DIR/config.ini"; then
      sed -i "s/^$key=.*/$kv/" "$CONFIG_DIR/config.ini"
    else
      printf '%s\n' "$kv" >> "$CONFIG_DIR/config.ini"
    fi
  done
  echo "tuned config.ini: hw.ramSize=1536 vm.heapSize=256"
fi

echo "done — boot it with:"
echo "  emulator -avd $AVD_NAME -no-window -no-audio -no-boot-anim \\"
echo "    -gpu swiftshader_indirect -no-snapshot"
