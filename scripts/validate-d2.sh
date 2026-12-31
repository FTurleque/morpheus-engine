#!/usr/bin/env bash
set -euo pipefail

VERSION="${1:-1.2.6}"
BASE_REF="${MORPHEUS_D2_BASE_REF:-origin/main}"
SKIP_SECURITY_SCAN="${MORPHEUS_D2_SKIP_SECURITY_SCAN:-false}"
SKIP_PORTABLE="${MORPHEUS_D2_SKIP_PORTABLE:-false}"
SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
. "$SCRIPT_DIR/lib/python.sh"
REPO="$(cd -- "$SCRIPT_DIR/.." && pwd)"
cd "$REPO"
OUTPUT="$REPO/validation-output/d2"
mkdir -p "$OUTPUT"
# A run that is refused must not leave the summary of an earlier run that passed: the summary is the record a
# reader is told to read instead of the output.
rm -f "$OUTPUT/validation-summary.txt"
VALIDATION_SHA="$(git rev-parse HEAD)"
RATCHETS="$REPO/config/m21-quality-ratchets.properties"

# The presence minimums are the living ratchets, never a copy: D2 once compared against its own literals and passed a
# repository that had lost most of its tests. Read here, before the long build, so a missing key fails at once.
. "$SCRIPT_DIR/lib/read-quality-ratchet.sh"
TESTS_MINIMUM="$(read_quality_ratchet "$RATCHETS" testsMinimum integer)"
GENERATED_TESTS_MINIMUM="$(read_quality_ratchet "$RATCHETS" generatedTestsMinimum integer)"
ARCH_TESTS_MINIMUM="$(read_quality_ratchet "$RATCHETS" architectureTestsMinimum integer)"
PRESENCE_FLOOR_MARGIN="$(read_quality_ratchet "$RATCHETS" presenceFloorMarginMaximum integer)"

printf '%s\n' "D2 exact-head validation SHA: $VALIDATION_SHA"
if [[ -n "$(git status --porcelain --untracked-files=no)" ]]; then
  echo 'D2 exact-head gate requires no tracked workspace delta before validation' >&2
  git status --short --untracked-files=no >&2
  exit 1
fi

REQUESTED_BASE_REF="$BASE_REF"
if ! git rev-parse --verify "${BASE_REF}^{commit}" >/dev/null 2>&1; then
  BASE_REF=main
fi
if ! git rev-parse --verify "${BASE_REF}^{commit}" >/dev/null 2>&1; then
  echo "D2 base ref not found: ${REQUESTED_BASE_REF} (fallback main also missing)" >&2
  exit 1
fi
printf '%s\n' "D2 diff base: $BASE_REF"

git diff --check "$BASE_REF...HEAD"
if git diff --name-only "$BASE_REF...HEAD" -- .github/workflows | grep -q .; then
  echo 'D2 is local-only and must not modify GitHub Actions workflows' >&2
  exit 1
fi
printf '%s\n' 'D2 no-CI scope: PASS (.github/workflows delta NONE)'

morpheus_python - "$REPO" "$VERSION" <<'PY'
import pathlib
import subprocess
import sys
import xml.etree.ElementTree as ET

root = pathlib.Path(sys.argv[1])
version = sys.argv[2]
root_pom_path = root / 'pom.xml'
namespace = {'m': 'http://maven.apache.org/POM/4.0.0'}
project = ET.parse(root_pom_path).getroot()
modules = [node.text.strip() for node in project.findall('./m:modules/m:module', namespace) if node.text and node.text.strip()]
if not modules:
    raise SystemExit('D2 root POM declares no reactor modules')
expected_poms = {root_pom_path.resolve(), *(root / module / 'pom.xml' for module in modules)}
expected_poms = {path.resolve() for path in expected_poms}
listed = subprocess.run(['git', '-C', str(root), 'ls-files', '-z', '--cached', '--others', '--exclude-standard', '--', '*pom.xml'],
                        capture_output=True, text=True, check=True).stdout.split('\0')
actual_poms = {(root / path).resolve() for path in listed if path and pathlib.PurePosixPath(path).name == 'pom.xml'}
if actual_poms != expected_poms:
    missing = sorted(str(path.relative_to(root)) for path in expected_poms - actual_poms)
    unexpected = sorted(str(path.relative_to(root)) for path in actual_poms - expected_poms)
    raise SystemExit(
        f'D2 Maven reactor POM mismatch: expected {len(expected_poms)}, found {len(actual_poms)}, '
        f'missing={missing}, unexpected={unexpected}')
