#!/usr/bin/env bash
set -euo pipefail

VERSION="${1:-1.2.2}"
SKIP_PORTABLE="${MORPHEUS_M21_SKIP_PORTABLE:-false}"
BASE_REF="${MORPHEUS_M21_BASE_REF:-origin/main}"
SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
. "$SCRIPT_DIR/lib/python.sh"
REPO="$(cd -- "$SCRIPT_DIR/.." && pwd)"
cd "$REPO"
OUTPUT="$REPO/validation-output/m21"
mkdir -p "$OUTPUT"
# A run that is refused must not leave the summary of an earlier run that passed: the summary is the record a
# reader is told to read instead of the output.
rm -f "$OUTPUT/validation-summary.txt"
VALIDATION_SHA="$(git rev-parse HEAD)"
RATCHETS="$REPO/config/m21-quality-ratchets.properties"

. "$SCRIPT_DIR/lib/read-quality-ratchet.sh"

# Two presence measures: executions of declared test methods, and executions a test factory generates.
TESTS_MINIMUM="$(read_quality_ratchet "$RATCHETS" testsMinimum integer)"
GENERATED_TESTS_MINIMUM="$(read_quality_ratchet "$RATCHETS" generatedTestsMinimum integer)"
ARCH_TESTS_MINIMUM="$(read_quality_ratchet "$RATCHETS" architectureTestsMinimum integer)"
# Both scales are read so that a missing key fails here rather than in whichever gate happens to run first.
# Only the aggregate pair is compared below: this validator concludes on the canonical measurement.
PER_MODULE_LINE_COVERAGE_MINIMUM="$(read_quality_ratchet "$RATCHETS" perModuleLineCoverageMinimum ratio)"
PER_MODULE_BRANCH_COVERAGE_MINIMUM="$(read_quality_ratchet "$RATCHETS" perModuleBranchCoverageMinimum ratio)"
LINE_COVERAGE_MINIMUM="$(read_quality_ratchet "$RATCHETS" aggregateLineCoverageMinimum ratio)"
BRANCH_COVERAGE_MINIMUM="$(read_quality_ratchet "$RATCHETS" aggregateBranchCoverageMinimum ratio)"

printf '%s\n' "M21 exact-head validation SHA: $VALIDATION_SHA"
if [[ -n "$(git status --porcelain --untracked-files=no)" ]]; then
  echo 'M21 exact-head gate requires no tracked workspace delta before validation' >&2
  git status --short --untracked-files=no >&2
  exit 1
fi
if ! git rev-parse --verify "${BASE_REF}^{commit}" >/dev/null 2>&1; then
  BASE_REF=main
fi
if ! git rev-parse --verify "${BASE_REF}^{commit}" >/dev/null 2>&1; then
  echo "M21 base ref not found: ${MORPHEUS_M21_BASE_REF:-origin/main} (fallback main also missing)" >&2
  exit 1
fi
printf '%s\n' "M21 diff base: $BASE_REF"
git diff --check "$BASE_REF...HEAD"
./mvnw clean verify

read -r WRITTEN GENERATED FAILURES ERRORS ARCH_TESTS < <(morpheus_python - "$REPO" <<'PY'
import pathlib
import re
import sys
import xml.etree.ElementTree as ET
root = pathlib.Path(sys.argv[1])
# Surefire names each invocation of a test factory, of a parameterised or of a repeated test `method()[N]`; a declared
# test method keeps its bare name. The two counts are of one total: every execution is one or the other.
GENERATED = re.compile(r'\[[0-9]+\]$')

def totals(base):
    tests = generated = failures = errors = 0
    for report in base.rglob('target/surefire-reports/TEST-*.xml'):
        suite = ET.parse(report).getroot()
        tests += int(suite.attrib.get('tests', 0))
        generated += sum(1 for case in suite.iter('testcase') if GENERATED.search(case.attrib.get('name', '')))
        failures += int(suite.attrib.get('failures', 0))
        errors += int(suite.attrib.get('errors', 0))
    return tests - generated, generated, failures, errors
all_tests = totals(root)
arch = totals(root / 'morpheus-architecture-tests')
print(all_tests[0], all_tests[1], all_tests[2], all_tests[3], arch[0])
PY
)
TESTS=$((WRITTEN + GENERATED))
if (( FAILURES != 0 || ERRORS != 0 )); then
  echo "Surefire failures=$FAILURES errors=$ERRORS" >&2
  exit 1
