param(
    [Parameter(Mandatory)][string]$Iscc,
    [Parameter(Mandatory)][string]$Windres,
    [string]$Cargo = 'cargo',
    [string]$ClassicBinary,
    [string]$AdbDir,
    [string]$ScrcpyDir,
    [string]$Architecture = 'x64compatible',
    [string]$PackageArch = 'x86_64'
)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot/..").Path
$dist = (New-Item -ItemType Directory -Force "$root/dist").FullName
$stage = (New-Item -ItemType Directory -Force "$dist/staging").FullName
$target = if ($env:CARGO_TARGET_DIR) { $env:CARGO_TARGET_DIR } else { "$root/target" }

$env:AURORA_ICON_OBJECT = "$stage/toolkit-icon.o"
& $Windres -I "$root/assets" -i "$PSScriptRoot/icon.rc" -o $env:AURORA_ICON_OBJECT -O coff
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

& $Cargo build --locked --release --manifest-path "$root/Cargo.toml" --bin aurora-toolkit-desktop
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$app = "$target/release/aurora-toolkit-desktop.exe"
$portable = Join-Path $stage 'Aurora Toolkit Portable'
New-Item -ItemType Directory -Force $portable | Out-Null
Copy-Item -LiteralPath $app -Destination "$portable/AuroraToolkitDesktop.exe" -Force
Copy-Item -LiteralPath "$PSScriptRoot/toolkit-portable" -Destination $portable -Force
$engineDefines = @()
if ($ClassicBinary) {
    $ClassicBinary = (Resolve-Path -LiteralPath $ClassicBinary).Path
    Copy-Item -LiteralPath $ClassicBinary -Destination "$portable/AuroraToolkitClassic.exe" -Force
    $engineDefines += "/DClassicBinary=$ClassicBinary"
}
if ($AdbDir) {
    $AdbDir = (Resolve-Path -LiteralPath $AdbDir).Path
    $adbTarget = (New-Item -ItemType Directory -Force "$portable/platform-tools").FullName
    foreach ($name in 'adb.exe','fastboot.exe','AdbWinApi.dll','AdbWinUsbApi.dll','NOTICE.txt') {
        Copy-Item -LiteralPath "$AdbDir/$name" -Destination $adbTarget -Force
    }
    $engineDefines += "/DAdbDir=$AdbDir"
}
if ($ScrcpyDir) {
    $ScrcpyDir = (Resolve-Path -LiteralPath $ScrcpyDir).Path
    $scrcpyTarget = (New-Item -ItemType Directory -Force "$portable/scrcpy").FullName
    Get-ChildItem -LiteralPath $ScrcpyDir | ForEach-Object {
        Copy-Item -LiteralPath $_.FullName -Destination $scrcpyTarget -Recurse -Force
    }
    $engineDefines += "/DScrcpyDir=$ScrcpyDir"
}

& "$PSScriptRoot/wizard-art.ps1"
& $Iscc '/Qp' "/DBinary=$app" "/DArchitecture=$Architecture" "/DPackageArch=$PackageArch" "/O$stage" '/Faurora-engine' @engineDefines "$PSScriptRoot/windows.iss"
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$env:AURORA_INSTALL_ENGINE = "$stage/aurora-engine.exe"

& $Cargo build --locked --release --manifest-path "$root/Cargo.toml" --features installer --bin aurora-toolkit-installer
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
Copy-Item -LiteralPath "$target/release/aurora-toolkit-installer.exe" -Destination "$dist/AuroraToolkitInstaller.exe" -Force
Compress-Archive -LiteralPath $portable -DestinationPath "$dist/AuroraToolkitPortable.zip" -Force
Get-Item -LiteralPath "$dist/AuroraToolkitInstaller.exe","$dist/AuroraToolkitPortable.zip" | Select-Object Name,Length
