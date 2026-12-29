#!/usr/bin/env bash
set -euo pipefail

VERSION="${1:-1.1.0}"
BASE_REF="${MORPHEUS_M28_BASE_REF:-origin/main}"
SKIP_PORTABLE="${MORPHEUS_M28_SKIP_PORTABLE:-false}"
SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
. "$SCRIPT_DIR/lib/python.sh"
REPO="$(cd -- "$SCRIPT_DIR/.." && pwd)"
cd "$REPO"
OUTPUT="$REPO/validation-output/m28"
mkdir -p "$OUTPUT"
# A run that is refused must not leave the summary of an earlier run that passed: the summary is the record a
# reader is told to read instead of the output.
rm -f "$OUTPUT/validation-summary.txt"
VALIDATION_SHA="$(git rev-parse HEAD)"

printf '%s\n' "M28 exact-head validation SHA: $VALIDATION_SHA"
if [[ -n "$(git status --porcelain --untracked-files=no)" ]]; then
  echo 'M28 exact-head gate requires no tracked workspace delta before validation' >&2
  git status --short --untracked-files=no >&2
  exit 1
fi

MORPHEUS_R2_BASE_REF="$BASE_REF" MORPHEUS_R2_SKIP_PORTABLE=true \
  bash "$SCRIPT_DIR/validate-r2.sh" "$VERSION"

bash -n "$REPO/distribution/build-portable.sh"
bash -n "$SCRIPT_DIR/validate-m28.sh"

morpheus_python - "$REPO" <<'PY'
import pathlib
import re
import sys

root = pathlib.Path(sys.argv[1])
manager = (root / 'integration/configure-mcp-clients.ps1').read_text(encoding='utf-8')
installer = (root / 'distribution/windows/MORPHEUS.iss').read_text(encoding='utf-8')
required_manager = [
    'CopilotJetBrains', 'CopilotCli', 'ClaudeCode', 'ClaudeDesktop', 'Codex',
    "args = @('mcp', '--stdio')", 'MORPHEUS_DATA_DIR', 'MORPHEUS_CONFIG_DIR',
    'existing-unmanaged-morpheus-entry', 'managed-entry-modified', 'Uninstall is state-driven'
]
for token in required_manager:
    if token not in manager:
        raise SystemExit(f'M28 manager contract token is missing: {token}')
if 'docker' in manager.lower():
    raise SystemExit('M28 native MCP client manager must not require Docker')
required_installer = [
    'function PrepareToInstall', 'update-installation.ps1', 'morpheus-payload.zip',
    "'Clients IA'", 'TNewCheckBox', '-Action Detect', 'GetIniString',
    'procedure RunDetect', 'procedure RefreshClientsPage', 'AlreadyManaged', 'NeedsRepair',
    'SetupTypePage', 'AdvancedRootsPage', 'procedure RefreshSummaryPage',
    '[UninstallDelete]', 'Type: files; Name: "{app}\\morpheus.exe"', 'Type: files; Name: "{app}\\LICENSE"',
    'Type: files; Name: "{app}\\THIRD-PARTY-NOTICES"', 'Type: filesandordirs; Name: "{app}\\app"',
    'Type: filesandordirs; Name: "{app}\\runtime"', 'Type: filesandordirs; Name: "{app}\\integration"',
    'Type: dirifempty; Name: "{app}"', 'DescribeRootUnderProgramDirectory',
    'DetectionHasRun', 'ApplyCommandLineClientSelection', 'MORPHEUSMCPCLIENTS', 'WizardSilent()',
    'AllowNoIcons=yes',
    '#ifdef SmokeMode', 'function BuildSmokeOverrideParameters', 'function UninstallParameters',
    '{code:UninstallParameters}', 'MORPHEUS_SMOKE_MODE', 'MORPHEUS_SMOKE_DATA_ROOT',
    'MORPHEUS_SMOKE_CONFIG_ROOT', 'MORPHEUS_SMOKE_STATE_PATH', 'MORPHEUS_SMOKE_LOG_PATH',
    'MORPHEUS_SMOKE_BACKUP_ROOT', 'MORPHEUS_SMOKE_CLAUDE_DESKTOP_CONFIG_PATH',
    'MORPHEUS_SMOKE_COPILOT_JETBRAINS_CONFIG_PATH',
    '6BF23F0E-6C9B-4B5A-9E51-8B6D1F0C7E42', '4D0DC052-2FD6-49F5-88F4-E32C9B1EB67A',
    'MORPHEUS Setup Smoke', 'setup-smoke',
]
for token in required_installer:
    if token not in installer:
        raise SystemExit(f'M28 installer contract token is missing: {token}')