for pom in sorted(actual_poms):
    text = pom.read_text(encoding='utf-8')
    if f'<version>{version}</version>' not in text:
        raise SystemExit(f'MORPHEUS {version} version missing from {pom}')
root_pom = root_pom_path.read_text(encoding='utf-8')
for token in (
    '<jackson.version>3.3.1</jackson.version>',
    '<sqlite-jdbc.version>3.55.0.0</sqlite-jdbc.version>',
    '<dependency-check.maven.plugin.version>13.1.0</dependency-check.maven.plugin.version>',
    '<failOnWarning>true</failOnWarning>',
    '<id>d2-security</id>',
    '<failBuildOnCVSS>7.0</failBuildOnCVSS>',
    '<failBuildOnUnusedSuppressionRule>true</failBuildOnUnusedSuppressionRule>',
    'config/dependency-check-suppressions.xml',
):
    if token not in root_pom:
        raise SystemExit(f'D2 dependency/quality token missing from pom.xml: {token}')
print(f'D2 reactor: PASS ({len(modules)} modules / {len(expected_poms)} Maven projects)')
PY
printf '%s\n' 'D2 dependency baseline: PASS'

./mvnw clean verify

. "$SCRIPT_DIR/lib/surefire-totals.sh"
read -r WRITTEN GENERATED FAILURES ERRORS SKIPPED _ < <(surefire_totals "$REPO")
read -r ARCH_TESTS _ _ _ _ _ < <(surefire_totals "$REPO" morpheus-architecture-tests)
TESTS=$((WRITTEN + GENERATED))
if (( FAILURES != 0 || ERRORS != 0 )); then
  echo "D2 Surefire failures=$FAILURES errors=$ERRORS" >&2
  exit 1
fi
if (( WRITTEN < TESTS_MINIMUM )); then
  echo "D2 test baseline regression: $WRITTEN < $TESTS_MINIMUM written executions (testsMinimum in $RATCHETS)" >&2
  exit 1
fi
printf '%s\n' "D2 written tests: PASS ($WRITTEN >= $TESTS_MINIMUM)"
if (( GENERATED < GENERATED_TESTS_MINIMUM )); then
  echo "D2 generated test baseline regression: $GENERATED < $GENERATED_TESTS_MINIMUM generated executions (generatedTestsMinimum in $RATCHETS)" >&2
  exit 1
fi
if (( ARCH_TESTS < ARCH_TESTS_MINIMUM )); then
  echo "D2 architecture baseline regression: $ARCH_TESTS < $ARCH_TESTS_MINIMUM (architectureTestsMinimum in $RATCHETS)" >&2
  exit 1
fi
printf '%s\n' "D2 tests: PASS ($WRITTEN written >= $TESTS_MINIMUM, $GENERATED generated >= $GENERATED_TESTS_MINIMUM, architecture=$ARCH_TESTS >= $ARCH_TESTS_MINIMUM, skipped=$SKIPPED)"
. "$SCRIPT_DIR/lib/presence-floor.sh"
warn_forgotten_presence_floors "$PRESENCE_FLOOR_MARGIN" \
  testsMinimum "$WRITTEN" "$TESTS_MINIMUM" \
  generatedTestsMinimum "$GENERATED" "$GENERATED_TESTS_MINIMUM" \
  architectureTestsMinimum "$ARCH_TESTS" "$ARCH_TESTS_MINIMUM"

COVERAGE="$REPO/morpheus-architecture-tests/target/m21-aggregate-coverage-summary.txt"
bash "$SCRIPT_DIR/lib/require-aggregate-coverage-evidence.sh" "$COVERAGE"
LINE_RATIO="$(sed -n 's/^lineRatio=//p' "$COVERAGE")"
BRANCH_RATIO="$(sed -n 's/^branchRatio=//p' "$COVERAGE")"
morpheus_python - "$LINE_RATIO" "$BRANCH_RATIO" <<'PY'
import sys
line = float(sys.argv[1])
branch = float(sys.argv[2])
if line < 0.40:
    raise SystemExit(f'D2 line coverage below 0.40: {line}')
if branch < 0.35:
    raise SystemExit(f'D2 branch coverage below 0.35: {branch}')
PY
printf '%s\n' "D2 coverage: PASS (line=$LINE_RATIO branch=$BRANCH_RATIO, D2 floor 0.40/0.35)"

SBOM_JSON="$REPO/target/m21-supply-chain/morpheus-sbom.json"
SBOM_XML="$REPO/target/m21-supply-chain/morpheus-sbom.xml"
if [[ ! -f "$SBOM_JSON" || ! -f "$SBOM_XML" ]]; then
  echo 'D2 CycloneDX aggregate SBOM JSON/XML missing after clean verify' >&2
  exit 1