fi
if (( WRITTEN < TESTS_MINIMUM )); then
  echo "M21 test baseline regression: $WRITTEN < $TESTS_MINIMUM written executions (testsMinimum in $RATCHETS)" >&2
  exit 1
fi
printf '%s\n' "Tests: PASS ($WRITTEN written, baseline >= $TESTS_MINIMUM)"
if (( GENERATED < GENERATED_TESTS_MINIMUM )); then
  echo "M21 generated test baseline regression: $GENERATED < $GENERATED_TESTS_MINIMUM generated executions (generatedTestsMinimum in $RATCHETS)" >&2
  exit 1
fi
printf '%s\n' "Generated tests: PASS ($GENERATED, baseline >= $GENERATED_TESTS_MINIMUM)"
if (( ARCH_TESTS < ARCH_TESTS_MINIMUM )); then
  echo "M21 architecture baseline regression: $ARCH_TESTS < $ARCH_TESTS_MINIMUM (architectureTestsMinimum in $RATCHETS)" >&2
  exit 1
fi
printf '%s\n' "Architecture: PASS ($ARCH_TESTS written, baseline >= $ARCH_TESTS_MINIMUM)"

COVERAGE="$REPO/morpheus-architecture-tests/target/m21-aggregate-coverage-summary.txt"
bash "$SCRIPT_DIR/lib/require-aggregate-coverage-evidence.sh" "$COVERAGE"
LINE_RATIO="$(sed -n 's/^lineRatio=//p' "$COVERAGE")"
BRANCH_RATIO="$(sed -n 's/^branchRatio=//p' "$COVERAGE")"
morpheus_python - "$LINE_RATIO" "$BRANCH_RATIO" "$LINE_COVERAGE_MINIMUM" "$BRANCH_COVERAGE_MINIMUM" <<'PY'
import sys
line, branch, minimum_line, minimum_branch = map(float, sys.argv[1:])
if line < minimum_line:
    raise SystemExit(f'M21 line coverage below {minimum_line:.3f} ratchet: {line}')
if branch < minimum_branch:
    raise SystemExit(f'M21 branch coverage below {minimum_branch:.3f} ratchet: {branch}')
PY
printf '%s\n' "JaCoCo: PASS (scope=aggregate, line=$LINE_RATIO, branch=$BRANCH_RATIO, ratchet=$LINE_COVERAGE_MINIMUM/$BRANCH_COVERAGE_MINIMUM)"

SBOM_JSON="$REPO/target/m21-supply-chain/morpheus-sbom.json"
SBOM_XML="$REPO/target/m21-supply-chain/morpheus-sbom.xml"
if [[ ! -f "$SBOM_JSON" || ! -f "$SBOM_XML" ]]; then
  echo 'M21 CycloneDX JSON/XML SBOM is missing' >&2
  exit 1
fi
chmod +x scripts/write-build-provenance.sh distribution/build-portable.sh
./scripts/write-build-provenance.sh
if [[ ! -f "$REPO/target/m21-supply-chain/build-provenance.properties" ]]; then
  echo 'M21 build provenance is missing' >&2
  exit 1
fi
printf '%s\n' 'Supply chain: PASS (CycloneDX JSON/XML + provenance)'

if [[ "$SKIP_PORTABLE" != true ]]; then
  ./distribution/build-portable.sh "$VERSION" 'validation-output/m21/dist'
  LAUNCHER="$REPO/validation-output/m21/dist/.m20-linux/image/morpheus/bin/morpheus"
  if [[ ! -x "$LAUNCHER" ]]; then
    echo "Packaged launcher not found: $LAUNCHER" >&2
    exit 1
  fi

  PRODUCT_INFO="$($LAUNCHER --json product-info)"
  morpheus_python - "$PRODUCT_INFO" "$VERSION" <<'PY'
import json
import sys
payload = json.loads(sys.argv[1])
if payload.get('version') != sys.argv[2] or payload.get('updateChannel') != 'stable':
    raise SystemExit(f'packaged product metadata mismatch: {payload!r}')
PY

  MANIFEST="$OUTPUT/update.properties"
  cat > "$MANIFEST" <<EOF
version=$VERSION
channel=stable
artifactUri=https://example.invalid/morpheus.zip
sha256=dddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd
EOF
  UPDATE="$($LAUNCHER --json update-check --manifest "$MANIFEST")"
  morpheus_python - "$UPDATE" <<'PY'
