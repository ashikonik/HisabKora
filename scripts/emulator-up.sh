#!/usr/bin/env bash
# Start the Android emulator inside a container and wait for it to boot.
#
# Why a container:
#   * A host-launched emulator does not survive the shell that started it. The
#     process group is torn down when the launching command returns, and the
#     emulator dies mid-boot with SIGKILL (exit 137) and no error in its log.
#   * A detached container is supervised by the Docker daemon, so it stays up
#     across separate commands.
#
# Why the flags:
#   * -crash-report-mode disabled: the crash handler ptraces its own QEMU
#     child. Under a restricted ptrace_scope that attach is denied and the
#     emulator dies with "short read" in process_memory.cc instead of
#     reporting anything useful.
#   * -gpu off: this host renders with swiftshader, which allocates a host
#     framebuffer per buffer. At 1080x2340 that was the difference between
#     booting and being OOM-killed.
#   * --memory: caps the container so a runaway emulator cannot take the host
#     down with it. The host has 7.6 GiB of RAM and no swap.
#
# The AVD lives in .tooling/android-home so that container writes do not land
# as root in the user's ~/.android.
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CONTAINER_NAME="${CONTAINER_NAME:-hisabkora-emulator}"
AVD_NAME="${AVD_NAME:-hisabkora_api34}"
ANDROID_HOME_DIR="$REPO_ROOT/.tooling/android-home"
SDK_DIR="$REPO_ROOT/.tooling/android-sdk"
IMAGE="${EMULATOR_IMAGE:-hisabkora/emulator:local}"
MEMORY_LIMIT="${EMULATOR_MEMORY:-3400m}"

log() { printf '\n=== %s ===\n' "$1"; }

log "clearing stale emulator locks"
docker rm -f "$CONTAINER_NAME" >/dev/null 2>&1 || true
find "$ANDROID_HOME_DIR" -name '*.lock' -delete 2>/dev/null || true

log "building the emulator image"
docker build -q -f "$REPO_ROOT/infra/emulator.Dockerfile" -t "$IMAGE" "$REPO_ROOT/infra" >/dev/null

log "starting the emulator container"
docker run -d --name "$CONTAINER_NAME" \
  --device /dev/kvm --group-add "$(stat -c '%g' /dev/kvm)" \
  --security-opt seccomp=unconfined --cap-add SYS_PTRACE \
  --memory "$MEMORY_LIMIT" --memory-swap "$MEMORY_LIMIT" \
  -p 5554:5554 -p 5555:5555 -p 5038:5037 \
  -e HOME=/opt/android-home \
  -e ANDROID_SDK_ROOT=/opt/android-sdk \
  -e ANDROID_AVD_HOME=/opt/android-home/avd \
  -v "$SDK_DIR:/opt/android-sdk:ro" \
  -v "$ANDROID_HOME_DIR:/opt/android-home:rw" \
  -e LD_LIBRARY_PATH="/opt/android-sdk/emulator/lib64:/opt/android-sdk/emulator/lib64/qt:/opt/android-sdk/emulator/qemu/linux-x86_64/lib64:/opt/android-sdk/emulator/qemu/linux-x86_64/lib64/qt" \
  --entrypoint /opt/android-sdk/emulator/emulator \
  "$IMAGE" \
  -avd "$AVD_NAME" \
  -no-window -no-audio -no-boot-anim -no-snapshot \
  -crash-report-mode disabled \
  -gpu off \
  >/dev/null

log "waiting for the guest to boot"
for _ in $(seq 1 60); do
  if docker logs "$CONTAINER_NAME" 2>&1 | grep -q 'Boot completed in'; then
    echo "booted"
    exit 0
  fi
  if ! docker ps --filter "name=$CONTAINER_NAME" --filter status=running -q | grep -q .; then
    echo "error: the emulator container exited before booting" >&2
    docker logs "$CONTAINER_NAME" 2>&1 | tail -20 >&2
    exit 1
  fi
  sleep 5
done

echo "error: the emulator did not report a completed boot within 5 minutes" >&2
docker logs "$CONTAINER_NAME" 2>&1 | tail -20 >&2
exit 1
