# Changelog

## v3

- Built-in Shizuku prompts when an app requests access. Review and revoke grants from Allowed apps.
- App Manager loads real app icons on connected Android devices, searches package names and descriptions, and lists removed apps for restoration. Toolkit asks Android to retain data when removing an app.
- The updater supports confirmed downgrades through Shizuku or root where Android allows them. If the device DNS lookup for GitHub fails, update checks can use an HTTPS DNS fallback.
- Windows Metro and Android Holo use square corners. Other themes can match the screen’s corner radius, which Appearance reports in dp.
- Automatic uses green outside the Halloween and Christmas seasons. Custom accent fills use the chosen color, with Old accent colors available for the previous style.
- Window blur and animation tiers use compatible device settings. On supported Xiaomi builds, animation tier controls launcher effects without changing animation speeds.

## v2.6

- Added left or right sidebar navigation with icon and label styles and Single-Line, Classic, and Compact layouts. Automatically hide any navigation bar and reveal it with its edge menu button.
- Improved navigation transitions and preserved the Settings scroll position when returning from Software Update.
- Added Change icon in Appearance with Aurora, Ocean, Violet and Terminal adaptive launcher icons, including themed monochrome artwork.
- Added phone shell presets for Android animation tiers, supported window blur, dark mode, rotation, adaptive brightness, screen timeout, touch indicators and pointer location.
- Added Software Update banners with release details. Tap the banner seven times to unlock Beta updates; Stable is the default until unlocked.
- Added consistent frosted cards with 6 dp blur, shared wallpaper textures, and native dialog blur on supported devices.
- Added Report bug and Request feature side by side on Home and View source code under About & Updates.
- Moved the compact Shizuku status, Refresh and Built-in Shizuku controls onto one row on Home, and use Shizuku for supported system typography changes when authorized.
- Prioritized authorized shell battery diagnostics on the Battery page and widgets. Unavailable capacity and cycle readings remain identified as unavailable.
- Added a kernel version advisory check against numerical CISA known-exploited vulnerability records. Upstream version matches are potential indicators; vendor backports and kernel configuration can affect applicability.

## v2.5

- Added **Search APK online** to Install. Search the web or F-Droid by app name or package ID, then select the downloaded file in Toolkit.
- Added **Debloat packs** to Debloat & App Manager. Build a selection of installed apps by removal level, manufacturer, or package category. Packs include Recommended, Advanced, and Expert ratings and open the selection for review.
- Added an uninstall confirmation in App Manager that lists the selected apps, package IDs, and removal ratings before removing them.
- Added two hidden games, **Signal Sweep** and **Signal Memory**, in the Settings changelog.

## v2.4

- Added a Shizuku tab with the built-in Shizuku Next service, an opt-in watchdog, and startup after boot for supported root and wireless sessions. Start it with wireless debugging, an authorized ADB computer, or root.
- Added six-digit notification pairing for wireless debugging. Toolkit discovers Android’s pairing and connection ports, reports each startup stage separately, and asks for a new pairing dialog after a rejected code. The Shizuku tab can also connect to an existing authorized local ADB listener and open Android’s USB debugging settings.
- Fixed Samsung ADB startup by separating the root and Shizuku server sockets. Added Android-native ADB, fastboot, Odin4, and libusb for ARM32, x86, and x86-64 alongside ARM64.
- Expanded Android and vendor battery diagnostics, including Samsung’s battery health and usage readings. The usage counter is shown separately from charge cycles, and capacity retention estimates identify their reference.
- Added selectable Galaxy fonts for Toolkit, a direct shortcut to Samsung’s system font picker, and a Knox permission status check on compatible Samsung devices.
- Added custom icons across Home and navigation, frosted headers, top and bottom scroll fades, and a blurred wallpaper in App Manager. Dialogs use an accessible close icon. Removed the duplicate App Manager shortcut from Device.
- Moved Blue, Navy, and Nord to the accent picker. Added controls to choose and reorder shortcuts on Compact navigation.
- Added automatic checks and a fixed Check for updates button on Software Update. The updater v1.6 menu includes file installation, GitHub releases, a downgrade toggle, and About version.
- Added a downgrade picker for published v2 builds in Software Update. It appears when downgrades are enabled and checks the signed package before asking for confirmation.
- Added a website shortcut under Credits.
- Settings shows stable release notes on the Stable channel and includes prerelease notes on the Beta channel.

