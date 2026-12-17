# Android native tools

Toolkit uses these tools on supported ARM64, ARM32, x86 and x86-64 Android devices with API 30 or newer. ADB requires Android debugging authorization. Fastboot and Odin4 use the corresponding bootloader or Download mode on a connected phone. Raw USB access is normally available through the root backend.

## ADB and Fastboot

The bundled executables are from [lzhiyong/android-sdk-tools 37.0.0](https://github.com/lzhiyong/android-sdk-tools/releases/tag/37.0.0), built from AOSP. They are the `platform-tools/adb` and `platform-tools/fastboot` files in the pinned per-architecture archives. The [tagged build recipes](https://github.com/lzhiyong/android-sdk-tools/tree/37.0.0) identify the corresponding upstream repositories.

## Rebuilding Odin4

Use the Linux x86-64 Android NDK r30, CMake, Ninja, Make, and pkg-config. Unpack [Llucs’ Odin4 v7.3.1](https://github.com/Llucs/odin4/tree/v7.3.1), [Crypto++ 8.9.0](https://github.com/weidai11/cryptopp/tree/CRYPTOPP_8_9_0), and the [libusb 1.0.29 source archive](sources/libusb-1.0.29.tar.bz2). From the repository root run the following.

```sh
export ANDROID_NDK_HOME=/path/to/android-ndk-r30
./tools/build-android-odin4.sh /path/to/odin4 /path/to/libusb /path/to/cryptopp \
  app/src/main/assets/native-tools/arm64-v8a
```

Set `TOOLKIT_ANDROID_ABI` to `armeabi-v7a`, `x86` or `x86_64` to build for another ABI. The script builds an Android PIE executable and a shared `libusb-1.0.so`. Odin4 resolves libusb next to the executable, so a compatible modified build of that library can replace it. The build adapts the upstream CMake linker settings for Android and uses Crypto++’s portable implementation. [Native notices and licenses](../app/src/main/assets/native-tools/NOTICE) cover the bundled components.
