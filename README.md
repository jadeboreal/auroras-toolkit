# Aurora Toolkit Desktop

Aurora Toolkit Desktop v1.0-beta.1 is a Rust app for managing Android devices on Windows and Linux. The sidebar contains the device picker and navigation. Use it to inspect the connected device, browse and transfer files in shared storage, find installed packages, install APKs, and save screenshots.

## Download and run

Get the archive or installer for your system from the [desktop beta release](https://github.com/jadeboreal/auroras-toolkit/releases/tag/desktop-v1.0-beta.1). Windows builds target x86, x86-64, and ARM64. Linux builds target x86, x86-64, ARM64, ARMv7, and little-endian PowerPC64.

- Windows setup can install a Start menu shortcut for the current user or extract a portable copy. You can also extract the portable ZIP directly.
- On Linux, extract the archive and run `./aurora-toolkit-desktop` for portable use or `./setup-linux.sh` to choose how to install it.
- The app uses [Android Platform Tools](https://developer.android.com/tools/releases/platform-tools). Put `adb` on PATH, put a platform-tools folder alongside the executable, or choose the executable in Settings. On architectures where Google's build is unavailable, use your distribution's Android platform tools package.
- Connect a device with USB debugging enabled and approve the device-side authorization prompt.
- Native / system appearance follows the desktop’s light or dark preference. It reads the Windows accent when available, and uses GNOME or KDE appearance information where those desktop settings are available. Aurora, Light, and Dark are also available.

## Build

Use stable Rust and run `cargo build --locked --release` or `cargo test --locked` from this folder. Linux needs OpenGL and either an X11 or Wayland desktop. On Ubuntu, install `libgl1-mesa-dev libxkbcommon-dev libwayland-dev` before building.

To build the Windows setup, run `packaging/wizard-art.ps1` and compile `packaging/windows.iss` with Inno Setup 6. Its `Binary`, `Architecture`, and `PackageArch` defines allow packaging each Windows target. The desktop beta workflow builds and packages all targets.
