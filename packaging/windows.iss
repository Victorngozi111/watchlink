[Setup]
AppId=WatchLinkCommunity
AppName=WatchLink
AppVersion=1.8.0
SetupIconFile=..\desktop\watchlink.ico
AppPublisher=VVentures
AppPublisherURL=https://github.com/Victorngozi111/watchlink
DefaultDirName={localappdata}\Programs\WatchLink
PrivilegesRequired=lowest
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
DisableProgramGroupPage=yes
DisableWelcomePage=no
OutputDir=..\dist
OutputBaseFilename=WatchLink-Windows-x64
Compression=lzma2/fast
SolidCompression=yes
UninstallDisplayIcon={app}\WatchLink.exe
WizardStyle=modern
[Files]
Source: "..\dist\windows\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs
[Icons]
Name: "{autoprograms}\WatchLink"; Filename: "{app}\WatchLink.exe"; IconFilename: "{app}\resources\app\watchlink.ico"
Name: "{autodesktop}\WatchLink"; Filename: "{app}\WatchLink.exe"; IconFilename: "{app}\resources\app\watchlink.ico"; Tasks: desktopicon
[Tasks]
Name: "desktopicon"; Description: "Create a desktop shortcut"; Flags: unchecked
[Run]
Filename: "{app}\WatchLink.exe"; Description: "Open WatchLink"; Flags: nowait postinstall skipifsilent