import json
import sys
payload = json.loads(sys.argv[1])
if payload.get('updateAvailable') is not False:
    raise SystemExit(f'same-version manifest must not report an update: {payload!r}')
PY

  PORT="$(morpheus_python - <<'PY'
import socket
with socket.socket() as sock:
    sock.bind(('127.0.0.1', 0))
    print(sock.getsockname()[1])
PY
)"
  # MORPHEUS creates and hardens its own data directory, so the gate must not pre-create it: a directory made
  # here inherits the permissions of whatever it sits under, and the real owner-controlled storage path is
  # never exercised. Under the repository that inheritance is what the hardener refuses, which made a packaged
  # product gate depend on the permissions of a development checkout. mktemp gives an owner-only parent; the
  # data directory itself is only named here and is created by the launcher.
  API_DATA_ROOT="$(mktemp -d "${TMPDIR:-/tmp}/morpheus-m21-api-XXXXXXXXXX")"
  API_DATA="$API_DATA_ROOT/data"
  "$LAUNCHER" --data-dir "$API_DATA" api --host 127.0.0.1 --port "$PORT" >"$OUTPUT/api.stdout.log" 2>"$OUTPUT/api.stderr.log" &
  API_PID=$!
  # Removing the temp root here rather than from a trap of its own: the trap below replaces any
  # earlier EXIT handler, so a separate one would simply never run.
  cleanup_api() { kill "$API_PID" >/dev/null 2>&1 || true; wait "$API_PID" >/dev/null 2>&1 || true; rm -rf "$API_DATA_ROOT"; }
  trap cleanup_api EXIT
  API_OK=false
  for _ in $(seq 1 60); do
    if ! kill -0 "$API_PID" >/dev/null 2>&1; then
      cat "$OUTPUT/api.stderr.log" >&2 || true
      echo 'Packaged API exited before version check' >&2
      exit 1
    fi
    if morpheus_python - "$PORT" "$VERSION" "$API_DATA/local-api-capability" 2>/dev/null <<'PY'
import json
import sys
import urllib.request
port, expected, capability_file = sys.argv[1:]
with open(capability_file, encoding='utf-8') as handle:
    capability = handle.read().strip()
request = urllib.request.Request(
    f'http://127.0.0.1:{port}/api/v1/version', headers={'X-Morpheus-Local-Capability': capability})
with urllib.request.urlopen(request, timeout=0.5) as response:
    payload = json.load(response)
assert payload['data']['version'] == expected, payload
PY
    then
      API_OK=true
      break
    fi
    sleep 0.1
  done
  if [[ "$API_OK" != true ]]; then
    echo 'Packaged API version check timed out' >&2
    cat "$OUTPUT/api.stderr.log" >&2 || true
    exit 1
  fi
  cleanup_api
  trap - EXIT
  printf '%s\n' 'Packaged CLI/update/API convergence: PASS'
fi

CURRENT_SHA="$(git rev-parse HEAD)"
if [[ "$CURRENT_SHA" != "$VALIDATION_SHA" ]]; then
  echo "HEAD changed during M21 validation: $VALIDATION_SHA -> $CURRENT_SHA" >&2
  exit 1
fi
if [[ -n "$(git status --porcelain --untracked-files=no)" ]]; then
  echo 'Tracked workspace delta appeared during M21 validation' >&2
  git status --short --untracked-files=no >&2
  exit 1
fi

cat > "$OUTPUT/validation-summary.txt" <<EOF
M21 VALIDATION PASS
sha=$VALIDATION_SHA
baseRef=$BASE_REF
version=$VERSION
tests=$TESTS
writtenTests=$WRITTEN
generatedTests=$GENERATED
architectureTests=$ARCH_TESTS
coverageScope=aggregate
lineCoverage=$LINE_RATIO
branchCoverage=$BRANCH_RATIO
qualityRatchets=$TESTS_MINIMUM/$GENERATED_TESTS_MINIMUM/$ARCH_TESTS_MINIMUM/$LINE_COVERAGE_MINIMUM/$BRANCH_COVERAGE_MINIMUM
sbom=PASS
provenance=PASS
portable=$([[ "$SKIP_PORTABLE" == true ]] && echo false || echo true)
postGateExecutableDelta=NONE
EOF
cat "$OUTPUT/validation-summary.txt"
