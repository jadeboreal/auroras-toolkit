# Toolkit

Android app built with Kotlin and Jetpack Compose that uses Shizuku or root to manage phones.

See the [changelog](CHANGELOG.md) for release notes.

The Automatic theme follows the website’s Halloween and Christmas calendar and uses Aurora between holidays. Choose a fixed theme in **Settings → Appearance**.

## Pages

- **Home**: customizable battery widgets, Shizuku and root status, connected phones, and links to every tool
- **Device**: SoC, GPU, CPU cores and ABIs, RAM, storage, Android build, root and Knox
- **Battery**: charge, condition, temperature, voltage, electrical readings, and device-reported capacity, health and cycles
- **Apps**: launcher and fullscreen App Manager with app type and removal risk tags
- **Flash**: odin4 with BL/AP/CP/CSC/USERDATA slots, Download mode phone scan, reboot/validate/erase options
- **Install**: one or many APKs, split sets, downgrade and grant-all options, on this phone or a connected one
- **Power**: reboot, recovery, bootloader, Download mode, fastbootd, EDL, soft reboot, shutdown
- **Terminal**: phone shell or raw adb, with history, stop and clear
- **Font**: system font size and bold with authorized shell access, plus a family picker on devices with Android font overlays. On Galaxy, choose installed families through the phone’s Font size and style screen.
- **Settings**: Toolkit font family and bold, theme, roundness, card opacity, interface animations, tab layout and position, app wallpaper with blur and dimming, access mode, flashing options, terminal font and history, binary import, reset

## Build and rebuild with Apktool

Use JDK 17, Gradle 9.6.0, Android SDK Platform 35, Android Build Tools 36.0.0, and Apktool 3.0.3. Compile the Kotlin and Compose source with Gradle, then pass the unsigned APK to the Apktool rebuild script. Android Studio is optional.

```sh
gradle :app:assembleRelease
export ANDROID_BUILD_TOOLS=/path/to/android-sdk/build-tools/36.0.0
./apktool/rebuild.sh app/build/outputs/apk/release/app-release-unsigned.apk \
  /path/to/signing-keystore.p12 key-alias toolkit.apk
```

The script decodes and rebuilds APK resources while preserving the compiled DEX files, then aligns and verifies the signed package. It prompts for signing credentials. For automation, use `TOOLKIT_KEYSTORE_PASSWORD` and, if the key has a separate password, `TOOLKIT_KEY_PASSWORD`. Use the signing key for the installed build to deliver an in-place update.

Removal levels in App Manager come from Universal Android Debloater Next Generation. The pinned dataset revision and license are in `app/src/main/assets/debloat`.

## Mirroring and offline updates

For phone-to-phone mirroring, import Android ARM64 adb under Settings → Binaries. Authorize the target phone over ADB, select it, and open Screen mirror. The bundled scrcpy server provides an H.264 video preview with three quality settings.

Software Update checks for `.atk` assets in [GitHub Releases](https://github.com/jadeboreal/auroras-toolkit/releases) and opens Android’s installer after downloading and verifying a newer build. **Update with File** also accepts a local signed `.atk` or APK. An `.atk` is the complete signed APK with an alternate extension. It must match the installed app’s package ID and signing certificate. Toolkit prompts before handing an older build to Android, which can block a downgrade.

Toolkit v2 uses the Android application ID `dev.aurora.toolkit`. It can be installed alongside v1.2.

## Battery widgets

Use **Customize** under **My widgets** on Toolkit Home to select readings. The same selection applies to **Toolkit Battery** widgets added from your Android launcher. Tap a launcher widget to open Battery. Android schedules periodic refreshes for launcher widgets.

## Binaries

The app does not bundle odin4, adb or fastboot. In Settings under Binaries, import arm64 Android builds of the ones you need. They are copied to `/data/local/tmp/auroratoolkit` and added to PATH for every command.

## Notes

- Flashing and adb over USB need raw access to `/dev/bus/usb`, which normally requires root. With Shizuku only, adb over Wi-Fi (`adb connect ip:port` in the Terminal) is the reliable path.
- Without root, `Soft reboot` is disabled and power actions use `svc power`.
- The Terminal runs one command at a time and is not an interactive PTY.


## App wallpaper

In Settings → App wallpaper, select a bundled image or choose a custom image from the phone. Blur and dimming are available for the selected wallpaper.

## Local device features without ADB

- The Device page displays basic information directly through Android's `Build` APIs. Root and Knox checks are displayed together with the basic device information and run when the Device page opens; use Refresh all device checks to rerun them.
- For installing an APK on the same phone, the app opens Android's built-in package installer. Android asks you to confirm; this is not a silent install. The simple local flow handles one APK at a time. ADB/Shizuku/root is still needed for advanced installs on another device or split APK sets.
