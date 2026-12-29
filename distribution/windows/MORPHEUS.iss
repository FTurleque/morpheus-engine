#define MyAppName "MORPHEUS"
#define MyAppPublisher "FTurleque"
#ifndef MyAppVersion
#define MyAppVersion "1.0.0"
#endif
#ifndef SourceDir
#define SourceDir "..\..\dist\.m19-windows\image\morpheus"
#endif
#ifndef OutputDir
#define OutputDir "..\..\dist"
#endif
#ifndef PayloadZip
#define PayloadZip "..\..\dist\morpheus-payload.zip"
#endif
#ifndef UpdateInstallationScript
#define UpdateInstallationScript "update-installation.ps1"
#endif

[Setup]
; A smoke build (-DSmokeMode=1) gets its own stable AppId/name/output filename so it can never be mistaken
; for -- or leave an HKCU uninstall entry identified as -- the real production installer. Production's own
; AppId is completely untouched by this: #ifdef only compiles the smoke branch in when the define is passed.
; Its default directory and its Start menu group are its own too: a smoke run without /DIR or /NOICONS must not aim at the
; installed program, nor replace its shortcut.
#ifdef SmokeMode
AppId={{6BF23F0E-6C9B-4B5A-9E51-8B6D1F0C7E42}
AppName=MORPHEUS Setup Smoke
OutputBaseFilename=MORPHEUS-{#MyAppVersion}-windows-x64-setup-smoke
DefaultDirName={localappdata}\Programs\MORPHEUS Setup Smoke
DefaultGroupName=MORPHEUS Setup Smoke
#else
AppId={{4D0DC052-2FD6-49F5-88F4-E32C9B1EB67A}
AppName={#MyAppName}
OutputBaseFilename=MORPHEUS-{#MyAppVersion}-windows-x64-setup
DefaultDirName={localappdata}\Programs\MORPHEUS
DefaultGroupName=MORPHEUS
#endif
AppVersion={#MyAppVersion}
AppPublisher={#MyAppPublisher}
VersionInfoVersion={#MyAppVersion}
DisableProgramGroupPage=yes
AllowNoIcons=yes
PrivilegesRequired=lowest
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputDir={#OutputDir}
Compression=lzma2
SolidCompression=yes
WizardStyle=modern
SetupLogging=yes
ChangesEnvironment=yes
UninstallDisplayIcon={app}\morpheus.exe
UsePreviousAppDir=yes
UsePreviousTasks=yes
; Compiled in only for a build asked to sign (-DSignBuild=1): the installer and the uninstaller it deploys are signed
; by the tool "morpheus", which build-installer.ps1 defines on the compiler's command line as the signing entry point
; (sign-windows-binary.ps1) and a file placeholder, with no credential. An unsigned build needs no tool at all.
#ifdef SignBuild
SignTool=morpheus
SignedUninstaller=yes
#endif

[Tasks]
Name: "addtopath"; Description: "Ajouter MORPHEUS au PATH utilisateur"; GroupDescription: "Intégration système :"; Flags: unchecked

[Files]
Source: "{#SourceDir}\integration\configure-mcp-clients.ps1"; DestDir: "{tmp}"; Flags: dontcopy
Source: "{#UpdateInstallationScript}"; DestDir: "{tmp}"; Flags: dontcopy
Source: "{#PayloadZip}"; DestDir: "{tmp}"; Flags: dontcopy

[Icons]
Name: "{group}\MORPHEUS"; Filename: "{app}\morpheus.exe"

[UninstallDelete]
; The program payload is activated by PrepareToInstall's transactional engine, not Inno's own [Files] tracking, so
; Inno has nothing to remove without this list: every first-level entry of the payload, then the names the engine
; reserves. Anything else under {app} is not MORPHEUS's program and stays, a database of an older installation included;
; {app} itself goes only when it is empty (Inno tries again once it has removed its own unins000 files).
; build-installer.ps1 refuses a payload entry this list does not name. An entry a later version stops shipping stays here as
; long as a version that can be upgraded from placed it.
Type: files; Name: "{app}\morpheus.exe"
Type: files; Name: "{app}\LICENSE"
Type: files; Name: "{app}\THIRD-PARTY-NOTICES"
Type: filesandordirs; Name: "{app}\app"
Type: filesandordirs; Name: "{app}\runtime"
Type: filesandordirs; Name: "{app}\integration"
Type: files; Name: "{app}\.morpheus-install.json"
Type: files; Name: "{app}\.install-journal.json"
Type: files; Name: "{app}\.install-journal.json.new"
Type: filesandordirs; Name: "{app}\.install-staging"
; What an interrupted upgrade set aside is the previous version and whatever lay beside it: only the program goes.
Type: files; Name: "{app}\.install-rollback\morpheus.exe"
Type: files; Name: "{app}\.install-rollback\LICENSE"
Type: files; Name: "{app}\.install-rollback\THIRD-PARTY-NOTICES"
Type: files; Name: "{app}\.install-rollback\unins000.*"
Type: filesandordirs; Name: "{app}\.install-rollback\app"
Type: filesandordirs; Name: "{app}\.install-rollback\runtime"
Type: filesandordirs; Name: "{app}\.install-rollback\integration"
Type: dirifempty; Name: "{app}\.install-rollback"
Type: dirifempty; Name: "{app}"

[UninstallRun]
; {code:...} calls UninstallParameters (in [Code]) so a smoke build's uninstall also honors
; MORPHEUS_SMOKE_* overrides via BuildSmokeOverrideParameters -- a static Parameters string here would
; silently fall back to the real LocalAppData paths during smoke uninstall regardless of what was overridden
; during install.
Filename: "{sys}\WindowsPowerShell\v1.0\powershell.exe"; Parameters: "{code:UninstallParameters}"; Flags: runhidden waituntilterminated skipifdoesntexist; RunOnceId: "RemoveMorpheusNativeMcpClients"

[Code]
type
  // SYSTEMTIME, as Windows lays it out.
  TUtcTime = record
    Year, Month, DayOfWeek, Day, Hour, Minute, Second, Milliseconds: Word;
  end;

  TClientRow = record
    Id: String;
    DisplayName: String;
    NeedsRepair: Boolean;
    // Given by the manager: false for an outdated entry it cannot update.
    RepairSupported: Boolean;
    RepairCause: String;
    CurrentDataRoot: String;
    CurrentConfigRoot: String;
  end;

  // One of the two persistent roots: what it was proposed from, and the user variable that carries it to the terminal.
  // Written is the value this installer wrote in that variable, '' when it wrote none.
  TPersistentRoot = record
    Kind: String;
    LogName: String;
    Parameter: String;
    Variable: String;
    MemoryKey: String;
    WrittenKey: String;
    FromClientsKey: String;
    Written: String;
    RememberedFromClients: Boolean;
    Proposed: String;
    Source: String;
  end;

var
  SetupTypePage: TInputOptionWizardPage;
  AdvancedRootsPage: TInputDirWizardPage;
  ClientsPage: TWizardPage;
  SummaryPage: TOutputMsgMemoWizardPage;
  ClientRows: array[0..4] of TClientRow;
  ClientCheckBoxes: array[0..4] of TNewCheckBox;
  ClientStatusLabels: array[0..4] of TNewStaticText;
  DetectReportPath: String;
  DetectionHasRun: Boolean;
  Roots: array[0..1] of TPersistentRoot;
  VariablesApplied: Boolean;
  VariableFailure: String;
  // Names of the selected clients, after the configuration: those that carry the requested values, and the others.
  ConfiguredClients: String;
  OutdatedClients: String;
  HiddenClients: String;

const
  ClientCount = 5;

  DataRootIndex = 0;
  ConfigRootIndex = 1;

  FromCommandLine = 'command line';
  FromMemory = 'previous installation';
  FromUserVariable = 'user variable';
  FromClients = 'client registry';
  FromDefault = 'default';

  VariableAbsent = 0;
  VariableWritten = 1;
  VariableKept = 2;
  VariableRemoved = 3;

  // Every read and write of the user environment goes through this key. A smoke build has its own, whatever the variables
  // of the run say: it cannot reach the environment of the machine.
#ifdef SmokeMode
  EnvironmentKey = 'Software\MORPHEUS Setup Smoke\Environment';
#else
  EnvironmentKey = 'Environment';
#endif

function NormalizePathEntry(Value: String): String;
begin
  Result := RemoveBackslashUnlessRoot(Trim(Value));
end;

function PathContainsEntry(PathValue, Entry: String): Boolean;
var
  Haystack: String;
  Needle: String;
begin
  Haystack := ';' + Uppercase(PathValue) + ';';
  Needle := ';' + Uppercase(NormalizePathEntry(Entry)) + ';';
  Result := Pos(Needle, Haystack) > 0;
end;

procedure AddUserPath(Entry: String);
var
  CurrentPath: String;
  NormalizedEntry: String;
begin
  NormalizedEntry := NormalizePathEntry(Entry);
  if not RegQueryStringValue(HKCU, EnvironmentKey, 'Path', CurrentPath) then
    CurrentPath := '';

  if PathContainsEntry(CurrentPath, NormalizedEntry) then
    exit;

  if CurrentPath = '' then
    CurrentPath := NormalizedEntry
  else if Copy(CurrentPath, Length(CurrentPath), 1) = ';' then
    CurrentPath := CurrentPath + NormalizedEntry
  else
    CurrentPath := CurrentPath + ';' + NormalizedEntry;

  if not RegWriteExpandStringValue(HKCU, EnvironmentKey, 'Path', CurrentPath) then
    RaiseException('Impossible de mettre à jour le PATH utilisateur.');
end;

procedure RemoveUserPath(Entry: String);
var
  CurrentPath: String;
  NormalizedEntry: String;
  SearchValue: String;
  SearchEntry: String;
  Position: Integer;
begin
  if not RegQueryStringValue(HKCU, EnvironmentKey, 'Path', CurrentPath) then
    exit;

  NormalizedEntry := NormalizePathEntry(Entry);
  SearchValue := ';' + CurrentPath + ';';
  SearchEntry := ';' + NormalizedEntry + ';';

  Position := Pos(Uppercase(SearchEntry), Uppercase(SearchValue));
  if Position = 0 then
    exit;
  while Position > 0 do
  begin
    Delete(SearchValue, Position, Length(SearchEntry) - 1);
    Position := Pos(Uppercase(SearchEntry), Uppercase(SearchValue));
  end;

  if (Length(SearchValue) > 0) and (SearchValue[1] = ';') then
    Delete(SearchValue, 1, 1);
  if (Length(SearchValue) > 0) and (SearchValue[Length(SearchValue)] = ';') then
    Delete(SearchValue, Length(SearchValue), 1);

  RegWriteExpandStringValue(HKCU, EnvironmentKey, 'Path', SearchValue);
end;

// Standard keeps the current safe defaults (%LOCALAPPDATA%\MORPHEUS\data|config); Advanced exposes the two
// roots that genuinely exist as independent runtime settings (-DataRoot/-ConfigRoot on the integration
// manager) -- never a pseudo-option that has no effect.
function IsAdvancedSetup(): Boolean;
begin
  Result := SetupTypePage.Values[1];
end;

function ExpandEnvironmentStrings(Source, Destination: String; Size: Cardinal): Cardinal;
  external 'ExpandEnvironmentStringsW@kernel32.dll stdcall';

function ExpandVariables(Value: String): String;
var
  Size: Cardinal;
begin
  Result := Value;
  if Pos('%', Value) = 0 then
    exit;
  Size := ExpandEnvironmentStrings(Value, '', 0);
  if Size = 0 then
    exit;
  SetLength(Result, Size);
  Size := ExpandEnvironmentStrings(Value, Result, Size);
  Result := Copy(Result, 1, Size - 1);
end;

function IsAbsoluteDirectory(Directory: String): Boolean;
begin
  Result := ((Copy(Directory, 1, 2) = '\\') and (Length(Directory) > 2)) or
    ((Length(Directory) >= 3) and (Copy(Directory, 2, 2) = ':\') and
     (Pos(Uppercase(Copy(Directory, 1, 1)), 'ABCDEFGHIJKLMNOPQRSTUVWXYZ') > 0));
end;

// The form every reader of a root receives: the clients, the terminal and the memory compare it as text.
function NormalizeRoot(Value: String): String;
begin
  Result := Trim(Value);
  StringChangeEx(Result, '/', '\', True);
  if ((Copy(Result, 1, 4) = '\\?\') or (Copy(Result, 1, 4) = '\\.\')) and (Copy(Result, 6, 2) = ':\') then
    Delete(Result, 1, 4);
  if IsAbsoluteDirectory(Result) then
    Result := RemoveBackslashUnlessRoot(ExpandFileName(Result));
end;

// {localappdata} resolves through the Windows Known Folder API exactly like .NET's
// [Environment]::GetFolderPath, so it cannot be redirected by setting LOCALAPPDATA in the setup's own
// process environment (verified empirically). IsSmokeOverrideActive/GetDataRoot/GetConfigRoot are the only
// place production's own path resolution is touched by the smoke mechanism, and only the smoke-compiled
// binary even contains the branch that reads it.
function IsSmokeOverrideActive(): Boolean;
begin
  Result := False;
#ifdef SmokeMode
  Result := GetEnv('MORPHEUS_SMOKE_MODE') = '1';
#endif
end;

#ifdef SmokeMode
// {localappdata} cannot be redirected, so a smoke run that forgets a location would use the one of the machine: it does not
// start. The clients it may find on the PATH are the business of the script that starts it.
function SmokeRunIsConfined(): Boolean;
begin
  Result := IsSmokeOverrideActive() and
    (GetEnv('MORPHEUS_SMOKE_DEFAULT_DATA_ROOT') <> '') and
    (GetEnv('MORPHEUS_SMOKE_DEFAULT_CONFIG_ROOT') <> '') and
    (GetEnv('MORPHEUS_SMOKE_STATE_PATH') <> '') and
    (GetEnv('MORPHEUS_SMOKE_LOG_PATH') <> '') and
    (GetEnv('MORPHEUS_SMOKE_BACKUP_ROOT') <> '') and
    (GetEnv('MORPHEUS_SMOKE_CLAUDE_DESKTOP_CONFIG_PATH') <> '') and
    (GetEnv('MORPHEUS_SMOKE_COPILOT_JETBRAINS_CONFIG_PATH') <> '') and
    (GetEnv('MORPHEUS_SMOKE_INSTALL_LOG_PATH') <> '');
  if not Result then
    Log('This smoke run is refused: a MORPHEUS_SMOKE_* location is missing.');
end;

function InitializeSetup(): Boolean;
begin
  Result := SmokeRunIsConfined();
end;

function InitializeUninstall(): Boolean;
begin
  Result := SmokeRunIsConfined();
end;
#endif

function DefaultRoot(Index: Integer): String;
begin
#ifdef SmokeMode
  if Index = DataRootIndex then
    Result := GetEnv('MORPHEUS_SMOKE_DEFAULT_DATA_ROOT')
  else
    Result := GetEnv('MORPHEUS_SMOKE_DEFAULT_CONFIG_ROOT');
#else
  if Index = DataRootIndex then
    Result := ExpandConstant('{localappdata}\MORPHEUS\data')
  else
    Result := ExpandConstant('{localappdata}\MORPHEUS\config');
#endif
end;

function GetDataRoot(): String;
begin
#ifdef SmokeMode
  if IsSmokeOverrideActive() and (GetEnv('MORPHEUS_SMOKE_DATA_ROOT') <> '') then
  begin
    Result := GetEnv('MORPHEUS_SMOKE_DATA_ROOT');
    exit;
  end;
#endif
  if IsAdvancedSetup() then
    Result := NormalizeRoot(AdvancedRootsPage.Edits[0].Text)
  else
    Result := DefaultRoot(DataRootIndex);
end;

function GetConfigRoot(): String;
begin
#ifdef SmokeMode
  if IsSmokeOverrideActive() and (GetEnv('MORPHEUS_SMOKE_CONFIG_ROOT') <> '') then
  begin
    Result := GetEnv('MORPHEUS_SMOKE_CONFIG_ROOT');
    exit;
  end;
#endif
  if IsAdvancedSetup() then
    Result := NormalizeRoot(AdvancedRootsPage.Edits[1].Text)
  else
    Result := DefaultRoot(ConfigRootIndex);
end;

function EffectiveRoot(Index: Integer): String;
begin
  if Index = DataRootIndex then
    Result := GetDataRoot()
  else
    Result := GetConfigRoot();
end;

// Where the effective value comes from: a value the user typed over the proposed one is the user's.
function RootSource(Index: Integer): String;
begin
  if CompareText(EffectiveRoot(Index), Roots[Index].Proposed) = 0 then
    Result := Roots[Index].Source
  else
    Result := 'wizard';
end;

// A final backslash would escape the closing quote of the argument.
function AsDirectoryArgument(Directory: String): String;
begin
  Result := AddBackslash(Directory) + '.';
end;

function IsProgramDirectoryOrUnderIt(Root: String): Boolean;
begin
  Result := PathStartsWith(AddBackslash(ExpandFileName(Root)), AddBackslash(ExpandFileName(WizardDirValue())), True);
end;

function UserVariable(Name: String): String;
begin
  if RegQueryStringValue(HKCU, EnvironmentKey, Name, Result) then
    Result := Trim(ExpandVariables(Result))
  else
    Result := '';
end;

// A data directory given alone holds the configuration too: the variable that gave a root is not always its own.
function VariableThatGives(Index: Integer): String;
begin
  Result := Roots[Index].Variable;
  if UserVariable(Result) = '' then
    Result := Roots[DataRootIndex].Variable;
end;

// A refusal says who gave the value: in a silent install the user has seen neither of them.
function DescribeRoot(Index: Integer): String;
begin
  Result := 'Le répertoire de ' + Roots[Index].Kind;
  if EffectiveRoot(Index) <> '' then
    Result := Result + ' ' + EffectiveRoot(Index);
  if RootSource(Index) = FromCommandLine then
    Result := Result + ' (paramètre /' + Roots[Index].Parameter + ')'
  else if RootSource(Index) = FromMemory then
    Result := Result + ' (retenu de l''installation précédente)'
  else if RootSource(Index) = FromUserVariable then
    Result := Result + ' (variable utilisateur ' + VariableThatGives(Index) + ')'
  else if RootSource(Index) = FromClients then
    Result := Result + ' (repris du registre des clients IA)';
end;

// Every root is checked, wherever it comes from: the wizard page only checks what the user types in it.
function DescribeUnusableRoot(): String;
var
  I: Integer;
  Root: String;
begin
  Result := '';
  for I := 0 to 1 do
  begin
    Root := EffectiveRoot(I);
    if Root = '' then
      Result := ' est vide.'
    else if (not IsAbsoluteDirectory(Root)) or (Pos('"', Root) > 0) or (Pos('<', Root) > 0) or (Pos('>', Root) > 0) or
       (Pos('|', Root) > 0) or (Pos('*', Root) > 0) then
      Result := ' n''est pas un chemin absolu.'
    else if not DirExists(AddBackslash(ExtractFileDrive(Root))) then
      Result := ' est sur un lecteur ou un partage introuvable.';
    if Result <> '' then
    begin
      Result := DescribeRoot(I) + Result + ' Donnez un chemin absolu sur un lecteur présent, par exemple D:\donnees.';
      exit;
    end;
  end;
end;

// An upgrade replaces the program directory: a root chosen there would be refused by every later upgrade. The engine
// compares again, on the long paths Pascal Script cannot expand.
function DescribeRootUnderProgramDirectory(): String;
var
  Index: Integer;
begin
  Result := '';
  if IsProgramDirectoryOrUnderIt(GetDataRoot()) then
    Index := DataRootIndex
  else if IsProgramDirectoryOrUnderIt(GetConfigRoot()) then
    Index := ConfigRootIndex
  else
    exit;
  Result := DescribeRoot(Index) + ' est le répertoire du programme ' + WizardDirValue() +
    ' ou se trouve dedans, et chaque mise à jour remplace ce dernier. Choisissez deux répertoires séparés. ' +
    'Si des données s''y trouvent déjà, déplacez-les d''abord ; ne désinstallez pas la version en place, ' +
    'son désinstalleur les effacerait.';
end;

function DescribeRefusedRoot(): String;
begin
  Result := DescribeUnusableRoot();
  if Result = '' then
    Result := DescribeRootUnderProgramDirectory();
end;

// The remaining paths (state/log/backup roots, the two JSON client config files) have no Standard/Advanced
// UI at all -- they only ever come from the manager's own LocalAppData-based defaults in production. Smoke
// mode is the only way to redirect them, and only when explicitly compiled in and explicitly armed via
// MORPHEUS_SMOKE_MODE=1. This single function is called from both RunDetect and ConfigureNativeMcpClients so
// preflight and the manager can never see different values for the same run.
function BuildSmokeOverrideParameters(): String;
begin
  Result := '';
#ifdef SmokeMode
  if not IsSmokeOverrideActive() then
    exit;
  if GetEnv('MORPHEUS_SMOKE_STATE_PATH') <> '' then
    Result := Result + ' -StatePath "' + GetEnv('MORPHEUS_SMOKE_STATE_PATH') + '"';
  if GetEnv('MORPHEUS_SMOKE_LOG_PATH') <> '' then
    Result := Result + ' -LogPath "' + GetEnv('MORPHEUS_SMOKE_LOG_PATH') + '"';
  if GetEnv('MORPHEUS_SMOKE_BACKUP_ROOT') <> '' then
    Result := Result + ' -BackupRoot "' + GetEnv('MORPHEUS_SMOKE_BACKUP_ROOT') + '"';
  if GetEnv('MORPHEUS_SMOKE_CLAUDE_DESKTOP_CONFIG_PATH') <> '' then
    Result := Result + ' -ClaudeDesktopConfigPath "' + GetEnv('MORPHEUS_SMOKE_CLAUDE_DESKTOP_CONFIG_PATH') + '"';
  if GetEnv('MORPHEUS_SMOKE_COPILOT_JETBRAINS_CONFIG_PATH') <> '' then
    Result := Result + ' -CopilotJetBrainsConfigPath "' + GetEnv('MORPHEUS_SMOKE_COPILOT_JETBRAINS_CONFIG_PATH') + '"';
#endif
end;

// Runs the exact same detection code Install/Uninstall use (integration\configure-mcp-clients.ps1
// -Action Detect), extracted ahead of ssInstall since the real {app}\integration copy does not exist yet on
// a first-time install. The wizard and the manager can never diverge on a client's state because there is
// only one implementation of "what state is this client in".
function RunClientReport(Parameters, ReportPath: String): Boolean;
var
  ResultCode: Integer;
  ScriptPath: String;
begin
  ScriptPath := ExpandConstant('{tmp}\configure-mcp-clients.ps1');
  if not FileExists(ScriptPath) then
    ExtractTemporaryFile('configure-mcp-clients.ps1');
  DeleteFile(ReportPath);
  Result := Exec(ExpandConstant('{sys}\WindowsPowerShell\v1.0\powershell.exe'),
    '-NoProfile -ExecutionPolicy Bypass -File "' + ScriptPath + '"' +
    ' -InstallRoot "' + WizardDirValue() + '"' + Parameters +
    ' -Out "' + ReportPath + '"' +
    BuildSmokeOverrideParameters(),
    '', SW_HIDE, ewWaitUntilTerminated, ResultCode) and (ResultCode = 0) and FileExists(ReportPath);
end;

// A root that cannot be given to the script as an argument is refused later, by name: nothing is detected with it.
procedure RunDetect;
begin
  DetectReportPath := '';
  if DescribeUnusableRoot() <> '' then
    exit;
  if RunClientReport(' -Action Detect' +
      ' -DataRoot "' + AsDirectoryArgument(GetDataRoot()) + '"' +
      ' -ConfigRoot "' + AsDirectoryArgument(GetConfigRoot()) + '"' +
      ' -NativeCommandTimeoutSeconds 5', ExpandConstant('{tmp}\morpheus-mcp-detect.ini')) then
    DetectReportPath := ExpandConstant('{tmp}\morpheus-mcp-detect.ini');
end;

// The roots a client has today and those it would receive, for the ones that differ.
function DescribeRootChange(I: Integer; LineBreak: String): String;
begin
  Result := '';
  if CompareText(ClientRows[I].CurrentDataRoot, GetDataRoot()) <> 0 then
    Result := Result + LineBreak + 'données : ' + ClientRows[I].CurrentDataRoot + ' -> ' + GetDataRoot();
  if CompareText(ClientRows[I].CurrentConfigRoot, GetConfigRoot()) <> 0 then
    Result := Result + LineBreak + 'configuration : ' + ClientRows[I].CurrentConfigRoot + ' -> ' + GetConfigRoot();
end;

// An outdated entry the manager cannot update stays as it is: nothing offers to change it.
function KeepsOutdatedEntry(I: Integer): Boolean;
begin
  Result := ClientRows[I].NeedsRepair and not ClientRows[I].RepairSupported;
end;

function RepairChangesRoots(I: Integer): Boolean;
begin
  Result := ClientRows[I].NeedsRepair and ClientRows[I].RepairSupported and (Pos('roots', ClientRows[I].RepairCause) > 0);
end;

function DescribeKeptEntry(I: Integer; LineBreak: String): String;
begin
  Result := 'entrée périmée que l''installeur ne sait pas mettre à jour : ce client la garde';
  if CompareText(ClientRows[I].CurrentDataRoot, GetDataRoot()) <> 0 then
    Result := Result + LineBreak + 'données gardées : ' + ClientRows[I].CurrentDataRoot;
  if CompareText(ClientRows[I].CurrentConfigRoot, GetConfigRoot()) <> 0 then
    Result := Result + LineBreak + 'configuration gardée : ' + ClientRows[I].CurrentConfigRoot;
end;

function DescribeRepair(I: Integer): String;
begin
  if not RepairChangesRoots(I) then
    Result := 'L''emplacement du programme a changé : cette case met ce client à jour.'
  else
  begin
    Result := 'Cette case fait changer ce client de répertoires.';
    if Pos('command', ClientRows[I].RepairCause) > 0 then
      Result := Result + ' L''emplacement du programme a aussi changé.';
    // The directories come first: the end of a long text is what the row cuts.
    Result := Trim(DescribeRootChange(I, #13#10)) + #13#10 + Result;
  end;
end;

// Fail-closed: if detection could not run, every row is disabled and unchecked rather than guessing. Never
// auto-overwrite a Conflict row; only Available/NeedsRepair rows are selectable, and AlreadyManaged is shown
// checked-and-disabled since MORPHEUS already owns it. An outdated entry the manager cannot update is disabled too. A repair
// that moves a client to other roots, hence to another database, waits for the user to tick it; one that only follows the
// program is ticked.
procedure RefreshClientsPage;
var
  I: Integer;
  Section: String;
  Available, AlreadyManaged, NeedsRepair: Boolean;
  Reason: String;
begin
  for I := 0 to ClientCount - 1 do
  begin
    ClientRows[I].NeedsRepair := False;
    if DetectReportPath = '' then
    begin
      ClientCheckBoxes[I].Enabled := False;
      ClientCheckBoxes[I].Checked := False;
      ClientStatusLabels[I].Caption := 'Détection indisponible : ' + ClientRows[I].DisplayName + ' ne sera pas configuré automatiquement.';
      Continue;
    end;

    Section := ClientRows[I].Id;
    Available := GetIniString(Section, 'Available', '0', DetectReportPath) = '1';
    AlreadyManaged := GetIniString(Section, 'AlreadyManaged', '0', DetectReportPath) = '1';
    NeedsRepair := GetIniString(Section, 'NeedsRepair', '0', DetectReportPath) = '1';
    Reason := GetIniString(Section, 'Reason', '', DetectReportPath);
    ClientRows[I].NeedsRepair := NeedsRepair;
    ClientRows[I].RepairSupported := GetIniString(Section, 'RepairSupported', '0', DetectReportPath) = '1';
    ClientRows[I].RepairCause := GetIniString(Section, 'RepairCause', '', DetectReportPath);
    ClientRows[I].CurrentDataRoot := GetIniString(Section, 'CurrentDataRoot', '', DetectReportPath);
    ClientRows[I].CurrentConfigRoot := GetIniString(Section, 'CurrentConfigRoot', '', DetectReportPath);

    if AlreadyManaged then
    begin
      ClientCheckBoxes[I].Enabled := False;
      ClientCheckBoxes[I].Checked := True;
    end
    else if KeepsOutdatedEntry(I) then
    begin
      ClientCheckBoxes[I].Enabled := False;
      ClientCheckBoxes[I].Checked := False;
      Reason := DescribeKeptEntry(I, #13#10);
    end
    else if NeedsRepair then
    begin
      ClientCheckBoxes[I].Enabled := True;
      ClientCheckBoxes[I].Checked := not RepairChangesRoots(I);
      Reason := DescribeRepair(I);
    end
    else if Available then
    begin
      ClientCheckBoxes[I].Enabled := True;
      ClientCheckBoxes[I].Checked := False;
    end
    else
    begin
      // NotDetected or Conflict (a foreign, non-MORPHEUS 'morpheus' entry): never selectable, never touched.
      ClientCheckBoxes[I].Enabled := False;
      ClientCheckBoxes[I].Checked := False;
    end;

    ClientStatusLabels[I].Caption := Reason;
  end;
end;

// A silent/unattended install never renders the custom "Clients IA" page, yet Inno still walks CurPageChanged through it
// (confirmed empirically), so RefreshClientsPage has ticked the rows it ticks for a user who would see them. Nobody does:
// every row is cleared, then /MORPHEUSMCPCLIENTS="id1,id2" (client ids: copilot-jetbrains, claude-desktop, copilot-cli,
// claude-code, codex) selects the clients an unattended deployment names, and only those. It selects a row that detection
// left Enabled or that MORPHEUS already manages, so a Conflict or NotDetected client is never selected this way either.
procedure ApplyCommandLineClientSelection;
var
  Requested: String;
  I: Integer;
begin
  Requested := ',' + ExpandConstant('{param:MORPHEUSMCPCLIENTS|}') + ',';
  for I := 0 to ClientCount - 1 do
    ClientCheckBoxes[I].Checked := (ClientCheckBoxes[I].Enabled or ClientCheckBoxes[I].Checked) and
      (Pos(',' + ClientRows[I].Id + ',', Requested) > 0);
end;

function RootIsCustom(Index: Integer): Boolean;
begin
  Result := CompareText(EffectiveRoot(Index), DefaultRoot(Index)) <> 0;
end;

// A root that only the AI clients carried was never chosen for the terminal. A silent install shows no summary, so it does
// not write the variable of that root, and remembers it: the next silent install does the same.
function RootComesFromClientsOnly(Index: Integer): Boolean;
begin
  Result := WizardSilent() and RootIsCustom(Index) and
    ((RootSource(Index) = FromClients) or
     (Roots[Index].RememberedFromClients and (RootSource(Index) = FromMemory)));
end;

// Both variables go together, or a data directory given alone would move the configuration: one custom root that somebody
// chose is enough to write them, except the one of a root that only the clients carry.
function VariableIsWanted(Index: Integer): Boolean;
var
  I: Integer;
begin
  Result := False;
  for I := 0 to 1 do
    if RootIsCustom(I) and not RootComesFromClientsOnly(I) then
      Result := not RootComesFromClientsOnly(Index);
end;

// The value as text: a variable of the user is compared with what the installer wrote before it is replaced or removed.
function CarriesWrittenValue(Index: Integer): Boolean;
var
  Current: String;
begin
  Result := (Roots[Index].Written <> '') and
    RegQueryStringValue(HKCU, EnvironmentKey, Roots[Index].Variable, Current) and
    (Current = Roots[Index].Written);
end;

function PlanVariable(Index: Integer): Integer;
begin
  if RegValueExists(HKCU, EnvironmentKey, Roots[Index].Variable) then
  begin
    if not CarriesWrittenValue(Index) then
      Result := VariableKept
    else if VariableIsWanted(Index) then
      Result := VariableWritten
    else
      Result := VariableRemoved;
  end
  else if VariableIsWanted(Index) then
    Result := VariableWritten
  else
    Result := VariableAbsent;
end;

// What the variable holds once the plan is applied, or what it does hold once it has been.
function TerminalVariable(Index: Integer): String;
begin
  Result := UserVariable(Roots[Index].Variable);
  if VariablesApplied then
    exit;
  if PlanVariable(Index) = VariableWritten then
    Result := EffectiveRoot(Index)
  else if PlanVariable(Index) = VariableRemoved then
    Result := '';
end;

// The rule of the morpheus command: a data directory given alone holds the configuration too.
function TerminalRoot(Index: Integer): String;
begin
  Result := TerminalVariable(Index);
  if Result <> '' then
    exit;
  if (Index = ConfigRootIndex) and (TerminalVariable(DataRootIndex) <> '') then
    Result := AddBackslash(TerminalVariable(DataRootIndex)) + 'config'
  else
    Result := DefaultRoot(Index);
end;

function DescribeTerminalRoot(Index: Integer): String;
begin
  Result := '  - ' + Roots[Index].Kind + ' : ' + TerminalRoot(Index);
  case PlanVariable(Index) of
    VariableWritten:
      Result := Result + ' (' + Roots[Index].Variable + ' sera écrite dans votre environnement)';
    VariableKept:
      Result := Result + ' (' + Roots[Index].Variable + ', que l''installeur n''a pas écrite, est gardée)';
    VariableRemoved:
      Result := Result + ' (' + Roots[Index].Variable + ' sera retirée de votre environnement)';
  end;
  Result := Result + #13#10;
end;

function DescribeTerminal(): String;
var
  LogsAndBackups: String;
begin
  LogsAndBackups := TerminalVariable(DataRootIndex);
  if LogsAndBackups = '' then
    LogsAndBackups := ExtractFileDir(DefaultRoot(DataRootIndex));
  Result := 'Commandes morpheus des terminaux ouverts ensuite :' + #13#10 +
    DescribeTerminalRoot(DataRootIndex) + DescribeTerminalRoot(ConfigRootIndex) +
    '  - journaux et sauvegardes : répertoires logs et backups de ' + LogsAndBackups +
    ', sauf si MORPHEUS_LOGS_DIR ou MORPHEUS_BACKUPS_DIR en décide autrement' + #13#10;
  if UserVariable('MORPHEUS_DB') <> '' then
    Result := Result + '  - base : ' + UserVariable('MORPHEUS_DB') + ' (MORPHEUS_DB passe avant le répertoire de données)' + #13#10;
  if (CompareText(NormalizeRoot(TerminalRoot(DataRootIndex)), GetDataRoot()) <> 0) or
     (CompareText(NormalizeRoot(TerminalRoot(ConfigRootIndex)), GetConfigRoot()) <> 0) then
    Result := Result + '  Attention : le terminal n''utilise pas les répertoires choisis ci-dessus.' + #13#10;
end;

procedure RefreshSummaryPage;
var
  Summary: String;
  I: Integer;
begin
  Summary := 'Répertoire du programme : ' + WizardDirValue() + #13#10;
  Summary := Summary + 'Répertoire de données : ' + GetDataRoot() + #13#10;
  Summary := Summary + 'Répertoire de configuration : ' + GetConfigRoot() + #13#10;
  if WizardIsTaskSelected('addtopath') then
    Summary := Summary + 'Ajout au PATH utilisateur : oui' + #13#10
  else
    Summary := Summary + 'Ajout au PATH utilisateur : non' + #13#10;

  Summary := Summary + #13#10 + DescribeTerminal();

  Summary := Summary + #13#10 + 'Clients IA :' + #13#10;
  for I := 0 to ClientCount - 1 do
  begin
    if KeepsOutdatedEntry(I) then
      Summary := Summary + '  - ' + ClientRows[I].DisplayName + ' : ' + DescribeKeptEntry(I, #13#10 + '      ') + #13#10
    else if RepairChangesRoots(I) and ClientCheckBoxes[I].Checked then
      Summary := Summary + '  - ' + ClientRows[I].DisplayName + ' : sera configuré et changera de répertoires' +
        DescribeRootChange(I, #13#10 + '      ') + #13#10
    else if RepairChangesRoots(I) then
      Summary := Summary + '  - ' + ClientRows[I].DisplayName + ' : non sélectionné, garde ses répertoires' +
        DescribeRootChange(I, #13#10 + '      ') + #13#10
    else if ClientCheckBoxes[I].Checked then
      Summary := Summary + '  - ' + ClientRows[I].DisplayName + ' : sera configuré' + #13#10
    else if ClientCheckBoxes[I].Enabled then
      Summary := Summary + '  - ' + ClientRows[I].DisplayName + ' : non sélectionné' + #13#10
    else
      Summary := Summary + '  - ' + ClientRows[I].DisplayName + ' : ' + ClientStatusLabels[I].Caption + #13#10;
  end;

  SummaryPage.RichEditViewer.Lines.Text := Summary;
end;

procedure DescribeRoots;
var
  I: Integer;
begin
  Roots[DataRootIndex].Kind := 'données';
  Roots[DataRootIndex].LogName := 'data';
  Roots[DataRootIndex].Parameter := 'MORPHEUSDATADIR';
  Roots[DataRootIndex].Variable := 'MORPHEUS_DATA_DIR';
  Roots[DataRootIndex].MemoryKey := 'DataRoot';
  Roots[DataRootIndex].WrittenKey := 'WrittenDataDir';
  Roots[DataRootIndex].FromClientsKey := 'DataRootFromClients';
  Roots[ConfigRootIndex].Kind := 'configuration';
  Roots[ConfigRootIndex].LogName := 'configuration';
  Roots[ConfigRootIndex].Parameter := 'MORPHEUSCONFIGDIR';
  Roots[ConfigRootIndex].Variable := 'MORPHEUS_CONFIG_DIR';
  Roots[ConfigRootIndex].MemoryKey := 'ConfigRoot';
  Roots[ConfigRootIndex].WrittenKey := 'WrittenConfigDir';
  Roots[ConfigRootIndex].FromClientsKey := 'ConfigRootFromClients';
  for I := 0 to 1 do
  begin
    Roots[I].Written := GetPreviousData(Roots[I].WrittenKey, '');
    Roots[I].RememberedFromClients := GetPreviousData(Roots[I].FromClientsKey, '0') = '1';
  end;
end;

procedure ProposeRoot(Index: Integer; Value, Source: String);
begin
  Roots[Index].Proposed := NormalizeRoot(Value);
  Roots[Index].Source := Source;
end;

// Read once, before the first page: Inno Setup deletes what it remembered before it asks what to remember next. The user
// environment comes before the registry of the clients, or the wizard would propose a database the terminal does not use.
// An empty parameter is not an absent one: '?' cannot be a path, so it says that none was given.
procedure ProposeRoots;
var
  I: Integer;
  Value, ReportPath: String;
begin
  ReportPath := ExpandConstant('{tmp}\morpheus-client-roots.ini');
  for I := 0 to 1 do
  begin
    Value := ExpandConstant('{param:' + Roots[I].Parameter + '|?}');
    if Value <> '?' then
      ProposeRoot(I, Value, FromCommandLine)
    else if GetPreviousData(Roots[I].MemoryKey, '') <> '' then
      ProposeRoot(I, GetPreviousData(Roots[I].MemoryKey, ''), FromMemory)
    else if UserVariable(Roots[I].Variable) <> '' then
      ProposeRoot(I, UserVariable(Roots[I].Variable), FromUserVariable)
    else if (I = ConfigRootIndex) and (UserVariable('MORPHEUS_DATA_DIR') <> '') then
      ProposeRoot(I, AddBackslash(UserVariable('MORPHEUS_DATA_DIR')) + 'config', FromUserVariable)
    else
    begin
      Value := '';
      if FileExists(ReportPath) or RunClientReport(' -Action Roots', ReportPath) then
        Value := GetIniString('Roots', Roots[I].MemoryKey, '', ReportPath);
      if Value <> '' then
        ProposeRoot(I, Value, FromClients)
      else
        ProposeRoot(I, DefaultRoot(I), FromDefault);
    end;
  end;
end;

procedure InitializeWizard;
var
  I: Integer;
  RowTop: Integer;
begin
  ClientRows[0].Id := 'copilot-jetbrains'; ClientRows[0].DisplayName := 'GitHub Copilot — JetBrains / IntelliJ';
  ClientRows[1].Id := 'claude-desktop';    ClientRows[1].DisplayName := 'Claude Desktop';
  ClientRows[2].Id := 'copilot-cli';       ClientRows[2].DisplayName := 'GitHub Copilot CLI';
  ClientRows[3].Id := 'claude-code';       ClientRows[3].DisplayName := 'Claude Code';
  ClientRows[4].Id := 'codex';             ClientRows[4].DisplayName := 'OpenAI Codex';

  SetupTypePage := CreateInputOptionPage(wpWelcome,
    'Type d''installation', 'Choisissez le niveau de configuration',
    'Standard configure MORPHEUS avec des emplacements sûrs par défaut. Avancé permet de personnaliser les répertoires de données et de configuration.',
    True, False);
  SetupTypePage.Add('Standard (recommandé)');
  SetupTypePage.Add('Avancé');
  DescribeRoots;
  ProposeRoots;
  if (CompareText(Roots[DataRootIndex].Proposed, DefaultRoot(DataRootIndex)) <> 0) or
     (CompareText(Roots[ConfigRootIndex].Proposed, DefaultRoot(ConfigRootIndex)) <> 0) then
    SetupTypePage.SelectedValueIndex := 1
  else
    SetupTypePage.SelectedValueIndex := 0;

  AdvancedRootsPage := CreateInputDirPage(wpSelectDir,
    'Emplacements avancés', 'Où MORPHEUS doit-il stocker ses données et sa configuration ?',
    'Ces emplacements sont indépendants du répertoire du programme et sont conservés lors des mises à jour et de la désinstallation.',
    False, '');
  AdvancedRootsPage.Add('Répertoire de données :');
  AdvancedRootsPage.Add('Répertoire de configuration :');
  // Not by Values: assigning it expands the path, so a relative root would become an absolute one and be accepted.
  AdvancedRootsPage.Edits[0].Text := Roots[DataRootIndex].Proposed;
  AdvancedRootsPage.Edits[1].Text := Roots[ConfigRootIndex].Proposed;

  ClientsPage := CreateCustomPage(AdvancedRootsPage.ID,
    'Clients IA', 'Connecter le MCP natif MORPHEUS à vos outils détectés');

  RowTop := 8;
  for I := 0 to ClientCount - 1 do
  begin
    ClientCheckBoxes[I] := TNewCheckBox.Create(ClientsPage);
    ClientCheckBoxes[I].Parent := ClientsPage.Surface;
    ClientCheckBoxes[I].Left := 0;
    ClientCheckBoxes[I].Top := RowTop;
    ClientCheckBoxes[I].Width := ClientsPage.SurfaceWidth;
    ClientCheckBoxes[I].Caption := ClientRows[I].DisplayName;

    ClientStatusLabels[I] := TNewStaticText.Create(ClientsPage);
    ClientStatusLabels[I].Parent := ClientsPage.Surface;
    ClientStatusLabels[I].Left := 20;
    ClientStatusLabels[I].Top := RowTop + 18;
    ClientStatusLabels[I].Width := ClientsPage.SurfaceWidth - 20;
    ClientStatusLabels[I].AutoSize := False;
    ClientStatusLabels[I].WordWrap := True;
    ClientStatusLabels[I].Caption := 'Détection en cours...';
    // A repair names two directories, each before and after.
    ClientStatusLabels[I].Height := 36;

    RowTop := RowTop + 54;
  end;

  SummaryPage := CreateOutputMsgMemoPage(ClientsPage.ID,
    'Résumé', 'Vérifiez la configuration avant l''installation',
    'Ces paramètres seront appliqués. Aucune information sensible n''est affichée.',
    '');
end;

// {localappdata} cannot be redirected by the environment (see IsSmokeOverrideActive): a smoke run that provokes a refusal
// must not write into the install.log of the machine it runs on.
function GetInstallLogPath(): String;
begin
#ifdef SmokeMode
  if IsSmokeOverrideActive() and (GetEnv('MORPHEUS_SMOKE_INSTALL_LOG_PATH') <> '') then
  begin
    Result := GetEnv('MORPHEUS_SMOKE_INSTALL_LOG_PATH');
    exit;
  end;
#endif
  Result := ExpandConstant('{localappdata}\MORPHEUS\install.log');
end;

procedure GetSystemTime(var Time: TUtcTime);
  external 'GetSystemTime@kernel32.dll stdcall';

// The engine logs its own refusals, in UTC; these lines are the installer's.
procedure WriteInstallLog(Text: String);
var
  Lines: TArrayOfString;
  Now: TUtcTime;
begin
  GetSystemTime(Now);
  SetArrayLength(Lines, 1);
  Lines[0] := Format('%.4d-%.2d-%.2dT%.2d:%.2d:%.2dZ', [Now.Year, Now.Month, Now.Day,
    Now.Hour, Now.Minute, Now.Second]) + ' ' + Text;
  if not (ForceDirectories(ExtractFileDir(GetInstallLogPath())) and SaveStringsToUTF8File(GetInstallLogPath(), Lines, True)) then
    Log('Could not write into install.log: ' + Text);
end;

procedure LogRefusal(Reason: String);
begin
  WriteInstallLog('installation refused: ' + Reason);
end;

function InstallReportPath(): String;
begin
  Result := ExpandConstant('{tmp}\morpheus-install-report.ini');
end;

// The engine writes the report: which programs started from {app} are open and which program started them.
function RunUpdateEngine(Parameters: String; var ResultCode: Integer): Boolean;
begin
  DeleteFile(InstallReportPath());
  Result := Exec(ExpandConstant('{sys}\WindowsPowerShell\v1.0\powershell.exe'),
    '-NoProfile -ExecutionPolicy Bypass -File "' + ExpandConstant('{tmp}\update-installation.ps1') + '"' +
    ' -InstallRoot "' + WizardDirValue() + '"' +
    ' -ReportPath "' + InstallReportPath() + '"' + Parameters,
    '', SW_HIDE, ewWaitUntilTerminated, ResultCode) and (ResultCode = 0);
end;

function ReportedProgramCount(): Integer;
begin
  Result := StrToIntDef(GetIniString('Report', 'Programs', '0', InstallReportPath()), 0);
end;

function DescribeReportedPrograms(): String;
var
  I: Integer;
  Section, Launcher: String;
begin
  if GetIniString('Report', 'Listed', '0', InstallReportPath()) <> '1' then
  begin
    Result := 'La liste des programmes lancés depuis MORPHEUS n''a pas pu être lue.';
    exit;
  end;
  if ReportedProgramCount() = 0 then
  begin
    Result := 'Aucun programme lancé depuis MORPHEUS n''est en cause.';
    exit;
  end;
  Result := 'Programmes lancés depuis MORPHEUS :';
  for I := 1 to ReportedProgramCount() do
  begin
    Section := 'Program' + IntToStr(I);
    Launcher := GetIniString(Section, 'Launcher', '', InstallReportPath());
    if Launcher = '' then
      Launcher := 'un programme inconnu';
    Result := Result + #13#10 + '  - ' + GetIniString(Section, 'Name', '', InstallReportPath()) +
      ' (processus : ' + GetIniString(Section, 'Count', '', InstallReportPath()) + '), ouvert par ' + Launcher;
  end;
end;

// Asks what to do with the programs that keep the installed files open. They are closed only when the user picks that
// answer, which is not the default one; the AI client that started them is never closed.
function ResolveOpenPrograms(var CloseAccepted: Boolean): Boolean;
var
  ResultCode: Integer;
begin
  CloseAccepted := False;
  Result := True;
  while RunUpdateEngine(' -SurveyPrograms', ResultCode) and (ReportedProgramCount() > 0) do
  begin
    case TaskDialogMsgBox('MORPHEUS est en cours d''utilisation',
      DescribeReportedPrograms() + #13#10#13#10 +
      'Ces programmes tiennent ouverts les fichiers à remplacer.',
      mbConfirmation,
      MB_YESNOCANCEL, ['&Réessayer'#13#10'Après avoir fermé ces programmes vous-même.',
       '&Fermer ces programmes'#13#10'Seuls les programmes nommés ci-dessus sont fermés ; une réponse en cours est interrompue. ' +
         'Le programme qui les a ouverts reste ouvert ; relancez-le si MORPHEUS n''y répond plus.'], 0) of
      IDYES:
        Continue;
      IDNO:
        begin
          CloseAccepted := True;
          exit;
        end;
    else
      Result := False;
      exit;
    end;
  end;
end;

function DescribeRefusal(ResultCode: Integer): String;
var
  HeldPath, Reason: String;
  Kept: Boolean;
begin
  Kept := GetIniString('Report', 'PreviousVersionKept', '0', InstallReportPath()) = '1';
  Result := 'MORPHEUS n''a pas pu installer ses fichiers de programme (code ' + IntToStr(ResultCode) + ').';
  HeldPath := GetIniString('Report', 'HeldPath', '', InstallReportPath());
  Reason := GetIniString('Report', 'Reason', '', InstallReportPath());
  if HeldPath <> '' then
    Result := Result + #13#10 + 'Tenu ouvert par un programme : ' + HeldPath
  else if Reason <> '' then
    Result := Result + #13#10 + 'Motif : ' + Reason;
  Result := Result + #13#10 + DescribeReportedPrograms() + #13#10;
  if (HeldPath <> '') or (ReportedProgramCount() > 0) then
    Result := Result + 'Fermez les programmes qui utilisent MORPHEUS (client IA, terminal, serveur), puis relancez l''installation.'
  else
    Result := Result + 'Corrigez la cause, puis relancez l''installation.';
  if Kept then
    Result := Result + #13#10 +
      'La version précédente est conservée ; l''installation suivante la rétablit d''abord si besoin.';
  Result := Result + #13#10 + 'Diagnostic : ' + GetInstallLogPath();
end;

function DescribeRootSources(): String;
var
  I: Integer;
begin
  Result := '';
  for I := 0 to 1 do
  begin
    Result := Result + ' ' + Roots[I].LogName + '=' + EffectiveRoot(I) + ' (' + RootSource(I);
    if RootSource(I) = FromCommandLine then
      Result := Result + ' /' + Roots[I].Parameter;
    Result := Result + ')';
  end;
end;

// Where configure-mcp-clients.ps1 keeps its registry when no -StatePath redirects it.
function GetClientRegistryPath(): String;
begin
#ifdef SmokeMode
  if IsSmokeOverrideActive() and (GetEnv('MORPHEUS_SMOKE_STATE_PATH') <> '') then
  begin
    Result := GetEnv('MORPHEUS_SMOKE_STATE_PATH');
    exit;
  end;
#endif
  Result := ExpandConstant('{localappdata}\MORPHEUS\mcp-client-integrations.json');
end;

// Runs before ssInstall: this is the sole mechanism that places MORPHEUS's program files into {app}. [Files]
// intentionally carries no direct DestDir: "{app}" copy of the payload -- the transactional engine (stage,
// verify, activate with a journal, roll back on failure, only then remove obsolete files from the previous
// version) replaces Inno's own unconditional overwrite-in-place copy.
function PrepareToInstall(var NeedsRestart: Boolean): String;
var
  ResultCode: Integer;
  Parameters: String;
  CloseAccepted: Boolean;
begin
  Result := DescribeRefusedRoot();
  NeedsRestart := False;
  if Result <> '' then
  begin
    LogRefusal(Result);
    exit;
  end;

  // This is the fallback that guarantees detection (and therefore the Conflict/NotDetected selectability
  // guard) still runs exactly once before files are activated, in case CurPageChanged never reached the
  // custom "Clients IA" page for any reason (ShouldSkipPage logic changes, an aborted wizard, etc).
  if not DetectionHasRun then
  begin
    RunDetect;
    RefreshClientsPage;
    DetectionHasRun := True;
  end;

  // Deliberately NOT folded into the DetectionHasRun guard above: Inno still walks a silent/unattended
  // install through each wizard page's CurPageChanged internally (confirmed empirically -- it sets
  // DetectionHasRun there without ever rendering the page), so that guard is already closed by the time
  // PrepareToInstall runs. ApplyCommandLineClientSelection is idempotent and must run unconditionally for a
  // silent install regardless of which path already ran detection.
  if WizardSilent() then
    ApplyCommandLineClientSelection;

  if not FileExists(ExpandConstant('{tmp}\update-installation.ps1')) then
    ExtractTemporaryFile('update-installation.ps1');
  if not FileExists(ExpandConstant('{tmp}\morpheus-payload.zip')) then
    ExtractTemporaryFile('morpheus-payload.zip');

  // Nobody can answer in a silent install: the engine then refuses by itself, closes nothing and names the programs.
  CloseAccepted := False;
  if not WizardSilent() then
    if not ResolveOpenPrograms(CloseAccepted) then
    begin
      Result :=
        'Installation annulée : aucun programme n''a été fermé et aucun fichier n''a été modifié.' + #13#10 +
        DescribeReportedPrograms() + #13#10 +
        'La version précédente reste utilisable.';
      exit;
    end;

  Parameters :=
    ' -PayloadZip "' + ExpandConstant('{tmp}\morpheus-payload.zip') + '"' +
    ' -Version "{#MyAppVersion}"' +
    ' -DataRoot "' + AsDirectoryArgument(GetDataRoot()) + '"' +
    ' -ConfigRoot "' + AsDirectoryArgument(GetConfigRoot()) + '"' +
    ' -ClientRegistryPath "' + GetClientRegistryPath() + '"' +
    ' -FailureLogPath "' + GetInstallLogPath() + '"';
  if CloseAccepted then
    Parameters := Parameters + ' -CloseHeldPrograms';

  if not RunUpdateEngine(Parameters, ResultCode) then
  begin
    Result := DescribeRefusal(ResultCode);
    WriteInstallLog('roots of the refused installation:' + DescribeRootSources());
  end;
end;

function ShouldSkipPage(PageID: Integer): Boolean;
begin
  Result := False;
  // Its own check of a directory stops a silent install without a reason: PrepareToInstall refuses there, and says why.
  if PageID = AdvancedRootsPage.ID then
    Result := WizardSilent() or not IsAdvancedSetup();
end;

// Answers on the page where the choice is made. A silent install walks through the pages too, and nobody would close the
// message: PrepareToInstall refuses there.
function NextButtonClick(CurPageID: Integer): Boolean;
var
  Refusal: String;
begin
  Result := True;
  if WizardSilent() then
    exit;
  if (CurPageID = AdvancedRootsPage.ID) or ((CurPageID = wpSelectDir) and not IsAdvancedSetup()) then
  begin
    Refusal := DescribeRefusedRoot();
    if Refusal <> '' then
    begin
      MsgBox(Refusal, mbError, MB_OK);
      Result := False;
    end;
  end;
end;

function NativeMcpClientSelected(): Boolean;
var
  I: Integer;
begin
  Result := False;
  for I := 0 to ClientCount - 1 do
    if ClientCheckBoxes[I].Checked then
    begin
      Result := True;
      exit;
    end;
end;

// What the client carries instead of the requested values, from the reason given by configure-mcp-clients-setup.ps1.
function DescribeClientGap(Reason: String): String;
begin
  if (Pos('command', Reason) > 0) or (Pos('roots', Reason) > 0) then
    Result := 'garde une entrée périmée'
  else if Reason = 'absent' then
    Result := 'n''a pas d''entrée gérée par MORPHEUS'
  else if Reason = 'modified' then
    Result := 'garde une entrée modifiée à la main'
  else
    Result := 'n''a pas pu être vérifié';
end;

// A client that could not be configured never undoes the installation: the finish page and install.log name it. A silent
// install opens no message, which nobody would close.
procedure ConfigureNativeMcpClients;
var
  I: Integer;
  ResultCode: Integer;
  Parameters: String;
  PowerShell: String;
  ReportPath: String;
  Reason: String;
begin
  if not NativeMcpClientSelected() then
    exit;

  ReportPath := ExpandConstant('{tmp}\morpheus-mcp-result.ini');
  DeleteFile(ReportPath);
  PowerShell := ExpandConstant('{sys}\WindowsPowerShell\v1.0\powershell.exe');
  Parameters :=
    '-NoProfile -ExecutionPolicy Bypass -File "' +
    ExpandConstant('{app}\integration\configure-mcp-clients-setup.ps1') +
    '" -InstallRoot "' + ExpandConstant('{app}') + '"' +
    ' -DataRoot "' + AsDirectoryArgument(GetDataRoot()) + '"' +
    ' -ConfigRoot "' + AsDirectoryArgument(GetConfigRoot()) + '"' +
    ' -ResultPath "' + ReportPath + '"' +
    BuildSmokeOverrideParameters();

  if ClientCheckBoxes[0].Checked then Parameters := Parameters + ' -CopilotJetBrains';
  if ClientCheckBoxes[1].Checked then Parameters := Parameters + ' -ClaudeDesktop';
  if ClientCheckBoxes[2].Checked then Parameters := Parameters + ' -CopilotCli';
  if ClientCheckBoxes[3].Checked then Parameters := Parameters + ' -ClaudeCode';
  if ClientCheckBoxes[4].Checked then Parameters := Parameters + ' -Codex';

  if not Exec(PowerShell, Parameters, '', SW_HIDE, ewWaitUntilTerminated, ResultCode) then
    WriteInstallLog('the AI clients could not be configured: PowerShell did not start');
  // The report decides, client by client. One it does not name is not said to be configured.
  for I := 0 to ClientCount - 1 do
    if ClientCheckBoxes[I].Checked then
    begin
      if GetIniString(ClientRows[I].Id, 'Configured', '0', ReportPath) <> '1' then
      begin
        Reason := GetIniString(ClientRows[I].Id, 'Reason', 'unknown', ReportPath);
        if Reason = 'hidden' then
        begin
          HiddenClients := HiddenClients + #13#10 + '  - ' + ClientRows[I].DisplayName;
          WriteInstallLog('client entry accepted, its values cannot be read back: ' + ClientRows[I].Id);
        end
        else
        begin
          OutdatedClients := OutdatedClients + #13#10 + '  - ' + ClientRows[I].DisplayName + ' : ' + DescribeClientGap(Reason);
          WriteInstallLog('client without the requested values: ' + ClientRows[I].Id + ' (' + Reason + ')');
        end;
      end
      else if ClientCheckBoxes[I].Enabled then
      begin
        if ConfiguredClients <> '' then
          ConfiguredClients := ConfiguredClients + ', ';
        ConfiguredClients := ConfiguredClients + ClientRows[I].DisplayName;
      end;
    end;
end;

procedure ApplyVariable(Index: Integer);
var
  Name: String;
begin
  Name := Roots[Index].Variable;
  case PlanVariable(Index) of
    VariableWritten:
      if RegWriteStringValue(HKCU, EnvironmentKey, Name, EffectiveRoot(Index)) then
      begin
        Roots[Index].Written := EffectiveRoot(Index);
        WriteInstallLog('user variable written: ' + Name + '=' + EffectiveRoot(Index));
      end
      else
      begin
        VariableFailure := VariableFailure + ' ' + Name;
        WriteInstallLog('user variable not written, Windows refused it: ' + Name);
      end;
    VariableRemoved:
      if RegDeleteValue(HKCU, EnvironmentKey, Name) then
      begin
        Roots[Index].Written := '';
        WriteInstallLog('user variable removed: ' + Name);
      end
      else
      begin
        VariableFailure := VariableFailure + ' ' + Name;
        WriteInstallLog('user variable not removed, Windows refused it: ' + Name);
      end;
    VariableKept:
      begin
        Roots[Index].Written := '';
        WriteInstallLog('user variable kept, the installer did not write it: ' + Name + '=' + UserVariable(Name));
      end;
  else
    Roots[Index].Written := '';
  end;
end;

// Inno Setup calls this once the program is in place, before ssPostInstall, and never after a refusal. The variables are
// written here so that what is remembered as written is what was written.
procedure RegisterPreviousData(PreviousDataKey: Integer);
var
  I: Integer;
  FromClientsOnly: String;
begin
  for I := 0 to 1 do
    ApplyVariable(I);
  VariablesApplied := True;
  for I := 0 to 1 do
  begin
    SetPreviousData(PreviousDataKey, Roots[I].MemoryKey, EffectiveRoot(I));
    SetPreviousData(PreviousDataKey, Roots[I].WrittenKey, Roots[I].Written);
    FromClientsOnly := '0';
    if RootComesFromClientsOnly(I) then
      FromClientsOnly := '1';
    SetPreviousData(PreviousDataKey, Roots[I].FromClientsKey, FromClientsOnly);
  end;
end;

procedure LogInstalledRoots;
var
  I: Integer;
  Line: String;
begin
  WriteInstallLog('installation roots:' + DescribeRootSources());
  Line := 'terminal roots:';
  for I := 0 to 1 do
    Line := Line + ' ' + Roots[I].LogName + '=' + TerminalRoot(I);
  for I := 0 to 1 do
    if RootComesFromClientsOnly(I) then
      Line := Line + ' (no variable written for ' + Roots[I].LogName + ': only the AI clients carried ' + EffectiveRoot(I) + ')';
  WriteInstallLog(Line);
end;

procedure LogClientsLeftToRepair;
var
  I: Integer;
  Line: String;
begin
  if DetectReportPath = '' then
    WriteInstallLog('the AI clients could not be examined: none was configured');
  for I := 0 to ClientCount - 1 do
    if ClientRows[I].NeedsRepair and not ClientCheckBoxes[I].Checked then
    begin
      Line := 'client left to repair: ' + ClientRows[I].Id + ' (changed: ' + ClientRows[I].RepairCause + ')';
      if CompareText(ClientRows[I].CurrentDataRoot, GetDataRoot()) <> 0 then
        Line := Line + ' data=' + ClientRows[I].CurrentDataRoot;
      if CompareText(ClientRows[I].CurrentConfigRoot, GetConfigRoot()) <> 0 then
        Line := Line + ' configuration=' + ClientRows[I].CurrentConfigRoot;
      if KeepsOutdatedEntry(I) then
        Line := Line + ' (this version cannot update the entry of this client, even named)';
      WriteInstallLog(Line);
    end;
end;

// Windows hands a process its environment when it starts: a terminal opened before this install, or one opened by
// an application that was already running (editor, AI client), keeps the PATH it had. MCP clients likewise read
// their configuration at start-up. The finish page says so, or the user meets "morpheus is not recognized" or an
// absent MCP server with no explanation.
procedure ShowFinishedNotice;
var
  Notice: String;
begin
  Notice := '';
  if WizardIsTaskSelected('addtopath') then
    Notice := Notice + #13#10#13#10 +
      'La commande morpheus est reconnue dans les terminaux ouverts après cette installation. ' +
      'Un terminal déjà ouvert, ou l''application qui l''héberge (éditeur, client IA), garde l''ancien PATH : ' +
      'ouvrez un terminal depuis le menu Démarrer, ou fermez puis relancez cette application.';
  if OutdatedClients <> '' then
    Notice := Notice + #13#10#13#10 +
      'MORPHEUS est installé, mais ces clients IA ne portent pas les valeurs demandées :' + OutdatedClients + #13#10 +
      'La raison et la marche à suivre sont dans %LOCALAPPDATA%\MORPHEUS\mcp-clients.log.';
  if HiddenClients <> '' then
    Notice := Notice + #13#10#13#10 +
      'Ces clients IA ont accepté l''entrée MORPHEUS, mais n''en montrent pas les valeurs : MORPHEUS n''a pas pu les relire.' +
      HiddenClients + #13#10 + 'Fermez-les complètement, relancez-les, puis vérifiez qu''ils proposent le serveur morpheus.';
  if ConfiguredClients <> '' then
    Notice := Notice + #13#10#13#10 +
      'Clients IA configurés : ' + ConfiguredClients + '. Ils chargent le serveur MCP MORPHEUS à leur prochain démarrage : ' +
      'fermez-les complètement, puis relancez-les.';
  if VariableFailure <> '' then
    Notice := Notice + #13#10#13#10 +
      'Windows a refusé de mettre à jour ces variables de votre environnement :' + VariableFailure + '. ' +
      'Les commandes morpheus du terminal utilisent ' + TerminalRoot(DataRootIndex) + '. Diagnostic : ' + GetInstallLogPath();
  if Notice <> '' then
  begin
    WizardForm.FinishedLabel.Caption := WizardForm.FinishedLabel.Caption + Notice;
    WizardForm.FinishedLabel.AdjustHeight;
  end;
end;

procedure CurPageChanged(CurPageID: Integer);
begin
  if CurPageID = ClientsPage.ID then
  begin
    RunDetect;
    RefreshClientsPage;
    DetectionHasRun := True;
  end
  else if CurPageID = SummaryPage.ID then
    RefreshSummaryPage
  else if CurPageID = wpFinished then
    ShowFinishedNotice;
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
  if CurStep = ssPostInstall then
  begin
    if WizardIsTaskSelected('addtopath') then
      AddUserPath(ExpandConstant('{app}'));
    LogInstalledRoots;
    LogClientsLeftToRepair;
    ConfigureNativeMcpClients;
  end;
end;

// Referenced from [UninstallRun] via {code:UninstallParameters}. A static Parameters string in [UninstallRun]
// cannot call BuildSmokeOverrideParameters, so a smoke build's uninstall would otherwise ignore the very
// overrides its install honored and reach for the real LocalAppData paths instead. Inno Setup expands it while it installs:
// the roots are the effective ones of that installation, which the registry of the clients keeps if an entry that stays has them.
function UninstallParameters(Param: String): String;
begin
  Result :=
    '-NoProfile -ExecutionPolicy Bypass -File "' + ExpandConstant('{app}\integration\configure-mcp-clients.ps1') + '"' +
    ' -InstallRoot "' + ExpandConstant('{app}') + '"' +
    ' -Action Uninstall' +
    ' -DataRoot "' + AsDirectoryArgument(GetDataRoot()) + '"' +
    ' -ConfigRoot "' + AsDirectoryArgument(GetConfigRoot()) + '"' +
    BuildSmokeOverrideParameters();
end;

// A variable the user changed, or wrote, is the user's: only the value this installer wrote goes.
procedure RemoveWrittenVariables;
var
  I: Integer;
begin
  DescribeRoots;
  for I := 0 to 1 do
    if CarriesWrittenValue(I) then
    begin
      if RegDeleteValue(HKCU, EnvironmentKey, Roots[I].Variable) then
        WriteInstallLog('user variable removed: ' + Roots[I].Variable)
      else
        WriteInstallLog('user variable not removed, Windows refused it: ' + Roots[I].Variable);
    end
    else if RegValueExists(HKCU, EnvironmentKey, Roots[I].Variable) then
      WriteInstallLog('user variable kept, the installer did not write it: ' + Roots[I].Variable + '=' +
        UserVariable(Roots[I].Variable));
end;

procedure CurUninstallStepChanged(CurUninstallStep: TUninstallStep);
begin
  if CurUninstallStep = usUninstall then
  begin
    RemoveUserPath(ExpandConstant('{app}'));
    RemoveWrittenVariables;
  end;
end;
