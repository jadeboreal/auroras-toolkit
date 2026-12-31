#ifndef Architecture
  #define Architecture "x64compatible"
#endif
#ifndef PackageArch
  #define PackageArch "x86_64"
#endif

[Setup]
AppId={{F8BF2468-E561-4633-9A77-0125D84EFC71}
AppName=Aurora Toolkit Desktop
AppVersion=1.0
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
OutputBaseFilename=aurora-toolkit-desktop-v1.0-windows-{#PackageArch}-setup
UninstallDisplayIcon={app}\{code:Launcher}
SetupIconFile=..\assets\icon.ico
Compression=lzma2

[Files]
Source: "{src}\app\AuroraToolkitDesktop.exe"; DestDir: "{app}"; Flags: external ignoreversion; Check: DesktopSelected
Source: "toolkit-portable"; DestDir: "{app}"; DestName: "toolkit-lite"; Flags: ignoreversion; Check: LiteSelected
Source: "{src}\app\toolkit-portable"; DestDir: "{app}"; Flags: external ignoreversion; Check: IsPortable
Source: "{src}\app\AuroraToolkitClassic.exe"; DestDir: "{app}"; Flags: external ignoreversion; Check: ClassicSelected
Source: "{src}\app\platform-tools\*"; DestDir: "{app}\platform-tools"; Flags: external ignoreversion recursesubdirs; Check: PlatformSelected
Source: "{src}\app\scrcpy\*"; DestDir: "{app}\scrcpy"; Flags: external ignoreversion recursesubdirs; Check: MirrorSelected

[Tasks]
Name: "desktopicon"; Description: "Add a desktop shortcut"; Flags: unchecked; Check: not IsPortable

[Icons]
Name: "{autoprograms}\Aurora Toolkit Desktop"; Filename: "{app}\{code:Launcher}"; Check: not IsPortable
Name: "{userdesktop}\Aurora Toolkit Desktop"; Filename: "{app}\{code:Launcher}"; Tasks: desktopicon; Check: not IsPortable

[Run]
Filename: "{app}\{code:Launcher}"; Description: "Launch Aurora Toolkit Desktop"; Flags: nowait postinstall skipifsilent

[Messages]
WelcomeLabel1=Welcome to Aurora Toolkit Desktop
WelcomeLabel2=Manage your Android devices with Aurora Toolkit. Choose an installation or a portable copy on the next screen.

[Code]
var
  Mode: TInputOptionWizardPage;

function DesktopSelected: Boolean;
begin
  Result := ExpandConstant('{param:DESKTOP|1}') = '1';
end;

function ClassicSelected: Boolean;
begin
  Result := ExpandConstant('{param:CLASSIC|1}') = '1';
  if ExpandConstant('{param:CLASSIC|auto}') = 'auto' then
    Result := FileExists(ExpandConstant('{src}\app\AuroraToolkitClassic.exe'));
end;

function LiteSelected: Boolean;
begin
  Result := ExpandConstant('{param:LITE|0}') = '1';
end;

function PlatformSelected: Boolean;
begin
  Result := (ExpandConstant('{param:PLATFORM|1}') = '1') and
    DirExists(ExpandConstant('{src}\app\platform-tools'));
end;

function MirrorSelected: Boolean;
begin
  Result := (ExpandConstant('{param:MIRROR|1}') = '1') and
    DirExists(ExpandConstant('{src}\app\scrcpy'));
end;

function Launcher(Param: String): String;
begin
  if DesktopSelected then Result := 'AuroraToolkitDesktop.exe'
  else Result := 'AuroraToolkitClassic.exe';
end;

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