## v2.3

- Added preset and custom hex accent colors in **Settings → Appearance** for Aurora, Windows Metro, and Material You. **Theme default** restores the theme’s original accent.
- Improved tablet layouts. Pages scroll from the side gutters and the tab bar spans the available width. Classic scrolls on overflow, while Fit All and Compact shrink to fit.
- Redesigned Toolkit Home and launcher widgets and moved their controls to **Settings → Widgets**. Widgets can show SoC temperature, available RAM, and free internal storage. The launcher widget adapts to its size and counts hidden readings.
- Added a Device card with cropped manufacturer chip artwork beside the CPU model, available cores, primary ABI, and clock range and fastest sampled speed in GHz when reported. Hardware details can be copied, including readings from authorized ADB targets.
- Made App Manager and App Launcher edge-to-edge while keeping controls clear of the system bars. App Manager shows expandable offline descriptions from UAD Next Generation or from locally installed apps when available.
- Added one-tap search clearing and a selection review across filters. Select all applies to the current category and filters. Bulk uninstall asks for confirmation.
- The Install tab accepts signed APK and ATK files, ZIP-based APKM bundles, device-compatible APKS archives, and XAPK and ZIP bundles containing only APKs. Android confirms local installs. Extra OBB files and ambiguous multi-variant bundles need a compatible export.
- Bundled ARM64 adb and fastboot 37.0.0 and an Android build of Llucs’ open-source Odin4 7.3.1 for Android 11 or newer. Settings shows which tools are bundled or imported. **Settings → Credits** lists jadeboreal and Toolkit’s dependencies.
- Root and Shizuku now use separate private tool directories and ADB configurations. Reimport custom binaries and pair wireless ADB again when first using the new backend directories.
- Fixed command failure reporting, made tool imports atomic, and cleaned up temporary files after installs and flashes. Firmware flashing requires a selected Download mode device. Built-in Odin4 can validate without flashing, and the erase toggle applies to compatible imported tools.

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
- Fresh launches and upgrades show the current release notes. **Settings → Changelog** shows the release history.

## v1.2

- Added Windows Metro and Android Holo themes, 12 built-in wallpapers, and a custom wallpaper picker with blur and dimming controls.
- Fixed the Toolkit font selector, added a Bold toggle to the Font page, and added a shortcut to Android’s Display settings for system-wide font changes.
- Hid Roundness and Card opacity under Material You. Added Material You support to the launcher icon.
- Made both screen tests fullscreen, including the area around the display cutout. Fixed Exit on the pixel tester. Touch traces now stay until you clear or exit the test.
- Made Debloat & App Manager fullscreen. Added System and User tags, plus Recommended, Advanced, Expert, Unsafe, and Unlisted removal tags and filters.
- Fixed GitHub release detection and APK downloads, and fixed Water Ejector playback and vibration when stopping and restarting.

## v1.1

- Added Font & Typography tab with custom font scale slider and installed font family switching
- Automatic WRITE_SECURE_SETTINGS permission grant via root/Shizuku so font commands always work
- Added 'Open' button to Debloat & App Manager to launch any installed app instantly
- Increased spacing gaps across pages for a spacious and modern UI
- Added setting in Settings to switch between single-line tab bar and classic scrolling tab bar
- Fixed Water Ejector crash issue with robust audio track state and buffer checks
- Set Icons tab bar style and Stable update channel as defaults
- Upgraded software update checker with bulletproof release JSON parsing and semantic version comparison

## v1.0

- Release!!!
- Automated background APK downloading for software updates
- Direct installer prompt integration using FileProvider
- Material You (Dynamic) theme set as default
- Back button navigation fix (prevents exiting app when deep in tabs)
