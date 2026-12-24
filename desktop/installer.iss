; i短剧 (iDuanJu) Windows 安装程序
; CI 调用：ISCC.exe installer.iss /DMyOutputDir=<输出目录> /DMyAppVersion=<版本>
; 打包对象：desktop/build/windows/x64/runner/Release/ 下的全部文件（含 iduanju_desktop.exe、idj_core.dll、data/）

#ifndef MyAppVersion
  #define MyAppVersion "1.0.12"
#endif
#ifndef MyOutputDir
  #define MyOutputDir "dist"
#endif

#define MyAppName "i短剧"
#define MyAppExeName "iduanju_desktop.exe"

[Setup]
AppId={{B7C6E1A2-3D4F-4A9B-8C21-6F7E5D3A9B10}
AppName={#MyAppName}
AppVersion={#MyAppVersion}
AppVerName={#MyAppName} {#MyAppVersion}
AppPublisher=iDuanJu
DefaultDirName={autopf}\iDuanJu
DefaultGroupName={#MyAppName}
DisableProgramGroupPage=yes
PrivilegesRequired=admin
OutputDir={#MyOutputDir}
OutputBaseFilename=iDuanJu-Setup
SetupIconFile=windows\runner\resources\app_icon.ico
UninstallDisplayIcon={app}\{#MyAppExeName}
Compression=lzma2
SolidCompression=yes
WizardStyle=modern
ArchitecturesAllowed=x64
ArchitecturesInstallIn64BitMode=x64

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "创建桌面快捷方式(&D)"; GroupDescription: "附加任务:"; Flags: unchecked

[Files]
Source: "build\windows\x64\runner\Release\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"
Name: "{group}\卸载 {#MyAppName}"; Filename: "{uninstallexe}"
Name: "{autodesktop}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"; Tasks: desktopicon

[Run]
Filename: "{app}\{#MyAppExeName}"; Description: "运行 {#MyAppName}"; Flags: nowait postinstall skipifsilent
