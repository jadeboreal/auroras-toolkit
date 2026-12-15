# Changelog

## v2.3-beta.4

- Reworked the Device processor card. Cropped manufacturer artwork sits beside the chip name, available CPU cores, and primary ABI.
- Added the CPU clock range and fastest sampled clock in GHz for this phone and authorized ADB targets that report those readings.
- Added offline, expandable package descriptions from UAD Next Generation in Debloat & App Manager. Locally installed apps can also supply their own descriptions.
- Extended the App Manager and App Launcher backgrounds behind Android’s status and navigation bars. Search, list, and uninstall controls stay within the usable screen area.
- Kept the beta 1, beta 2, and beta 3 changelogs.

## v2.3-beta.3

- Added **Settings → Credits** for Toolkit creator and maintainer jadeboreal and the projects used by Toolkit.
- Bundled Android-native ARM64 adb and fastboot 37.0.0 plus an Android build of Llucs’ open-source Odin4 7.3.1 for Android 11 or newer. Settings shows which tools are bundled or imported.
- Gave root and Shizuku separate private tool directories and ADB configurations. Import custom binaries again and pair wireless ADB again when you first use the new backend directories.
- Fixed command failures being reported as completed, kept tool imports atomic, and removed temporary files after installs and flashes.
- Flashing requires a selected Download mode device. The built-in Odin4 offers validation without flashing. The erase toggle applies to imported tools that support it.
- Kept the beta 1 and beta 2 changelogs.

## v2.3-beta.2

- Tabs use their available width. Classic scrolls only when the full set overflows. Fit All and Compact shrink tab labels and spacing when needed.
- Redesigned Home and Android launcher widgets with reading tiles. Move widget configuration to **Settings → Widgets**. The launcher widget adapts to its size and shows the number of hidden readings.
- Added **Select all apps in this category** in Debloat & App Manager. It respects the active search, app-type, and risk filters, and can clear the same results without clearing other selections. Bulk uninstall asks for confirmation.
- The Install tab accepts signed APK and ATK files, ZIP-based APKM bundles, compatible device-specific APKS archives, and APK-only XAPK and ZIP bundles. Android confirms local installs of single APKs and split sets. Extra OBB game files and ambiguous multi-variant bundles need a compatible export.
- Included the beta 1 changes in the beta 2 release notes and in-app changelog.

## v2.3-beta.1

- Tablet pages scroll from either side of the centered content. All tab-bar styles use the available tablet width.
- Toolkit Home and launcher widgets can show SoC temperature, available RAM, and free internal storage. Resize the launcher widget to show more selected metrics.
- Device shows the identified CPU model in Hardware and adds a processor card with manufacturer artwork for supported chips.
- SoC readings depend on the phone’s sensors and authorized access. Values that the device does not expose appear as unavailable. Manufacturer images need a network connection when first loaded.

## v2.2

- Added an Automatic theme that follows the same Halloween and Christmas calendar as the website and uses Aurora between holidays. Both holiday palettes can also be selected manually.
- Changed the default corner radius to 14 dp for adjustable themes. Existing roundness preferences and the Metro, Holo, and Material You shapes still apply.
- Switched app labels, menus, dialogs, settings, and widget labels to lowercase. File names, terminal output, and technical values retain their original casing.

## v2.1

- Fixed the clipped **Uninstall selected** action in Debloat & App Manager. App Manager and App Launcher now open as full screens with safe margins, scrollable search and results, and a fixed action footer. The full uninstall log opens from **View log**.
- Restored **Single-Line (Fit All)** and added **Compact (More menu)** as a separate layout. **Classic (Scrolling)** is still available.
- Expanded battery diagnostics for this phone and authorized ADB targets. Toolkit checks Android battery properties, more fuel-gauge files, and Samsung battery diagnostics when available. Battery shows current, average current, remaining charge, chemistry, and the source of the health reading. Missing cycle data is shown as unavailable instead of zero. When Samsung only exposes its usage counter, it appears separately from charge cycles.
- Moved Toolkit’s font family, bold toggle, and preview to Settings. Reworked the system typography page with font size presets, a custom scale, a system bold toggle, and a picker for phones that expose Android font overlays. Galaxy font families are selected in **Display → Font size and style → Font style**.
- Added slide and fade transitions to Software Update and the rest of the app, animated tab highlights and button presses, and smoothed changing card heights, app lists, battery progress, and update status. **Interface animations** toggles the added motion.
- Updated the installed app version to **v2.1** and kept previous release notes in **Settings → Changelog**.

## v2 (Toolkit v2.0.1)

- Renamed the Android app to Toolkit. Refreshed the Aurora theme with a new palette, a dashboard, and a compact navigation bar. The adaptive launcher icon has smaller artwork and supports Material You.
- Added a Battery tab for charge, charging status, condition, temperature, voltage, estimated capacity retention, and cycle count. Capacity and cycle data appear when the device reports them.
- Added customizable battery widgets to Toolkit Home and the Android home screen. Choose which readings to show, including charge, battery health, temperature, and cycles.
- Added a hardware section to Device with SoC, GPU, available CPU cores, supported ABIs, RAM, and storage. Battery and hardware views support this phone and an authorized ADB target.
- Added an Apps tab with a fullscreen launcher and Debloat & App Manager. Both share System/User and Recommended, Advanced, Expert, Unsafe, and Unlisted removal tags and filters.
- Added scrcpy screen mirroring with three quality settings and a SHA-256 file checker.
- Software Update checks GitHub Releases for signed `.atk` files. It reports whether the channel is older or up to date, and downloads a newer build before opening Android’s installer.
- Added **Update with File** for signed `.atk` and APK files. Toolkit validates their package and signing certificate, reports when the same build is installed, and asks before submitting an older build to Android’s installer. Android can block downgrades.
- Removed the Google Drive updater source. Reduced repeated ADB scans, grouped binary detection, and removed continuous animation from Software Update.
- Fresh launches and upgrades show the current release notes. **Settings → Changelog** shows the full history.

## v1.2

- Added Windows Metro and Android Holo themes, 12 built-in wallpapers, and a custom wallpaper picker with blur and dimming controls.
- Fixed the Toolkit font selector, added a Bold toggle to the Font page, and added a shortcut to Android’s Display settings for system-wide font changes.
- Hid Roundness and Card opacity under Material You. Added Material You support to the launcher icon.
- Made both screen tests fullscreen, including the area around the display cutout. Fixed Exit on the pixel tester. Touch traces now stay until you clear or exit the test.
- Made Debloat & App Manager fullscreen. Added System and User tags, plus Recommended, Advanced, Expert, Unsafe, and Unlisted removal tags and filters.
- Fixed GitHub release detection and APK downloads, and fixed Water Ejector playback and vibration when stopping and restarting.
