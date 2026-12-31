param(
    [Parameter(Mandatory)][string]$Iscc,
    [Parameter(Mandatory, ParameterSetName = 'GNU')][string]$Windres,
    [Parameter(Mandatory, ParameterSetName = 'MSVC')][string]$ResourceCompiler,
    [string]$Cargo = 'cargo',
    [string]$Target,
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
$cargoTarget = if ($env:CARGO_TARGET_DIR) { $env:CARGO_TARGET_DIR } else { "$root/target" }
$targetArgs = @()
if ($Target) {
    $cargoTarget = Join-Path $cargoTarget $Target
    $targetArgs = @('--target', $Target)
}
$name = "aurora-toolkit-desktop-v1.0-beta.3-windows-$PackageArch"

if ($Windres) {
    $env:AURORA_ICON_OBJECT = "$stage/toolkit-icon-$PackageArch.o"
    & $Windres -I "$root/assets" -i "$PSScriptRoot/icon.rc" -o $env:AURORA_ICON_OBJECT -O coff
} else {
    $env:AURORA_ICON_OBJECT = "$stage/toolkit-icon-$PackageArch.res"
    & $ResourceCompiler /nologo /i "$root/assets" /fo $env:AURORA_ICON_OBJECT "$PSScriptRoot/icon.rc"
}
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

& $Cargo build --locked --release --manifest-path "$root/Cargo.toml" @targetArgs --bin aurora-toolkit-desktop --features installer --bin aurora-toolkit-installer
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$package = (New-Item -ItemType Directory (Join-Path $stage ([guid]::NewGuid().ToString('N')))).FullName
$resources = (New-Item -ItemType Directory "$package/resources").FullName
$payload = (New-Item -ItemType Directory "$resources/app").FullName
Copy-Item -LiteralPath "$cargoTarget/release/aurora-toolkit-desktop.exe" -Destination "$payload/AuroraToolkitDesktop.exe"
Copy-Item -LiteralPath "$cargoTarget/release/aurora-toolkit-installer.exe" -Destination "$package/AuroraToolkitInstaller.exe"
Copy-Item -LiteralPath "$PSScriptRoot/toolkit-portable" -Destination $payload
if ($ClassicBinary) {
    Copy-Item -LiteralPath $ClassicBinary -Destination "$payload/AuroraToolkitClassic.exe"
}
if ($AdbDir) {
    $AdbDir = (Resolve-Path -LiteralPath $AdbDir).Path
    $adbTarget = (New-Item -ItemType Directory "$payload/platform-tools").FullName
    foreach ($toolFile in 'adb.exe','fastboot.exe','AdbWinApi.dll','AdbWinUsbApi.dll','NOTICE.txt') {
        Copy-Item -LiteralPath "$AdbDir/$toolFile" -Destination $adbTarget -Force
    }
}
if ($ScrcpyDir) {
    $ScrcpyDir = (Resolve-Path -LiteralPath $ScrcpyDir).Path
    $scrcpyTarget = (New-Item -ItemType Directory "$payload/scrcpy").FullName
    Get-ChildItem -LiteralPath $ScrcpyDir | ForEach-Object {
        Copy-Item -LiteralPath $_.FullName -Destination $scrcpyTarget -Recurse -Force
    }
}

& "$PSScriptRoot/wizard-art.ps1"
& $Iscc '/Qp' "/DArchitecture=$Architecture" "/DPackageArch=$PackageArch" "/O$resources" '/Fsetup-engine' "$PSScriptRoot/windows.iss"
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$setupZip = "$dist/$name-setup.zip"
$portableZip = "$dist/$name-portable.zip"
Compress-Archive -Path "$package/*" -DestinationPath $setupZip -Force
Compress-Archive -Path "$payload/*" -DestinationPath $portableZip -Force
if ((Split-Path -Parent $package) -eq $stage) {
    Remove-Item -LiteralPath $package -Recurse
}
Get-Item -LiteralPath $setupZip,$portableZip | Select-Object Name,Length
