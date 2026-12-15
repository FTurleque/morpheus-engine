#!/usr/bin/env bash
set -euo pipefail

VERSION="${1:-1.1.0}"
BASE_REF="${MORPHEUS_R2_BASE_REF:-origin/main}"
SKIP_PORTABLE="${MORPHEUS_R2_SKIP_PORTABLE:-false}"
SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
. "$SCRIPT_DIR/lib/python.sh"
REPO="$(cd -- "$SCRIPT_DIR/.." && pwd)"
cd "$REPO"
OUTPUT="$REPO/validation-output/r2"
mkdir -p "$OUTPUT"
# A run that is refused must not leave the summary of an earlier run that passed: the summary is the record a
# reader is told to read instead of the output.
rm -f "$OUTPUT/validation-summary.txt"
VALIDATION_SHA="$(git rev-parse HEAD)"

printf '%s\n' "R2 exact-head validation SHA: $VALIDATION_SHA"
if [[ -n "$(git status --porcelain --untracked-files=no)" ]]; then
  echo 'R2 exact-head gate requires no tracked workspace delta before validation' >&2
  git status --short --untracked-files=no >&2
  exit 1
fi

morpheus_python - "$REPO" "$VERSION" <<'PY'
import pathlib
import subprocess
import sys
import xml.etree.ElementTree as ET

root = pathlib.Path(sys.argv[1])
version = sys.argv[2]
namespace = '{http://maven.apache.org/POM/4.0.0}'
declared = [node.text.strip() for node in ET.parse(root / 'pom.xml').getroot().findall(f'{namespace}modules/{namespace}module')
            if node.text and node.text.strip()]
# The root POM plus one per declared module. A literal here counted the reactor of the release that wrote this
# check; the POMs present are those Git lists, never a walk over the tree, which counted every copy of the repository.
expected = 1 + len(declared)
listed = subprocess.run(['git', '-C', str(root), 'ls-files', '-z', '--cached', '--others', '--exclude-standard', '--', '*pom.xml'],
                        capture_output=True, text=True, check=True).stdout.split('\0')
poms = sorted(root / path for path in listed if path and pathlib.PurePosixPath(path).name == 'pom.xml')
if len(poms) != expected:
    raise SystemExit(f'Unexpected Maven reactor POM count: {len(poms)}, expected {expected}')
for pom in poms:
    content = pom.read_text(encoding='utf-8')
    if f'<version>{version}</version>' not in content:
        raise SystemExit(f'MORPHEUS {version} version missing from {pom.relative_to(root)}')
    if '<version>1.0.0</version>' in content:
        raise SystemExit(f'Stale MORPHEUS 1.0.0 version remains in {pom.relative_to(root)}')
print(f'Maven reactor version: PASS ({version} across {expected} POMs)')
PY

MORPHEUS_M27_BASE_REF="$BASE_REF" \
MORPHEUS_M27_SKIP_PORTABLE="$SKIP_PORTABLE" \
  bash "$SCRIPT_DIR/validate-m27.sh" "$VERSION"

UPGRADE_REPORT="$REPO/morpheus-store-sqlite/target/surefire-reports/TEST-com.morpheus.store.sqlite.runtime.ReleasedSchemaUpgradeTest.xml"
[[ -f "$UPGRADE_REPORT" ]] || { echo "R2 upgrade report is missing: $UPGRADE_REPORT" >&2; exit 1; }
RELEASED_LEVELS="$REPO/morpheus-store-sqlite/src/test/resources/released-schema-levels.properties"
[[ -f "$RELEASED_LEVELS" ]] || { echo "R2 released schema levels are missing: $RELEASED_LEVELS" >&2; exit 1; }
morpheus_python - "$UPGRADE_REPORT" "$RELEASED_LEVELS" <<'PY'
import re
import sys
import xml.etree.ElementTree as ET

suite = ET.parse(sys.argv[1]).getroot()
tests = int(suite.attrib.get('tests', 0))
failures = int(suite.attrib.get('failures', 0))
errors = int(suite.attrib.get('errors', 0))
if tests < 1 or failures or errors:
    raise SystemExit(f'R2 upgrade compatibility test failed: tests={tests} failures={failures} errors={errors}')

# One case per distinct level the declaration names, read from the declaration: a level dropped from it, or a
# factory that stopped iterating over it, must not leave the gate green.
levels = set()
with open(sys.argv[2], encoding='utf-8') as declaration:
    for line in declaration:
        line = line.strip()
        if line and not line.startswith(('#', '!')):
            levels.add(int(re.split(r'[=:]', line, maxsplit=1)[1].strip()))
if not levels:
    raise SystemExit('R2 released schema levels declare no level')
expected = list(range(1, len(levels) + 1))
factories = {}
for case in suite.iter('testcase'):
    generated = re.fullmatch(r'(.+\(\))\[(\d+)\]', case.attrib.get('name', ''))
    if generated:
        factories.setdefault(generated.group(1), []).append(int(generated.group(2)))
if not factories:
    raise SystemExit('R2 upgrade compatibility test generated no case per released schema level')
for factory, cases in sorted(factories.items()):
    if sorted(cases) != expected:
        raise SystemExit(f'R2 upgrade compatibility test {factory} ran {len(cases)} cases, expected one per '
                         f'released schema level {sorted(levels)}')
