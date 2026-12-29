package com.morpheus.architecture.m28;

import com.morpheus.architecture.CoherenceCheck;
import com.morpheus.architecture.RepositoryRoot;
import com.morpheus.architecture.TextOrder;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@CoherenceCheck
class McpClientIntegrationArchitectureTest {

    /**
     * A dead second pipeline ({@code build-windows-installer.ps1}, WiX/jpackage against the retired M14
     * app-image layout) once coexisted with the official Inno Setup pipeline and could silently produce a
     * different MORPHEUS.exe with different behavior. This is not a "the file happens not to exist today"
     * check: it forbids the mechanism (a second {@code --type exe}/WiX/candle/light invocation anywhere under
     * {@code distribution/}, or more than one file invoking ISCC) from reappearing under any filename.
     */
    @Test
    void exactlyOneWindowsInstallerPipelineExists() throws IOException {
        Path root = RepositoryRoot.locate();
        Path distribution = root.resolve("distribution");
        assertFalse(Files.exists(distribution.resolve("build-windows-installer.ps1")),
                "the retired WiX/jpackage pipeline must not come back under its old name");

        List<Path> scripts;
        try (var files = Files.walk(distribution)) {
            scripts = files.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".ps1")
                            || path.getFileName().toString().endsWith(".sh"))
                    .toList();
        }

        int isccInvocationSites = 0;
        for (Path script : scripts) {
            String content = Files.readString(script);
            assertFalse(content.contains("--type exe"),
                    script + " must not invoke jpackage's own EXE/WiX packaging");
            assertFalse(content.toLowerCase(java.util.Locale.ROOT).contains("candle.exe")
                            || content.toLowerCase(java.util.Locale.ROOT).contains("light.exe")
                            || content.contains("wix.exe"),
                    script + " must not reference WiX tooling");
            if (content.contains("ISCC")) {
                isccInvocationSites++;
                assertTrue(script.getFileName().toString().equals("build-installer.ps1")
                                || script.getFileName().toString().equals("ensure-inno-setup.ps1"),
                        "unexpected ISCC reference outside the official Inno pipeline: " + script);
            }
        }
        assertTrue(isccInvocationSites >= 1, "the official Inno Setup pipeline must still invoke ISCC somewhere");
    }

    @Test
    void integrationManagerIsNativeOptInConservativeAndStateDriven() throws IOException {
        Path root = RepositoryRoot.locate();
        String manager = Files.readString(root.resolve("integration/configure-mcp-clients.ps1"));
        String setupWrapper = Files.readString(root.resolve("integration/configure-mcp-clients-setup.ps1"));

        assertTrue(manager.contains("[switch] $CopilotJetBrains"));
        assertTrue(manager.contains("[switch] $CopilotCli"));
        assertTrue(manager.contains("[switch] $ClaudeCode"));
        assertTrue(manager.contains("[switch] $ClaudeDesktop"));
        assertTrue(manager.contains("[switch] $Codex"));
        assertTrue(manager.contains("Join-Path $InstallRoot 'morpheus.exe'"));
        assertTrue(manager.contains("args = @('mcp', '--stdio')"));
        assertTrue(manager.contains("MORPHEUS_DATA_DIR"));
        assertTrue(manager.contains("MORPHEUS_CONFIG_DIR"));
        assertTrue(manager.contains("mcp-client-integrations.json"));
        assertTrue(manager.contains("backups\\mcp-clients"));
        assertTrue(manager.contains("existing-unmanaged-morpheus-entry"));
        assertTrue(manager.contains("managed-entry-modified"));
        assertTrue(manager.contains("Action -eq 'Install'"));
        assertTrue(manager.contains("Uninstall is state-driven"));
        assertFalse(manager.contains("docker"));

        // taskkill's exit code is ignored, yet a native call writes the global $LASTEXITCODE. validate-m28.ps1 reads
        // it after each script, so an unrestored taskkill that raced an exiting child failed the Windows lane on
        // promotion PR #274 (15/09/2026) after both verifications printed PASS.
        String lifecycle = Files.readString(root.resolve("scripts/verify-windows-setup-lifecycle.ps1"));
        for (String script : List.of(manager, lifecycle)) {
            assertTrue(script.contains("$PreviousExitCode = $global:LASTEXITCODE")
                            && script.contains("finally { $global:LASTEXITCODE = $PreviousExitCode }"),
                    "a process-tree stop that runs taskkill must restore the caller's $LASTEXITCODE");
        }

        assertTrue(setupWrapper.contains("MORPHEUS setup MCP client selection SUCCESS"));
        assertTrue(setupWrapper.contains("One or more selected MORPHEUS MCP client integrations were not configured"));
    }

    /**
     * The lifecycle verification runs the production installer under the production AppId: on a machine where
     * MORPHEUS is installed, it would rewrite and then uninstall the real registration (PKG-AUD-1). It refuses to
     * start when that registration exists, and does so before it starts anything.
     */
    @Test
    void theSetupLifecycleVerificationRefusesToRunOverAnExistingInstallation() throws IOException {
        String lifecycle = Files.readString(RepositoryRoot.locate().resolve("scripts/verify-windows-setup-lifecycle.ps1"));
        int guard = lifecycle.indexOf("if (Test-Path -LiteralPath $UninstallRegistryKey) {");
        int firstStart = lifecycle.indexOf("Start-Process");

        assertTrue(guard > 0, "the lifecycle verification must check for an existing registration");
        assertTrue(firstStart > guard, "the registration must be checked before any process is started");
        assertTrue(lifecycle.contains("{4D0DC052-2FD6-49F5-88F4-E32C9B1EB67A}_is1'"),
                "the default must stay the production registration");
        assertTrue(lifecycle.contains("$RegistryKey = $UninstallRegistryKey"),
                "the key the lifecycle asserts on must be the key it guarded");
    }

    /**
     * The five MCP client checkboxes are no longer static Inno {@code [Tasks]}: they live on a custom wizard
     * page driven by a real preflight ({@code -Action Detect}), so the wizard and the manager can never
     * disagree about a client's state. This pins that the custom page exists, that it is actually populated
     * from the Detect INI report (not a guess), and that the conservative Install/Uninstall contract still
     * holds underneath it.
     */
    @Test
    void installerExposesDetectionDrivenClientPageAndConservativeUninstall() throws IOException {
        Path root = RepositoryRoot.locate();
        String installer = Files.readString(root.resolve("distribution/windows/MORPHEUS.iss"));

        assertTrue(installer.contains("'Clients IA'"));
        assertTrue(installer.contains("TNewCheckBox"));
        assertTrue(installer.contains("-Action Detect"));
        assertTrue(installer.contains("GetIniString"));
        assertTrue(installer.contains("procedure RunDetect"));
        assertTrue(installer.contains("procedure RefreshClientsPage"));
        assertTrue(installer.contains("AlreadyManaged"));
        assertTrue(installer.contains("NeedsRepair"));
        assertTrue(installer.contains("Detection indisponible") || installer.contains("Détection indisponible"));
        assertTrue(installer.contains("SetupTypePage"));
        assertTrue(installer.contains("Standard (recommandé)"));
        assertTrue(installer.contains("AdvancedRootsPage"));
        assertTrue(installer.contains("procedure RefreshSummaryPage"));
        assertTrue(installer.contains("configure-mcp-clients-setup.ps1"));
        assertTrue(installer.contains("configure-mcp-clients.ps1"));
        assertTrue(installer.contains("-Action Uninstall"));
        assertTrue(installer.contains("NativeMcpClientSelected"));
        assertTrue(installer.contains("ConfigureNativeMcpClients"));
        assertFalse(installer.contains("Name: \"mcp_copilot_jetbrains\""));
        assertFalse(installer.contains("mcp_docker"));
    }

    /**
     * Upgrading MORPHEUS must never leave a half-old/half-new install: PrepareToInstall runs the
     * transactional engine (stage the new payload, verify it, activate with a journal, roll back on
     * failure) instead of letting Inno copy {#SourceDir}\* directly into {app}. This pins that the engine is
     * actually wired in, not just present on disk unused.
     */
    @Test
    void installerActivatesThePayloadThroughTheTransactionalUpgradeEngine() throws IOException {
        Path root = RepositoryRoot.locate();
        String installer = Files.readString(root.resolve("distribution/windows/MORPHEUS.iss"));
        String engine = Files.readString(root.resolve("distribution/windows/update-installation.ps1"));
        String builder = Files.readString(root.resolve("distribution/build-installer.ps1"));

        assertTrue(installer.contains("function PrepareToInstall"));
        assertTrue(installer.contains("update-installation.ps1"));
        assertTrue(installer.contains("morpheus-payload.zip"));
        assertFalse(installer.contains("Source: \"{#SourceDir}\\*\""),
                "the app-image must be activated by the transactional engine, not copied directly by [Files]");

        assertTrue(engine.contains("$PayloadZip"));
        assertTrue(engine.contains(".install-staging"));
        assertTrue(engine.contains(".install-rollback"));
        assertTrue(engine.contains(".install-journal.json"));
        assertTrue(engine.contains("Resume-InterruptedTransaction"));
        assertTrue(engine.contains(".morpheus-install.json"));
        assertTrue(engine.contains("ReparsePoint"));

        assertTrue(builder.contains("morpheus-payload.zip"));

        // A silent/unattended install never renders the custom "Clients IA" page, so nothing ever clicks its
        // checkboxes -- confirmed empirically that Inno still walks CurPageChanged through it internally, so
        // detection itself runs either way, but ApplyCommandLineClientSelection must run unconditionally
        // (not folded into the "detection already ran" guard) or a silent install can never select a client
        // at all. /MORPHEUSMCPCLIENTS lets an unattended deployment select a client the same way a human
        // would -- but only among rows detection left Enabled, so a Conflict/NotDetected client is never
        // selected this way either.
        assertTrue(installer.contains("DetectionHasRun"));
        assertTrue(installer.contains("ApplyCommandLineClientSelection"));
        assertTrue(installer.contains("MORPHEUSMCPCLIENTS"));
        assertTrue(installer.contains("WizardSilent()"));
        // /NOICONS only takes effect with AllowNoIcons=yes; without it a silent/CI install of the real
        // Setup.exe leaves a real Start Menu shortcut on the host running the test.
        assertTrue(installer.contains("AllowNoIcons=yes"));
        assertTrue(builder.contains("Compress-Archive"));
        assertTrue(builder.contains("/DPayloadZip="));
        assertTrue(builder.contains("/DUpdateInstallationScript="));
    }

    /**
     * Closing a server an AI client is using interrupts it, so it is always the user's answer: the switch is passed at one
     * place, under the variable that only the "close" answer of the dialog sets, and a silent install never asks.
     */
    @Test
    void theInstallerClosesProgramsOnlyAfterTheUserChoseIt() throws IOException {
        Path root = RepositoryRoot.locate();
        String installer = Files.readString(root.resolve("distribution/windows/MORPHEUS.iss")).replaceAll("\\s+", " ");
        String engine = Files.readString(root.resolve("distribution/windows/update-installation.ps1"));

        assertEquals(1, occurrences(installer, "-CloseHeldPrograms"), "the close switch is passed at one place");
        assertTrue(installer.contains("if CloseAccepted then Parameters := Parameters + ' -CloseHeldPrograms';"),
                "the close switch depends on the answer of the user");
        assertEquals(1, occurrences(installer, "CloseAccepted := True"), "one answer accepts the close");
        assertTrue(installer.contains("IDNO: begin CloseAccepted := True; exit; end;"),
                "the accepting answer is the second one, 'Fermer ces programmes'");
        assertTrue(installer.contains("MB_YESNOCANCEL, ['&Réessayer'#13#10") && installer.contains("'&Fermer ces programmes'#13#10"),
                "the dialog offers to retry, to close and to cancel, in that order");
        assertTrue(installer.contains("if not WizardSilent() then if not ResolveOpenPrograms(CloseAccepted) then"),
                "a silent install asks nothing, hence closes nothing");
        assertEquals(2, occurrences(installer, "ResolveOpenPrograms("), "the dialog has one caller");

        assertTrue(engine.contains("[switch] $CloseHeldPrograms"));
        assertTrue(engine.contains("if (-not $CloseHeldPrograms) { Assert-NoProgramOpen }"),
                "without the switch, an open program refuses the installation before any file is moved");
        assertFalse(engine.contains("CommandLine"), "a command line can carry a secret: the engine does not read it");
    }

    /**
     * An upgrade replaces the program directory, so no persistent root may lie in it. The page answers at once, PrepareToInstall
     * answers for a silent install before anything else runs, and the engine receives the roots to compare the long paths.
     */
    @Test
    void theInstallerRefusesAPersistentRootUnderTheProgramDirectory() throws IOException {
        Path root = RepositoryRoot.locate();
        String installer = Files.readString(root.resolve("distribution/windows/MORPHEUS.iss")).replaceAll("\\s+", " ");
        String engine = Files.readString(root.resolve("distribution/windows/update-installation.ps1"));

        assertTrue(installer.contains("if (CurPageID = AdvancedRootsPage.ID) or ((CurPageID = wpSelectDir) and not IsAdvancedSetup()) then "
                        + "begin Refusal := DescribeRefusedRoot(); if Refusal <> '' then begin MsgBox(Refusal, mbError, MB_OK); "
                        + "Result := False;"),
                "the page where the choice is made says why it is refused and stays open");
        assertTrue(installer.contains("Result := True; if WizardSilent() then exit; if (CurPageID = AdvancedRootsPage.ID)"),
                "a silent install opens no message nobody would close");
        assertTrue(installer.contains("Result := DescribeRefusedRoot(); NeedsRestart := False; "
                        + "if Result <> '' then begin LogRefusal(Result); exit; end;"),
                "PrepareToInstall refuses first, whatever the mode, and says it in install.log");
        assertTrue(installer.contains("function DescribeRefusedRoot(): String; begin Result := DescribeUnusableRoot(); "
                        + "if Result = '' then Result := DescribeRootUnderProgramDirectory(); end;"),
                "both answers include a root under the program directory");
        assertTrue(installer.contains("' est le répertoire du programme ' + WizardDirValue() +"),
                "the refusal names both directories");
        assertTrue(installer.contains("Si des données s''y trouvent déjà, déplacez-les d''abord ; ne désinstallez pas la version en place, ' + "
                        + "'son désinstalleur les effacerait."),
                "the refusal says that the uninstaller in place deletes the data");
        assertTrue(installer.contains("external 'GetSystemTime@kernel32.dll stdcall'") && !installer.contains("GetDateTimeString"),
                "install.log is written in UTC by the engine: a refusal of the installer is too");
        for (String roots : List.of("GetDataRoot()", "GetConfigRoot()")) {
            assertEquals(4, occurrences(installer, "Root \"' + AsDirectoryArgument(" + roots + ") + '\"'"),
                    "a final separator would escape the closing quote of every argument after " + roots);
            assertFalse(installer.contains("Root \"' + " + roots), "a root is passed without AsDirectoryArgument: " + roots);
        }
        assertTrue(installer.contains("AddBackslash(ExpandFileName(Root)), AddBackslash(ExpandFileName(WizardDirValue())), True)"),
                "the comparison ignores the case and does not take a neighbour for a subdirectory");
        assertTrue(installer.contains("' -DataRoot \"' + AsDirectoryArgument(GetDataRoot()) + '\"' + "
                        + "' -ConfigRoot \"' + AsDirectoryArgument(GetConfigRoot()) + '\"' + ' -ClientRegistryPath \"'"),
                "the engine receives the effective roots");

        String where = "update-installation.ps1";
        TextOrder.assertBefore(where, engine, "\nAssert-RootsOutsideProgramDirectory",
                "\nNew-Item -ItemType Directory -Force -Path $InstallRoot", "a refused root creates no program directory");
        TextOrder.assertBefore(where, engine, "\nResume-InterruptedTransaction", "\nAssert-NoPersistentState -Path $InstallRoot",
                "the search for a state follows the settled transaction, which puts it back in place");
        TextOrder.assertBefore(where, engine, "\nAssert-NoPersistentState -Path $InstallRoot", "$Launcher, $Others = @(Get-LiveEntries)",
                "the search for a state precedes the first move");
    }

    /**
     * The next installer proposes the roots of this one. Inno Setup empties what it remembered before it asks for the new
     * values, so they are read before the first page; they are written only once the engine has succeeded.
     */
    @Test
    void theInstallerRemembersTheRootsAndNamesTheSourceOfEach() throws IOException {
        String installer = installerOnOneLine();

        String proposal = between(installer, "procedure ProposeRoots;", "procedure InitializeWizard;");
        assertEquals(List.of("FromCommandLine", "FromMemory", "FromUserVariable", "FromUserVariable", "FromClients", "FromDefault"),
                Pattern.compile("From\\w+(?=\\))").matcher(proposal).results().map(MatchResult::group).toList(),
                "the order of the sources: the environment comes before the clients, or the wizard would propose a database "
                        + "the terminal does not use; it appears twice, a data directory given alone holds the configuration too");

        for (String parameter : List.of("MORPHEUSDATADIR", "MORPHEUSCONFIGDIR")) {
            assertTrue(installer.contains(".Parameter := '" + parameter + "';"), "the installer does not read /" + parameter);
        }
        assertTrue(installer.contains("SetPreviousData(PreviousDataKey, Roots[I].MemoryKey, EffectiveRoot(I)); "
                        + "SetPreviousData(PreviousDataKey, Roots[I].WrittenKey, Roots[I].Written);"),
                "the effective roots and the values written in the environment are remembered together");
        assertFalse(installer.contains("AdvancedRootsPage.Values["),
                "assigning Values expands the path: a relative root would become an absolute one and be accepted");
        assertTrue(installer.contains("AdvancedRootsPage.Edits[0].Text := Roots[DataRootIndex].Proposed; "
                        + "AdvancedRootsPage.Edits[1].Text := Roots[ConfigRootIndex].Proposed;"),
                "the page receives the roots as they were given, and the checks see them so");
        assertTrue(between(installer, "function UninstallParameters(", " end;").contains("' -DataRoot \"' + AsDirectoryArgument(GetDataRoot())"),
                "the uninstaller would write the default roots into the registry of a client it leaves");
        assertEquals(1, occurrences(installer, "ApplyVariable(I);"),
                "the environment changes at one place, which a refused installation never reaches");
        assertTrue(between(installer, "procedure RegisterPreviousData(", " end; procedure ").contains("ApplyVariable(I);"),
                "what is remembered as written is what was written");
        assertTrue(installer.contains("Result := WizardSilent() or not IsAdvancedSetup();"),
                "the wizard page would stop a silent install without a reason in install.log");
        assertTrue(installer.contains("WriteInstallLog('installation roots:' + DescribeRootSources());"),
                "install.log names the source of each root");
    }

    /** A repair of the roots moves a client to another database: only its user decides, on the page or by its name. */
    @Test
    void aClientChangesRootsOnlyWhenItsUserChoseIt() throws IOException {
        String installer = installerOnOneLine();
        String manager = Files.readString(RepositoryRoot.locate().resolve("integration/configure-mcp-clients.ps1"));

        assertTrue(installer.contains("ClientCheckBoxes[I].Enabled := True; ClientCheckBoxes[I].Checked := not RepairChangesRoots(I);"),
                "a repair that changes a root is offered and not ticked; one that follows the program is ticked");
        assertTrue(installer.contains("Result := ClientRows[I].NeedsRepair and ClientRows[I].RepairSupported and (Pos('roots', ClientRows[I].RepairCause) > 0);"),
                "the cause given by the manager decides");
        assertTrue(installer.contains("'données : ' + ClientRows[I].CurrentDataRoot + ' -> ' + GetDataRoot()")
                        && installer.contains("'configuration : ' + ClientRows[I].CurrentConfigRoot + ' -> ' + GetConfigRoot()"),
                "a change of root names the directory of today and the next one");
        assertTrue(between(installer, "function DescribeRepair(", " end; //").contains("DescribeRootChange(I, "),
                "the page of the clients names both directories");
        assertEquals(2, occurrences(between(installer, "procedure RefreshSummaryPage", "procedure DescribeRoots"),
                "DescribeRootChange(I, "), "the summary names both directories, whether the client is ticked or not");
        assertTrue(installer.contains("L''emplacement du programme a changé : cette case met ce client à jour."),
                "a program that only moved is said so");

        assertTrue(installer.contains("for I := 0 to ClientCount - 1 do ClientCheckBoxes[I].Checked := "
                        + "(ClientCheckBoxes[I].Enabled or ClientCheckBoxes[I].Checked) and (Pos(',' + ClientRows[I].Id + ',', Requested) > 0);"),
                "a silent install selects the named clients and no other");
        assertFalse(installer.contains("Requested = ',,'"), "an empty list clears the rows the page ticked");
        assertTrue(installer.contains("'client left to repair: '"), "install.log names the clients nobody named");

        for (String key : List.of("RepairCause", "RepairSupported", "CurrentDataRoot", "CurrentConfigRoot")) {
            assertTrue(manager.contains("Write-IniValue $Builder '" + key + "'") && installer.contains("GetIniString(Section, '" + key + "'"),
                    "the manager writes and the wizard reads " + key);
        }
        assertEquals(1, occurrences(manager, "[System.IO.File]::WriteAllText($Out,"), "the reports have one writer");
        assertTrue(manager.contains("[System.IO.File]::WriteAllText($Out, $Builder.ToString(), [System.Text.Encoding]::Unicode)"),
                "Windows reads neither the first section nor an accent of an INI file in UTF-8");
    }

    /**
     * The manager does not update an outdated entry of a client whose behaviour was not observed. The wizard reads that in the
     * report and offers nothing; a list of client ids in the installer would lie as soon as the manager learns to repair one.
     */
    @Test
    void theInstallerPromisesOnlyTheRepairsTheManagerMakes() throws IOException {
        String installer = installerOnOneLine();
        String manager = Files.readString(RepositoryRoot.locate().resolve("integration/configure-mcp-clients.ps1"));

        assertTrue(installer.contains("Result := ClientRows[I].NeedsRepair and not ClientRows[I].RepairSupported;"),
                "the report of the manager decides");
        assertTrue(installer.contains("else if KeepsOutdatedEntry(I) then begin ClientCheckBoxes[I].Enabled := False; "
                        + "ClientCheckBoxes[I].Checked := False; Reason := DescribeKeptEntry(I, #13#10); end else if NeedsRepair then"),
                "the page offers no repair the manager would not make, and a silent install cannot select it");
        assertTrue(between(installer, "procedure RefreshSummaryPage", "procedure DescribeRoots")
                        .contains("if KeepsOutdatedEntry(I) then Summary := Summary + "), "the summary says that the client keeps its entry");
        assertTrue(installer.contains("this version cannot update the entry of this client, even named"), "install.log says so");
        assertTrue(between(manager, "function Install-CliClient(", "function Uninstall-CliClient(")
                        .contains("reason=outdated-entry-not-updated"), "the manager never leaves an outdated entry without a word");
    }

    /**
     * An outdated entry is replaced only for a client whose behaviour was observed, only when the client holds exactly what the
     * registry says, and the entry read afterwards decides. The scenarios of verify-m28-mcp-client-integration.ps1 run it;
     * they need Windows, this contract does not.
     */
    @Test
    void theManagerRepairsOnlyAnEntryItReadsWholeAndReadsItAgain() throws IOException {
        String manager = Files.readString(RepositoryRoot.locate().resolve("integration/configure-mcp-clients.ps1"))
                .replace("\r\n", "\n");
        String where = "configure-mcp-clients.ps1";
        String install = between(manager, "function Install-CliClient(", "\n}\n");
        String repair = between(manager, "function Repair-CliClient(", "\n}\n");

        assertTrue(manager.contains("function Test-ObservedClient([string] $Id) { return $Id -in @('copilot-cli', 'claude-code') }"),
                "Codex was not observed: its entry is kept");
        assertTrue(install.replaceAll("\\s+", " ").contains("if (Test-ObservedClient $Id) { Repair-CliClient "),
                "an outdated entry of an observed client is repaired");
        TextOrder.assertBefore(where, install, "if (-not (Test-CliEntryCarries $Read (Get-RecordedValues $Managed))) {",
                "Repair-CliClient ", "an entry its user completed is kept before any repair");
        for (String judge : List.of("function Get-CliClientState(", "function Install-CliClient(", "function Uninstall-CliClient(")) {
            assertTrue(between(manager, judge, "\n}\n").contains("Test-CliEntryCarries $Read (Get-RecordedValues "),
                    "one comparison serves the detection, the installation and the uninstallation: " + judge);
        }
        assertFalse(manager.contains(".IndexOf([string]$Entry.command"), "a search for a part of the text takes a completed entry for an intact one");

        TextOrder.assertBefore(where, manager, "\nif ($RegistryUnread) {\n", "\nif ($Action -eq 'Install') {\n",
                "a registry that cannot be read stops the run before anything is written");
        String exact = between(manager, "function Test-ManagedJsonEntryMatches(", "\n}\n");
        assertTrue(exact.contains("Test-PropertyNames $Current @('command', 'args', 'env')")
                        && exact.contains("Test-PropertyNames $Current.env @('MORPHEUS_DATA_DIR', 'MORPHEUS_CONFIG_DIR')"),
                "an entry of a JSON file that holds anything else was completed by its user");

        TextOrder.assertBefore(where, repair, "$Remove = Invoke-NativeCapture", "$Add = Invoke-NativeCapture",
                "a client refuses a second entry of the same name");
        TextOrder.assertBefore(where, repair, "$Add = Invoke-NativeCapture", "if (Test-CliEntryCarries $Read $Requested) {",
                "the entry is read again after the addition");
        TextOrder.assertBefore(where, repair, "if (Test-CliEntryCarries $Read $Requested) {", "Upsert-ManagedEntry ",
                "the registry changes only once the requested entry was read");
        assertTrue(repair.contains("-Arguments $AddPrevious"), "a failed repair writes the previous entry again");
        assertTrue(between(repair, "elseif ($Read.State -eq 'absent') {", "}").contains("Remove-ManagedEntry -Id $Id"),
                "the registry forgets an entry that is no longer there");
    }

    /** Being in the registry is not being current: the setup compares the values, and the finish page repeats its answer. */
    @Test
    void theInstallerNamesTheClientsThatDoNotCarryTheRequestedValues() throws IOException {
        String installer = installerOnOneLine();
        String setup = Files.readString(RepositoryRoot.locate().resolve("integration/configure-mcp-clients-setup.ps1"))
                .replace("\r\n", "\n");
        String gap = between(setup, "function Get-ClientGap(", "\n}\n");

        for (String value : List.of("$RequestedCommand", "$RequestedData", "$RequestedConfig")) {
            assertTrue(gap.contains(".Equals(" + value + ", "), "the setup compares " + value);
        }
        assertTrue(installer.contains("' -ResultPath \"' + ReportPath + '\"'") && setup.contains("$ResultPath, $Report.ToString(), [System.Text.Encoding]::Unicode"),
                "the setup writes and the installer reads one report");
        assertTrue(setup.contains("& $Manager @Parameters -PassThru") && gap.contains("if ($Outcome -notin @('current', 'kept')) { return $Outcome }"),
                "the registry outlives a run: the setup asks what this run found in each client");
        String configuration = between(installer, "procedure ConfigureNativeMcpClients;", "procedure ApplyVariable(");
        assertTrue(configuration.contains("if GetIniString(ClientRows[I].Id, 'Configured', '0', ReportPath) <> '1' then"),
                "a client the report does not name is not configured");
        assertTrue(configuration.contains("WriteInstallLog('client without the requested values: '"), "install.log names it");
        TextOrder.assertBefore("MORPHEUS.iss", configuration, "if Reason = 'hidden' then", "OutdatedClients := ",
                "a client that hides the values of its entry is not said to be outdated");
        assertTrue(configuration.contains("WriteInstallLog('client entry accepted, its values cannot be read back: '"), "install.log says it");
        assertFalse(configuration.contains("MsgBox("), "a silent installation would wait for an answer nobody gives");
        String notice = between(installer, "procedure ShowFinishedNotice;", "procedure CurPageChanged(");
        assertTrue(notice.contains("ces clients IA ne portent pas les valeurs demandées :' + OutdatedClients"), "the finish page names the others");
        assertTrue(notice.contains("'Clients IA configurés : ' + ConfiguredClients"), "the finish page names the configured ones");
        assertTrue(notice.contains("MORPHEUS n''a pas pu les relire.' + HiddenClients"), "the finish page names those it could not read back");
    }

    /** The user environment belongs to the user: a value goes, or changes, only when it is the one the installer wrote. */
    @Test
    void theInstallerRemovesOnlyTheVariablesItWrote() throws IOException {
        String installer = installerOnOneLine();

        assertTrue(installer.contains("Result := (Roots[Index].Written <> '') and "
                        + "RegQueryStringValue(HKCU, EnvironmentKey, Roots[Index].Variable, Current) and (Current = Roots[Index].Written);"),
                "the current value is compared with the written one");
        assertTrue(installer.contains("if RegValueExists(HKCU, EnvironmentKey, Roots[Index].Variable) then begin "
                        + "if not CarriesWrittenValue(Index) then Result := VariableKept"),
                "a present value the installer did not write is kept, whatever the roots");
        assertEquals(2, occurrences(installer, "if VariableIsWanted(Index) then"), "one rule decides, present variable or not");
        assertTrue(between(installer, "function VariableIsWanted(", " end;").contains("if RootIsCustom(I) and not RootComesFromClientsOnly(I) then "
                        + "Result := not RootComesFromClientsOnly(Index);"),
                "the variable of a root that only the clients carry is never written");
        assertEquals(2, occurrences(installer, "RegDeleteValue("), "a variable is removed on a return to the defaults and by the uninstaller");
        assertTrue(installer.contains("VariableRemoved: if RegDeleteValue(HKCU, EnvironmentKey, Name) then"),
                "the installer removes what the plan says");
        assertTrue(installer.contains("if CarriesWrittenValue(I) then begin if RegDeleteValue(HKCU, EnvironmentKey, Roots[I].Variable) then"),
                "the uninstaller compares before it removes");
        assertEquals(1, occurrences(installer, "RegWriteStringValue("), "a variable is written at one place");

        String terminal = between(installer, "function DescribeTerminalRoot(", "procedure RefreshSummaryPage");
        assertTrue(terminal.contains("Commandes morpheus des terminaux ouverts ensuite :"), "the summary says which database the terminal uses");
        assertTrue(terminal.contains("que l''installeur n''a pas écrite, est gardée"), "the summary names a kept variable");
        assertTrue(terminal.contains("journaux et sauvegardes : répertoires logs et backups de "),
                "the summary says that the logs and the backups follow the data directory");
        assertTrue(terminal.contains("Attention : le terminal n''utilise pas les répertoires choisis"),
                "the summary says when the terminal and the clients do not share a database");
        assertTrue(between(installer, "procedure RefreshSummaryPage", "procedure DescribeRoots").contains("DescribeTerminal()"),
                "the summary shows it");
    }

    private static String installerOnOneLine() throws IOException {
        return Files.readString(RepositoryRoot.locate().resolve("distribution/windows/MORPHEUS.iss")).replaceAll("\\s+", " ");
    }

    private static String between(String text, String from, String to) {
        int start = text.indexOf(from);
        assertTrue(start >= 0, "absent: " + from);
        int end = text.indexOf(to, start + from.length());
        assertTrue(end > start, "absent after " + from + ": " + to);
        return text.substring(start, end);
    }

    private static int occurrences(String text, String part) {
        return text.split(Pattern.quote(part), -1).length - 1;
    }

    @Test
    void portableDistributionsContainTheIntegrationLayer() throws IOException {
        Path root = RepositoryRoot.locate();
        String windows = Files.readString(root.resolve("distribution/build-portable.ps1"));
        String linux = Files.readString(root.resolve("distribution/build-portable.sh"));

        assertTrue(windows.contains("$integrationSource = Join-Path $repo 'integration'"));
        assertTrue(windows.contains("Packaged MCP client integration manager: PASS"));
        assertTrue(linux.contains("INTEGRATION_SOURCE=\"$REPO/integration\""));
        assertTrue(linux.contains("Packaged MCP client integration guidance: PASS"));
    }

    @Test
    void windowsValidationDispatcherDoesNotDependOnPowerShellBeingInPath() throws IOException {
        String wrapper = Files.readString(RepositoryRoot.locate().resolve("scripts/validate.cmd"));

        assertTrue(wrapper.contains("%SystemRoot%\\System32\\WindowsPowerShell\\v1.0\\powershell.exe"));
        assertTrue(wrapper.contains("%SystemRoot%\\Sysnative\\WindowsPowerShell\\v1.0\\powershell.exe"));
        assertTrue(wrapper.contains("where pwsh.exe"));
        assertTrue(wrapper.contains("\"%POWERSHELL_EXE%\" -NoLogo -NoProfile"));
        assertTrue(wrapper.contains("scripts\\validate.ps1"));
        assertFalse(wrapper.contains("\npowershell.exe -NoLogo"));
    }

    @Test
    void validationAndUserDocumentationArePartOfTheContract() {
        Path root = RepositoryRoot.locate();
        assertTrue(Files.isRegularFile(root.resolve("scripts/validate.cmd")));
        assertTrue(Files.isRegularFile(root.resolve("scripts/validate.ps1")));
        assertTrue(Files.isRegularFile(root.resolve("scripts/README.md")));
        assertTrue(Files.isRegularFile(root.resolve("scripts/verify-m28-mcp-client-integration.ps1")));
        assertTrue(Files.isRegularFile(root.resolve("scripts/verify-windows-setup-mcp-smoke.ps1")));
        assertTrue(Files.isRegularFile(root.resolve("scripts/validate-m28.ps1")));
        assertTrue(Files.isRegularFile(root.resolve("scripts/validate-m28.sh")));
        assertTrue(Files.isRegularFile(root.resolve("docs/user/MCP_CLIENTS.md")));
        assertTrue(Files.isRegularFile(root.resolve("docs/project/roadmap/M28_EXECUTION.md")));
        assertTrue(Files.isRegularFile(root.resolve("docs/project/validation/VALIDATION_M28.md")));
    }

    /**
     * The real Setup.exe was proven to never select an MCP client during a production run:
     * [Environment]::GetFolderPath and Inno's own {localappdata}/{userappdata}/{group} constants resolve
     * through the Windows Known Folder API and ignore LOCALAPPDATA/APPDATA process overrides. Rather than
     * accept "the real wizard-to-manager path is untested" as a residual risk, a smoke-only build
     * (#ifdef SmokeMode, ISCC /DSmokeMode=1) compiles in a narrow, explicitly-named override mechanism that a
     * production build never contains at all -- not merely disabled at runtime.
     */
    @Test
    void smokeModeLetsTheRealWizardSelectASandboxedClientWithoutTouchingProduction() throws IOException {
        Path root = RepositoryRoot.locate();
        String installer = Files.readString(root.resolve("distribution/windows/MORPHEUS.iss"));
        String builder = Files.readString(root.resolve("distribution/build-installer.ps1"));
        String setupWrapper = Files.readString(root.resolve("integration/configure-mcp-clients-setup.ps1"));
        String smokeTest = Files.readString(root.resolve("scripts/verify-windows-setup-mcp-smoke.ps1"));

        assertTrue(installer.contains("#ifdef SmokeMode"));
        assertTrue(installer.contains("function BuildSmokeOverrideParameters"));
        assertTrue(installer.contains("function UninstallParameters"));
        assertTrue(installer.contains("{code:UninstallParameters}"));
        assertTrue(installer.contains("MORPHEUS_SMOKE_MODE"));
        assertTrue(installer.contains("MORPHEUS_SMOKE_DATA_ROOT"));
        assertTrue(installer.contains("MORPHEUS_SMOKE_CONFIG_ROOT"));
        assertTrue(installer.contains("MORPHEUS_SMOKE_STATE_PATH"));
        assertTrue(installer.contains("MORPHEUS_SMOKE_LOG_PATH"));
        assertTrue(installer.contains("MORPHEUS_SMOKE_BACKUP_ROOT"));
        assertTrue(installer.contains("MORPHEUS_SMOKE_CLAUDE_DESKTOP_CONFIG_PATH"));
        assertTrue(installer.contains("MORPHEUS_SMOKE_COPILOT_JETBRAINS_CONFIG_PATH"));
        assertTrue(installer.contains("MORPHEUS_SMOKE_INSTALL_LOG_PATH"),
                "a smoke run that provokes a refusal must not write into the real install.log");
        assertTrue(installer.contains("MORPHEUS_SMOKE_DEFAULT_DATA_ROOT") && installer.contains("MORPHEUS_SMOKE_DEFAULT_CONFIG_ROOT"),
                "the default roots of a smoke run are not those of the machine");
        String oneLine = installerOnOneLine();
        assertTrue(oneLine.contains("#ifdef SmokeMode EnvironmentKey = 'Software\\MORPHEUS Setup Smoke\\Environment'; "
                        + "#else EnvironmentKey = 'Environment'; #endif"),
                "the user environment of a smoke build is compiled in: no missing variable can lead it to the real one");
        assertEquals(0, occurrences(oneLine, "HKCU, 'Environment'"), "every access to the user environment goes through EnvironmentKey");
        assertEquals(occurrences(oneLine, "(HKCU, "), occurrences(oneLine, "(HKCU, EnvironmentKey, "),
                "the installer writes nothing else in the registry of the user by code");
        assertTrue(oneLine.contains("function InitializeSetup(): Boolean; begin Result := SmokeRunIsConfined(); end; "
                        + "function InitializeUninstall(): Boolean; begin Result := SmokeRunIsConfined(); end; #endif"),
                "a smoke build that misses one location does not start");
        // A smoke build's HKCU uninstall key must never be able to collide with -- or be mistaken for --
        // production's, so a crash mid-test cannot leave a fake install registered as the real product.
        assertTrue(installer.contains("6BF23F0E-6C9B-4B5A-9E51-8B6D1F0C7E42"));
        assertTrue(installer.contains("4D0DC052-2FD6-49F5-88F4-E32C9B1EB67A"),
                "production's own AppId must be untouched by the smoke mechanism");
        assertTrue(installer.contains("MORPHEUS Setup Smoke"));
        assertTrue(installer.contains("setup-smoke"));

        assertTrue(builder.contains("SmokeMode"));
        assertTrue(builder.contains("/DSmokeMode=1"));

        assertTrue(setupWrapper.contains("StatePath"));
        assertTrue(setupWrapper.contains("ClaudeDesktopConfigPath"));
        assertTrue(setupWrapper.contains("CopilotJetBrainsConfigPath"));

        assertTrue(smokeTest.contains("MORPHEUSMCPCLIENTS="),
                "the smoke test must select the client through the real ApplyCommandLineClientSelection path, not bypass it");
        assertTrue(smokeTest.contains("'claude-desktop'"));
        assertTrue(smokeTest.contains("mcpServers.morpheus.command"));
        assertTrue(smokeTest.contains("MORPHEUS_DATA_DIR"));
        assertTrue(smokeTest.contains("MORPHEUS_CONFIG_DIR"));
        assertTrue(smokeTest.contains("foreign"));
        assertTrue(smokeTest.contains("Idempotent"));
        assertTrue(smokeTest.contains("manually modified") || smokeTest.contains("modified managed entry"));
        assertTrue(smokeTest.contains("client without the requested values: "),
                "the smoke test must see a client left outdated named by the installer");
        assertTrue(smokeTest.contains("RealClaudeDesktopConfig"),
                "the smoke test must assert the real machine's Claude Desktop configuration was never touched");
        assertTrue(smokeTest.contains("$env:Path = \"$env:SystemRoot\\System32;$env:SystemRoot\""),
                "the wizard looks the clients up on its PATH: the ones of the machine must not be there");
        assertTrue(smokeTest.contains("$RealMachineBefore = Get-RealMachineState")
                        && smokeTest.contains("Assert-RealMachineUntouched -Before $RealMachineBefore"),
                "the smoke test must compare the user environment and the production registration before and after");
    }
}
