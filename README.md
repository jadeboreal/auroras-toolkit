# Aurora Toolkit Desktop

Aurora Toolkit Desktop v1.0 is a Rust app for managing Android devices on Windows and Linux. The sidebar contains the device picker and navigation. Use it to inspect the connected device, browse and transfer files in shared storage, find installed packages, install APKs, and save screenshots.

## Download and run

Get the archive or installer for your system from the [desktop release](https://github.com/jadeboreal/auroras-toolkit/releases/tag/desktop-v1.0). Windows builds target x86, x86-64, and ARM64. Linux builds target x86, x86-64, ARM64, ARMv7, and little-endian PowerPC64.

- On Windows, extract the entire setup ZIP and run `AuroraToolkitInstaller.exe` beside the `resources` folder. Choose a per-user installation or a portable copy. You can also extract the portable ZIP directly.
- On Linux, extract the archive and run `./aurora-toolkit-desktop` for portable use or `./setup-linux.sh` to choose how to install it.
- Settings detects bundled tools beside the app and otherwise uses PATH. Set custom paths for ADB, Fastboot, or scrcpy in Tool locations. Linux also has an Odin4 selector.
- Connect a device with USB debugging enabled and approve the device-side authorization prompt.
- Open **Settings → Updater** to check GitHub for a newer desktop build and download the matching ZIP. Linux uses the system `curl` command for the check.
- Native / system appearance follows the desktop’s light or dark preference. It reads the Windows accent when available, and uses GNOME or KDE appearance information where those desktop settings are available. Aurora, Light, and Dark are also available.

## Build

Use stable Rust and run `cargo build --locked --release` or `cargo test --locked` from this folder. Linux needs OpenGL and either an X11 or Wayland desktop. On Ubuntu, install `libgl1-mesa-dev libxkbcommon-dev libwayland-dev` before building.

To build the Aurora Windows setup ZIP, run `packaging/build-aurora-installer.ps1 -Iscc <path-to-ISCC.exe> -Windres <path-to-target-windres.exe>` with a matching Windows GNU Rust toolchain. Use `-ResourceCompiler <path-to-rc.exe>` for MSVC. The setup ZIP contains the Aurora installer, the Inno Setup engine in `resources`, and the app files in `resources/app`. The script writes the setup and portable ZIPs to `dist`.

Pushes to `desktop-release` build downloadable ZIP artifacts in the Desktop release binaries workflow. To update the GitHub release, run that workflow manually with the publish option selected.

Windows setup offers Full, Lite, Classic and Customized editions. Lite skips Classic and disables blur and animations. Classic installs the original app alone and requires the Windows x64 bundle. Customized lets you select the available apps, platform tools, screen mirroring and visual effects.

For the bundled Windows build, pass `-AdbDir` with the Android SDK platform-tools directory, `-ScrcpyDir` with the official extracted scrcpy release, and `-ClassicBinary` with the packaged Classic Tools executable. Build that executable from `legacy/Toolkit.py` using PyInstaller with `--onefile --windowed --name AuroraToolkitClassic`, including `legacy/resources` as `resources` and `legacy/sources.html` at the bundle root. The Python environment needs PySide6-Essentials.

The main window includes native battery readings, IMEI checksum validation, ROM guide links, ADB sideload, reboot modes, filtered logs, wireless pairing, ADB shell, pointer and pixel checks, and a connection report. The optional Classic Tools companion retains fuller workflows such as external IMEI lookup and Samsung firmware flashing. On Linux, the companion can be built locally and placed beside Toolkit as `AuroraToolkitClassic`. Setup also copies any bundled `platform-tools`, `scrcpy`, and `odin4` directories.
