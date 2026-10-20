#!/usr/bin/env bash
# Installs the Android SDK + a Gradle wrapper so HisabKora can be built and
# tested locally. Safe to re-run: each step checks before doing work.
#
# Run it from a normal shell (NOT through an agent sandbox):
#   bash ~/Projects/HisabKora/scripts/install-android-toolchain.sh
#
# Why a script: the Android SDK needs ANDROID_HOME exported consistently across
# several invocations, and sdkmanager writes outside the agent's file scope.

set -euo pipefail

SDK_DIR="${SDK_DIR:-/run/media/biloi/6CBC0C2DBC0BEFFE/dev/android-sdk}"
CMDLINE_VERSION="11076708"
API_LEVEL="${API_LEVEL:-34}"
BUILD_TOOLS="${BUILD_TOOLS:-34.0.0}"

echo "==> SDK location: $SDK_DIR"

# ── 1. Command-line tools ────────────────────────────────────────────────────
if [[ ! -x "$SDK_DIR/cmdline-tools/latest/bin/sdkmanager" ]]; then
  echo "==> Downloading command-line tools (cmdline-tools $CMDLINE_VERSION)"
  mkdir -p "$SDK_DIR/cmdline-tools"
  tmp_zip="$(mktemp -t cmdtools.XXXXXX.zip)"
  curl -fsSL -o "$tmp_zip" \
    "https://dl.google.com/android/repository/commandlinetools-linux-${CMDLINE_VERSION}_latest.zip"
  unzip -q -o "$tmp_zip" -d "$SDK_DIR/cmdline-tools"
  mv "$SDK_DIR/cmdline-tools/cmdline-tools" "$SDK_DIR/cmdline-tools/latest"
  rm -f "$tmp_zip"
else
  echo "==> Command-line tools already present, skipping"
fi

export ANDROID_HOME="$SDK_DIR"
export ANDROID_SDK_ROOT="$SDK_DIR"
export PATH="$SDK_DIR/cmdline-tools/latest/bin:$SDK_DIR/platform-tools:$PATH"

# ── 2. Licenses ──────────────────────────────────────────────────────────────
echo "==> Accepting SDK licenses"
yes | sdkmanager --licenses > /dev/null 2>&1 || true

# ── 3. Platform + build-tools + platform-tools ───────────────────────────────
echo "==> Installing platform-tools, platforms;android-$API_LEVEL, build-tools;$BUILD_TOOLS"
sdkmanager --install \
  "platform-tools" \
  "platforms;android-$API_LEVEL" \
  "build-tools;$BUILD_TOOLS"

echo "==> Done. Installed packages:"
sdkmanager --list_installed

# ── 5. Persist env for future shells ─────────────────────────────────────────
PROFILE_FILE="$HOME/.config/hisabkora-android-env.sh"
mkdir -p "$(dirname "$PROFILE_FILE")"
cat > "$PROFILE_FILE" <<EOF
# Android SDK environment for HisabKora. Source this from ~/.bashrc if desired:
#   source "$PROFILE_FILE"
export ANDROID_HOME="$SDK_DIR"
export ANDROID_SDK_ROOT="$SDK_DIR"
export PATH="\$ANDROID_HOME/cmdline-tools/latest/bin:\$ANDROID_HOME/platform-tools:\$PATH"
EOF
echo "==> Wrote env file: $PROFILE_FILE"
echo "==> To use it in this shell now:  source $PROFILE_FILE"

# ── 6. Gradle wrapper ────────────────────────────────────────────────────────
# The repo deliberately does not check in gradlew + gradle-wrapper.jar (binary).
# Generate them once from a real Gradle install.
GRADLE_VERSION="${GRADLE_VERSION:-8.7}"
REPO_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

if [[ ! -x "$REPO_DIR/android/gradlew" ]]; then
  if command -v gradle > /dev/null 2>&1; then
    echo "==> Generating Gradle wrapper $GRADLE_VERSION"
    (cd "$REPO_DIR/android" && gradle wrapper --gradle-version "$GRADLE_VERSION")
  else
    echo "==> WARNING: 'gradle' not on PATH, skipping wrapper generation."
    echo "    Install it (Manjaro/Arch:  sudo pacman -S gradle) and re-run,"
    echo "    or copy gradlew + gradle/wrapper/gradle-wrapper.jar from any"
    echo "    other Android project into $REPO_DIR/android/."
  fi
fi

cat <<'EOF'

Done. To build HisabKora:

  source ~/.config/hisabkora-android-env.sh
  cd ~/Projects/HisabKora/android

  ./gradlew :app:assembleDebug
  ./gradlew :app:testDebugUnitTest
EOF