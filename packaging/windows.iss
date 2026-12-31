#ifndef Binary
  #define Binary "..\target\release\aurora-toolkit-desktop.exe"
#endif
#ifndef Architecture
  #define Architecture "x64compatible"
#endif
#ifndef PackageArch
  #define PackageArch "x86_64"
#endif

[Setup]
AppId={{F8BF2468-E561-4633-9A77-0125D84EFC71}
AppName=Aurora Toolkit Desktop
AppVersion=1.0-beta.1
AppPublisher=Aurora Toolkit
DefaultDirName={localappdata}\Programs\Aurora Toolkit Desktop
DefaultGroupName=Aurora Toolkit Desktop
DisableProgramGroupPage=yes
DisableWelcomePage=no
PrivilegesRequired=lowest
Uninstallable=not IsPortable
CreateUninstallRegKey=not IsPortable
UsePreviousAppDir=no
ArchitecturesAllowed={#Architecture}
WizardStyle=modern
WizardSizePercent=110
WizardImageFile=aurora-wizard.bmp
WizardSmallImageFile=aurora-mark.bmp
OutputDir=..\dist
OutputBaseFilename=aurora-toolkit-desktop-v1.0-beta.1-windows-{#PackageArch}-setup
UninstallDisplayIcon={app}\AuroraToolkitDesktop.exe
SetupIconFile=..\assets\icon.ico
Compression=lzma2
SolidCompression=yes

[Files]
Source: "{#Binary}"; DestDir: "{app}"; DestName: "AuroraToolkitDesktop.exe"; Flags: ignoreversion
Source: "toolkit-portable"; DestDir: "{app}"; Flags: ignoreversion; Check: IsPortable
#ifdef ClassicBinary
Source: "{#ClassicBinary}"; DestDir: "{app}"; DestName: "AuroraToolkitClassic.exe"; Flags: ignoreversion
#endif
#ifdef AdbDir
Source: "{#AdbDir}\adb.exe"; DestDir: "{app}\platform-tools"; Flags: ignoreversion
Source: "{#AdbDir}\fastboot.exe"; DestDir: "{app}\platform-tools"; Flags: ignoreversion
Source: "{#AdbDir}\AdbWinApi.dll"; DestDir: "{app}\platform-tools"; Flags: ignoreversion
Source: "{#AdbDir}\AdbWinUsbApi.dll"; DestDir: "{app}\platform-tools"; Flags: ignoreversion
Source: "{#AdbDir}\NOTICE.txt"; DestDir: "{app}\platform-tools"; Flags: ignoreversion
#endif
#ifdef ScrcpyDir
Source: "{#ScrcpyDir}\*"; DestDir: "{app}\scrcpy"; Flags: ignoreversion recursesubdirs createallsubdirs
#endif

[Tasks]
Name: "desktopicon"; Description: "Add a desktop shortcut"; Flags: unchecked; Check: not IsPortable

[Icons]
Name: "{autoprograms}\Aurora Toolkit Desktop"; Filename: "{app}\AuroraToolkitDesktop.exe"; Check: not IsPortable
Name: "{userdesktop}\Aurora Toolkit Desktop"; Filename: "{app}\AuroraToolkitDesktop.exe"; Tasks: desktopicon; Check: not IsPortable

[Run]
Filename: "{app}\AuroraToolkitDesktop.exe"; Description: "Launch Aurora Toolkit Desktop"; Flags: nowait postinstall skipifsilent

[Messages]
WelcomeLabel1=Welcome to Aurora Toolkit Desktop
WelcomeLabel2=Manage your Android devices with Aurora Toolkit. Choose an installation or a portable copy on the next screen.

[Code]
var
  Mode: TInputOptionWizardPage;

function IsPortable: Boolean;
begin
  Result := Assigned(Mode) and (Mode.SelectedValueIndex = 1);
end;

procedure InitializeWizard;
begin
  Mode := CreateInputOptionPage(wpWelcome, 'Choose setup type',
    'How would you like to use Aurora Toolkit?',
    'Choose an installation for a Start menu shortcut, or choose a portable copy to run from a folder.',
    True, False);
  Mode.Add('Install for this user');
  Mode.Add('Extract a portable copy');
  if ExpandConstant('{param:MODE|INSTALL}') = 'PORTABLE' then
    Mode.SelectedValueIndex := 1
  else
    Mode.SelectedValueIndex := 0;
  if IsPortable and (ExpandConstant('{param:DIR|}') = '') then
    WizardForm.DirEdit.Text := ExpandConstant('{userdocs}\Aurora Toolkit Portable');
end;

function NextButtonClick(CurPageID: Integer): Boolean;
begin
  if CurPageID = Mode.ID then begin
    if IsPortable and (WizardForm.DirEdit.Text = ExpandConstant('{localappdata}\Programs\Aurora Toolkit Desktop')) then
      WizardForm.DirEdit.Text := ExpandConstant('{userdocs}\Aurora Toolkit Portable')
    else if (not IsPortable) and (WizardForm.DirEdit.Text = ExpandConstant('{userdocs}\Aurora Toolkit Portable')) then
      WizardForm.DirEdit.Text := ExpandConstant('{localappdata}\Programs\Aurora Toolkit Desktop');
  end;
  Result := True;
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
  case CurStep of
    ssInstall: Log('Aurora phase copying');
    ssPostInstall: Log('Aurora phase links');
    ssDone: Log('Aurora phase cleanup');
  end;
end;