if 'Source: "{#SourceDir}\\*"' in installer:
    raise SystemExit('M28 installer must not copy the app-image directly via [Files]; PrepareToInstall must activate it')
for task in ('mcp_copilot_jetbrains', 'mcp_docker'):
    if task in installer:
        raise SystemExit(f'M28 installer must not reintroduce the retired static task: {task}')

builder = (root / 'distribution/build-installer.ps1').read_text(encoding='utf-8')
for token in ('SmokeMode', '/DSmokeMode=1'):
    if token not in builder:
        raise SystemExit(f'M28 installer builder is missing the smoke-mode switch: {token}')

if re.search(r'(?im)^\s*Type:\s*filesandordirs;\s*Name:\s*"\{app\}[\\*]*"', installer):
    raise SystemExit('M28 uninstaller must not delete the program directory whole: it can hold the only copy of a state')
engine = (root / 'distribution/windows/update-installation.ps1').read_text(encoding='utf-8')
required_engine = [
    '$PayloadZip', '.install-staging', '.install-rollback', '.install-journal.json',
    'Resume-InterruptedTransaction', '.morpheus-install.json', 'ReparsePoint',
]
for token in required_engine:
    if token not in engine:
        raise SystemExit(f'M28 transactional upgrade engine token is missing: {token}')

for path in (
    'integration/configure-mcp-clients.ps1',
    'integration/configure-mcp-clients-setup.ps1',
    'integration/README.md',
    'distribution/windows/update-installation.ps1',
    'scripts/verify-m28-mcp-client-integration.ps1',
    'scripts/verify-windows-transactional-upgrade.ps1',
    'scripts/verify-windows-setup-lifecycle.ps1',
    'scripts/verify-windows-setup-mcp-smoke.ps1',
    'docs/user/MCP_CLIENTS.md',
    'docs/project/roadmap/M28_EXECUTION.md',
    'docs/project/validation/VALIDATION_M28.md'):
    if not (root / path).is_file():
        raise SystemExit(f'M28 required file is missing: {path}')
print('M28 static integration contract: PASS')
PY

PORTABLE=false
if [[ "$SKIP_PORTABLE" != true ]]; then
  bash "$REPO/distribution/build-portable.sh" "$VERSION" 'validation-output/m28/dist'
  PACKAGED="$REPO/validation-output/m28/dist/.m20-linux/image/morpheus/integration"
  [[ -f "$PACKAGED/configure-mcp-clients.ps1" ]] || { echo 'Packaged manager is missing' >&2; exit 1; }
  [[ -f "$PACKAGED/configure-mcp-clients-setup.ps1" ]] || { echo 'Packaged setup wrapper is missing' >&2; exit 1; }
  [[ -f "$PACKAGED/README.md" ]] || { echo 'Packaged integration README is missing' >&2; exit 1; }
  printf '%s\n' 'M28 Linux portable integration payload: PASS'
  PORTABLE=true
fi

CURRENT_SHA="$(git rev-parse HEAD)"
[[ "$CURRENT_SHA" == "$VALIDATION_SHA" ]] || { echo "HEAD changed during M28 validation: $VALIDATION_SHA -> $CURRENT_SHA" >&2; exit 1; }
if [[ -n "$(git status --porcelain --untracked-files=no)" ]]; then
  echo 'Tracked workspace delta appeared during M28 validation' >&2
  git status --short --untracked-files=no >&2
  exit 1
fi

R2_SUMMARY="$REPO/validation-output/r2/validation-summary.txt"
[[ -f "$R2_SUMMARY" ]] || { echo "Inherited R2 summary missing: $R2_SUMMARY" >&2; exit 1; }
value() { sed -n "s/^$1=//p" "$R2_SUMMARY" | tail -n 1; }

cat > "$OUTPUT/validation-summary.txt" <<EOF
M28 VALIDATION PASS
sha=$VALIDATION_SHA
baseRef=$BASE_REF
version=$VERSION
tests=$(value tests)
architectureTests=$(value architectureTests)
lineCoverage=$(value lineCoverage)
branchCoverage=$(value branchCoverage)
mcpClientManager=STATIC_PASS
clients=5
jsonMerge=WINDOWS_ONLY
cliRegistration=WINDOWS_ONLY
idempotency=WINDOWS_ONLY
foreignEntryPreservation=WINDOWS_ONLY
modifiedEntryPreservation=WINDOWS_ONLY
stateDrivenUninstall=WINDOWS_ONLY
invalidJsonProtection=WINDOWS_ONLY
portable=$PORTABLE
installer=NOT_APPLICABLE
dockerRequired=false
postGateExecutableDelta=NONE
EOF
cat "$OUTPUT/validation-summary.txt"
