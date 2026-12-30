# Beta changelog

## v3-beta.6

- Built-in Shizuku asks before granting an app access and shows allowed apps with controls to revoke access.
- Confirmed downgrades use Android’s package installer with the downgrade flag through Shizuku or root.
- Windows Metro and Android Holo use sharper, era-inspired controls and automatically use square corners.
- Automatic uses a green palette outside the Halloween and Christmas seasons.
- Custom accent fills use the selected color. Old accent colors restores the previous tinted style.

- The updater can resolve GitHub through Cloudflare over HTTPS when the device's DNS lookup fails.
- Refresh and Built-in Shizuku sit together at the end of the Home access row and wrap on narrow screens.

- Appearance shows the detected screen corner radius in dp, with separate values when the corners differ.
- Home groups the Shizuku access status and actions with consistent spacing. The row wraps on narrow screens.

## v2.7-beta.5

- Appearance now matches the device's screen corners by default. Turn off **Match device roundness** to return to your theme's corner style or saved manual roundness.

## v2.7-beta.4

- Published the v2.6-based rebuild as a new beta so Toolkit offers it as an update from v2.7-beta.3.

## v2.7-beta.3

- Rebuilt on the stable v2.6 release, including the v2.6 changelog and stable device diagnostics, while carrying forward the v2.7 beta changes.
- Debloat asks Android to keep app data and preferences on the phone. Deleted apps identifies removals made with data retention and reinstalls the package for the same user.
- Animation tier sets the launcher effects tier on compatible Xiaomi MIUI and HyperOS builds that expose `deviceLevelList`. It leaves Android animation durations untouched.

## v2.7-beta.2

- App Manager and App Launcher load real app icons from connected Android phones over ADB.
- The Deleted apps tab lists recoverable packages for the selected phone and Android user. Select one or more apps to restore them.
- Toolkit saves the base APK and split APKs for personal apps before removing them. These backups exclude app data and settings.

## v2.7-beta.1

- Debloat uses the active Android user, attempts every reviewed package, and checks which selected apps are still installed after the batch.
- App Manager adds search by description and loads app icons as rows come into view. Apps on connected phones use a generic icon.
- Added new Toolkit launcher icons and tool icons. Credits now opens with dependencies expanded.
- Window blur settings fall back to Android's global blur preference and show when live blur status is unavailable.

## v2.6-beta.3

- Standardized frosted wallpaper surfaces across page cards, headers, navigation bars, and full-screen app management. They share one downsampled blur texture, while flat themes retain their solid surfaces.
- Added native blur behind dialogs on compatible Android devices and a stronger dim fallback whenever window blur is unavailable.
- Placed Report bug and Request feature side by side at the bottom of Home. Feature requests open a prefilled GitHub issue.

## v2.6-beta.2

- Added automatic hiding for top, bottom, and sidebar navigation. Reveal the bar with its edge menu button; it closes after selecting a page.
- Added left and right sidebar placement, with the right side selected by default. Sidebar supports Single-Line (Fit All), Classic (Scrolling), and the customizable Compact (More menu) layout.
- Reworked navigation placement and fullscreen transitions so the bar expands and contracts smoothly. Returning from Software Update restores the previous Settings scroll position.
- Added a Software Update banner with version information and the selected release's GitHub changelog. Removed stale Continue Update entries for already-installed packages.
- Added a Report bug shortcut at the bottom of Home and View source code under About & Updates.
- The new-version changelog includes both v2.6-beta.2 and v2.6-beta.1.

## v2.6-beta.1

- Added a vertically scrolling Sidebar navigation position with icon and label styles for phones and tablets.
- Added Change icon in Appearance with Aurora, Ocean, Violet, and Terminal adaptive launcher icons, including themed monochrome artwork.
- Added phone shell presets in Terminal for animation tiers, supported Android window blur, dark mode, auto-rotation, adaptive brightness, screen timeout, touch indicators, and pointer location. Presets apply to the selected phone, verify reported values, and restore earlier animation settings if a grouped change fails.
- Split navigation rendering out of the root composable, improved tab accessibility, and fixed current-version notes on the first launch of a beta while preserving channel-specific changelog history.

## v2.4-beta.2

- Read Samsung’s bracketed battery health and usage diagnostics. Kept the vendor usage counter separate from charge cycles.
- Added a direct shortcut to Samsung’s font picker and a Knox font permission status check for supported devices.
- Added six-digit notification pairing for built-in Shizuku. Toolkit discovers this phone’s ports and reports separate pairing, connection, and service startup errors.
- Added an optional connection to an existing authorized local ADB listener and a shortcut to Android’s USB debugging settings.
- Fixed ADB startup on Samsung with separate abstract sockets for root and Shizuku. Pairing checks the local address advertised by Android and recovers from stale pairing attempts.
- Added custom tab icons, frosted headers and navigation, and a soft fade where scrolling content meets the status bar. App Manager uses a blurred wallpaper and dismissal buttons use an accessible X.
- Bundled Android-native ADB, fastboot, Odin4, and libusb for ARM32, x86, and x86-64 alongside ARM64.
- Expanded Android and vendor battery diagnostics. Added a labeled capacity retention estimate where a reference and learned full charge are available.
- Listed installed Galaxy FlipFonts with a shortcut to Samsung’s font picker.
- Added an update menu with file installation, GitHub releases, the downgrade toggle, and an About version page for updater v1.6.
- Added bottom scroll fades, shared Home icons, and a top-right X in the releases dialog. Removed the duplicate App Manager shortcut from Devices.
- Added selectable Galaxy fonts for Toolkit, moved Blue, Navy and Nord to the accent picker, and added Compact navigation ordering and visibility controls.
- Added automatic update checks when opening Software update, a fixed check button, and the creator website under Credits.
- Switched notification pairing to a direct ADB connection and required a new Android pairing dialog after an unsuccessful code.

## v2.4-beta.1

- Added a Shizuku tab for the built-in Shizuku Next service. It can start with wireless debugging, an authorized ADB computer, or root.
- Added an opt-in watchdog and startup after boot for root and wireless sessions.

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

## b1.2

- Updater tab
- Customizable update channels (Beta / Stable) & download sources
- App Debloat & Package Manager with batch uninstallation
- Coroutine & shell performance optimizations
- Speaker Water Ejector using 165Hz sound wave generator & haptics
- Adjustable frequency slider & haptic vibration assist
- Distinct tab icon 💧

## b1.1.2

- Add this screen after every update :3
- Dynamic Material You theme fixes
- Tab Bar styling & position improvements

## b1.1.1

- Dual-SIM IMEI detection & Luhn validation
- Live Google FRP Lock & OEM Unlock status check
- Dedicated IMEI tab with 🪪 icon & Android Easter Egg shortcut

## b1.1

- Shizuku & Root command execution engine
- Samsung odin4 firmware flashing (BL, AP, CP, CSC, USERDATA)
- Split APK installer & local package installation
- Terminal with command history & target device selection

## b1.0

- Make the app