print(f'SQLite upgrade from every released schema level: PASS ({len(levels)} levels x {len(factories)} factories)')
PY

PACKAGED_M25_M26=SKIPPED
if [[ "$SKIP_PORTABLE" != true ]]; then
  LAUNCHER="$REPO/validation-output/m27/dist/.m20-linux/image/morpheus/bin/morpheus"
  [[ -x "$LAUNCHER" ]] || { echo "R2 packaged launcher is missing: $LAUNCHER" >&2; exit 1; }

  JAR_TOOL="${JAVA_HOME:-}/bin/jar"
  if [[ ! -x "$JAR_TOOL" ]]; then JAR_TOOL="$(command -v jar || true)"; fi
  [[ -x "$JAR_TOOL" ]] || { echo 'jar tool is unavailable' >&2; exit 1; }
  SHADED_JAR="$(find "$REPO/morpheus-cli/target" -maxdepth 1 -type f -name 'morpheus-cli-*-all.jar' -print | sort | tail -n 1)"
  [[ -n "$SHADED_JAR" ]] || { echo 'Shaded MORPHEUS CLI JAR not found' >&2; exit 1; }
  "$JAR_TOOL" tf "$SHADED_JAR" > "$OUTPUT/shaded-entries.txt"

  for entry in \
    'com/morpheus/application/policy/PolicyPackService.class' \
    'com/morpheus/application/policy/PolicyEvaluationService.class' \
    'com/morpheus/store/sqlite/adapter/SqlitePolicyPackStore.class' \
    'com/morpheus/cli/command/MorpheusPolicyCli.class' \
    'com/morpheus/mcp/MorpheusPolicyMcpTools.class' \
    'com/morpheus/api/MorpheusPolicyApiService.class' \
    'com/morpheus/api/routes/owncontext/MorpheusPolicyHttpRoutes.class' \
    'db/migration/V015__policy_packs.sql' \
    'com/morpheus/api/remote/MorpheusRemoteHttpServer.class' \
    'com/morpheus/api/remote/MorpheusRemoteIdentityFile.class' \
    'com/morpheus/api/remote/MorpheusRemoteRole.class' \
    'com/morpheus/store/sqlite/runtime/SqliteServerMaintenance.class' \
    'com/morpheus/cli/launch/RemoteApiLaunchOptions.class' \
    'com/morpheus/cli/command/MorpheusServerCli.class'; do
    grep -Fxq "$entry" "$OUTPUT/shaded-entries.txt" || { echo "R2 packaged runtime is missing $entry" >&2; exit 1; }
  done

  HELP="$($LAUNCHER help)"
  [[ "$HELP" == *'Policy packs / governance automation (M25)'* ]] || { echo 'Packaged M25 help surface is missing' >&2; exit 1; }
  [[ "$HELP" == *'Team / remote server (M26, opt-in)'* ]] || { echo 'Packaged M26 help surface is missing' >&2; exit 1; }
  printf '%s\n' 'Packaged M25 policy + M26 remote classes, migration and CLI surfaces: PASS'
  PACKAGED_M25_M26=PASS
fi

grep -Fq "<version>$VERSION</version>" "$REPO/pom.xml" || { echo "Root POM is not $VERSION" >&2; exit 1; }
grep -Fq "[string]\$Version = '$VERSION'" "$REPO/distribution/build-release.ps1" || { echo 'Windows release default version is incoherent' >&2; exit 1; }
grep -Fq 'VERSION="${1:-'"$VERSION"'}"' "$REPO/distribution/build-release.sh" || { echo 'Linux release default version is incoherent' >&2; exit 1; }
printf '%s\n' 'Release script default versions: PASS'

CURRENT_SHA="$(git rev-parse HEAD)"
[[ "$CURRENT_SHA" == "$VALIDATION_SHA" ]] || { echo "HEAD changed during R2 validation: $VALIDATION_SHA -> $CURRENT_SHA" >&2; exit 1; }
if [[ -n "$(git status --porcelain --untracked-files=no)" ]]; then
  echo 'Tracked workspace delta appeared during R2 validation' >&2
  git status --short --untracked-files=no >&2
  exit 1
fi

M27_SUMMARY="$REPO/validation-output/m27/validation-summary.txt"
[[ -f "$M27_SUMMARY" ]] || { echo "Inherited M27 summary missing: $M27_SUMMARY" >&2; exit 1; }
value() { sed -n "s/^$1=//p" "$M27_SUMMARY" | tail -n 1; }

cat > "$OUTPUT/validation-summary.txt" <<EOF
R2 VALIDATION PASS
sha=$VALIDATION_SHA
baseRef=$BASE_REF
version=$VERSION
tests=$(value tests)
architectureTests=$(value architectureTests)
lineCoverage=$(value lineCoverage)
branchCoverage=$(value branchCoverage)
reactorVersion=PASS
sqliteV012ToV015Upgrade=PASS
policyPacks=PASS
remoteServer=PASS
assistedReasoning=PASS
surfaceConvergence=PASS
packagedM25M26=$PACKAGED_M25_M26
sbom=PASS
provenance=PASS
portable=$([[ "$SKIP_PORTABLE" == true ]] && echo false || echo true)
installer=NOT_APPLICABLE
postGateExecutableDelta=NONE
EOF
cat "$OUTPUT/validation-summary.txt"