fi
printf '%s\n' 'D2 SBOM: PASS'

SECURITY_SCAN=SKIPPED
if [[ "$SKIP_SECURITY_SCAN" != true ]]; then
  # The refresh is apart from the scan, as in .github/workflows/security.yml: a failed refresh is never read as a
  # finding, and the scan never updates. The key is passed by the name of its variable, never by its value. Without a
  # key the anonymous NVD API update is not attempted: the key-less data feeds are used.
  NVD_DATAFEED_URL='https://nvd.nist.gov/feeds/json/cve/2.0/nvdcve-2.0-{0}.json.gz'
  REFRESHED=false
  if [[ -n "${NVD_API_KEY:-}" ]]; then
    if ./mvnw -Pd2-security -DnvdApiKeyEnvironmentVariable=NVD_API_KEY org.owasp:dependency-check-maven:13.1.0:update-only; then
      REFRESHED=true
    else
      echo 'D2 SCA: the NVD API refresh failed with NVD_API_KEY defined; trying the NVD data feeds' >&2
    fi
  else
    printf '%s\n' 'D2 SCA: NVD_API_KEY is not defined; refreshing from the NVD data feeds'
  fi
  if [[ "$REFRESHED" != true ]]; then
    if ! ./mvnw -Pd2-security "-DnvdDatafeedUrl=$NVD_DATAFEED_URL" org.owasp:dependency-check-maven:13.1.0:update-only; then
      echo 'D2 dependency-check database refresh failed: no source renewed it, so nothing is scanned' >&2
      exit 1
    fi
  fi
  ./mvnw -Pd2-security -DautoUpdate=false org.owasp:dependency-check-maven:13.1.0:aggregate
  SECURITY_REPORT="$REPO/target/d2-security/dependency-check-report.json"
  if [[ ! -f "$SECURITY_REPORT" ]]; then
    echo "D2 dependency-check JSON report missing: $SECURITY_REPORT" >&2
    exit 1
  fi
  SECURITY_SCAN=PASS
  printf '%s\n' 'D2 SCA: PASS (OWASP Dependency-Check, CVSS >= 7 fails the gate)'
fi

PORTABLE=SKIPPED
if [[ "$SKIP_PORTABLE" != true ]]; then
  chmod +x distribution/build-portable.sh
  ./distribution/build-portable.sh "$VERSION" 'validation-output/d2/dist'
  LAUNCHER="$REPO/validation-output/d2/dist/.m20-linux/image/morpheus/bin/morpheus"
  if [[ ! -x "$LAUNCHER" ]]; then
    echo "D2 packaged launcher missing: $LAUNCHER" >&2
    exit 1
  fi
  PRODUCT_INFO="$($LAUNCHER --json product-info)"
  morpheus_python - "$PRODUCT_INFO" "$VERSION" <<'PY'
import json
import sys
payload = json.loads(sys.argv[1])
if payload.get('version') != sys.argv[2]:
    raise SystemExit(f"D2 packaged version mismatch: {payload.get('version')} != {sys.argv[2]}")
PY
  PORTABLE=PASS
  printf '%s\n' 'D2 Linux portable: PASS'
fi

CURRENT_SHA="$(git rev-parse HEAD)"
if [[ "$CURRENT_SHA" != "$VALIDATION_SHA" ]]; then
  echo "HEAD changed during D2 validation: $VALIDATION_SHA -> $CURRENT_SHA" >&2
  exit 1
fi
if [[ -n "$(git status --porcelain --untracked-files=no)" ]]; then
  echo 'Tracked workspace delta appeared during D2 validation' >&2
  git status --short --untracked-files=no >&2
  exit 1
fi

cat > "$OUTPUT/validation-summary.txt" <<EOF
D2 VALIDATION PASS
sha=$VALIDATION_SHA
baseRef=$BASE_REF
version=$VERSION
tests=$TESTS
writtenTests=$WRITTEN
generatedTests=$GENERATED
skippedTests=$SKIPPED
architectureTests=$ARCH_TESTS
lineCoverage=$LINE_RATIO
branchCoverage=$BRANCH_RATIO
dependencyHygiene=PASS
securityScan=$SECURITY_SCAN
sbom=PASS
portable=$PORTABLE
ciUsed=false
ciWorkflowDelta=NONE
workspaceTrackedClean=PASS
EOF
if (( ${#PRESENCE_FLOOR_WARNINGS[@]} > 0 )); then
  printf '%s\n' "${PRESENCE_FLOOR_WARNINGS[@]}" >> "$OUTPUT/validation-summary.txt"
fi
cat "$OUTPUT/validation-summary.txt"
