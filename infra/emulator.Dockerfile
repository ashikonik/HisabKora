# Minimal image for running the Android emulator.
#
# Why not a prebuilt emulator image: the ready-made ones ship system images
# for a dozen API levels (9 GB+ extracted), and this host only has 18 GB of
# free disk. The SDK in the repo already has the one image we need, so the
# image here carries only the system libraries the emulator binary links
# against; the SDK is bind-mounted at run time.
FROM debian:bookworm-slim

RUN apt-get update && apt-get install --no-install-recommends -y \
      libc6 \
      libstdc++6 \
      libglib2.0-0 \
      libx11-6 \
      libxcb1 \
      libxext6 \
      libxrender1 \
      libxi6 \
      libxcursor1 \
      libxfixes3 \
      libxdamage1 \
      libxrandr2 \
      libxinerama1 \
      libpulse0 \
      libasound2 \
      libnss3 \
      libnspr4 \
      libdbus-1-3 \
      libexpat1 \
      libfontconfig1 \
      libfreetype6 \
      zlib1g \
      libpng16-16 \
      libxkbcommon0 \
      libwayland-client0 \
      libdrm2 \
      libgbm1 \
      libxshmfence1 \
      libgl1 \
      libegl1 \
      libgles2 \
      libvulkan1 \
      libopengl0 \
      libatk1.0-0 \
      libatk-bridge2.0-0 \
      libatspi2.0-0 \
      libcairo2 \
      libpango-1.0-0 \
      libpangocairo-1.0-0 \
      libudev1 \
      libusb-1.0-0 \
      libcap2 \
      libxkbfile1 \
      libxmu6 \
      libxext6 \
      libxtst6 \
      libxcursor1 \
      libxss1 \
      libsm6 \
      libice6 \
      libglvnd0 \
      libglapi-mesa \
      libdrm-amdgpu1 \
      libdrm-nouveau2 \
      libdrm-radeon1 \
      libdrm-intel1 \
      libvirglrenderer1 \
      mesa-vulkan-drivers \
      libpulse0 \
      && rm -rf /var/lib/apt/lists/*

ENV ANDROID_SDK_ROOT=/opt/android-sdk
ENV ANDROID_HOME=/opt/android-sdk
ENV LD_LIBRARY_PATH=/opt/android-sdk/emulator/lib64:/opt/android-sdk/emulator/lib64/qt:/opt/android-sdk/emulator/qemu/linux-x86_64/lib64:/opt/android-sdk/emulator/qemu/linux-x86_64/lib64/qt

WORKDIR /workspace
