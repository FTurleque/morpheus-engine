#!/usr/bin/env bash
set -euo pipefail

VERSION="${1:-1.0.0}"
SKIP_PORTABLE="${MORPHEUS_M22_SKIP_PORTABLE:-false}"
BASE_REF="${MORPHEUS_M22_BASE_REF:-origin/main}"
SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
. "$SCRIPT_DIR/lib/python.sh"
REPO="$(cd -- "$SCRIPT_DIR/.." && pwd)"
cd "$REPO"
OUTPUT="$REPO/validation-output/m22"
mkdir -p "$OUTPUT"
# A run that is refused must not leave the summary of an earlier run that passed: the summary is the record a
# reader is told to read instead of the output.
rm -f "$OUTPUT/validation-summary.txt"
RATCHETS="$REPO/config/m21-quality-ratchets.properties"
# The minimums are the living ratchets, never the floor of this milestone's date: a literal floor is dominated by
# the living one many times over, and a validator that compares with it passes a build every other gate refuses.
. "$SCRIPT_DIR/lib/read-quality-ratchet.sh"
TESTS_MINIMUM="$(read_quality_ratchet "$RATCHETS" testsMinimum integer)"
ARCH_TESTS_MINIMUM="$(read_quality_ratchet "$RATCHETS" architectureTestsMinimum integer)"
LINE_COVERAGE_MINIMUM="$(read_quality_ratchet "$RATCHETS" aggregateLineCoverageMinimum ratio)"
BRANCH_COVERAGE_MINIMUM="$(read_quality_ratchet "$RATCHETS" aggregateBranchCoverageMinimum ratio)"
VALIDATION_SHA="$(git rev-parse HEAD)"

printf '%s\n' "M22 exact-head validation SHA: $VALIDATION_SHA"
if [[ -n "$(git status --porcelain --untracked-files=no)" ]]; then
  echo 'M22 exact-head gate requires no tracked workspace delta before validation' >&2
  git status --short --untracked-files=no >&2
  exit 1
fi
if ! git rev-parse --verify "${BASE_REF}^{commit}" >/dev/null 2>&1; then
  BASE_REF=main
fi
if ! git rev-parse --verify "${BASE_REF}^{commit}" >/dev/null 2>&1; then
  echo "M22 base ref not found: ${MORPHEUS_M22_BASE_REF:-origin/main} (fallback main also missing)" >&2
  exit 1
fi
printf '%s\n' "M22 diff base: $BASE_REF"
git diff --check "$BASE_REF...HEAD"
./mvnw clean verify

read -r TESTS FAILURES ERRORS ARCH_TESTS GENERATED < <(morpheus_python - "$REPO" <<'PY'
import pathlib
import sys
import re
import xml.etree.ElementTree as ET
root = pathlib.Path(sys.argv[1])
# Surefire names each invocation of a test factory, of a parameterised or of a repeated test `method()[N]`; a declared
# test method keeps its bare name. testsMinimum bounds the declared ones, so the comparison below subtracts the others.
INVOCATION = re.compile(r'\[[0-9]+\]$')

def totals(base):
    tests = failures = errors = generated = 0
    for report in base.rglob('target/surefire-reports/TEST-*.xml'):
        suite = ET.parse(report).getroot()
        tests += int(suite.attrib.get('tests', 0))
        generated += sum(1 for case in suite.iter('testcase') if INVOCATION.search(case.attrib.get('name', '')))
        failures += int(suite.attrib.get('failures', 0))
        errors += int(suite.attrib.get('errors', 0))
    return tests, failures, errors, generated
all_tests = totals(root)
arch = totals(root / 'morpheus-architecture-tests')
print(all_tests[0], all_tests[1], all_tests[2], arch[0], all_tests[3])
PY
)
if (( FAILURES != 0 || ERRORS != 0 )); then
  echo "Surefire failures=$FAILURES errors=$ERRORS" >&2
  exit 1
fi
if (( TESTS - GENERATED < TESTS_MINIMUM )); then
  echo "M22 test baseline regression: $((TESTS - GENERATED)) < $TESTS_MINIMUM written executions (testsMinimum in $RATCHETS)" >&2
  exit 1
fi
if (( ARCH_TESTS < ARCH_TESTS_MINIMUM )); then
  echo "M22 architecture baseline regression: $ARCH_TESTS < $ARCH_TESTS_MINIMUM (architectureTestsMinimum in $RATCHETS)" >&2
  exit 1
fi
printf '%s\n' "Tests: PASS ($((TESTS - GENERATED)) written, baseline >= $TESTS_MINIMUM)"
printf '%s\n' "Architecture: PASS ($ARCH_TESTS, baseline >= $ARCH_TESTS_MINIMUM)"

COVERAGE="$REPO/morpheus-architecture-tests/target/m21-aggregate-coverage-summary.txt"
bash "$SCRIPT_DIR/lib/require-aggregate-coverage-evidence.sh" "$COVERAGE"
LINE_RATIO="$(sed -n 's/^lineRatio=//p' "$COVERAGE")"
BRANCH_RATIO="$(sed -n 's/^branchRatio=//p' "$COVERAGE")"
morpheus_python - "$LINE_RATIO" "$BRANCH_RATIO" "$LINE_COVERAGE_MINIMUM" "$BRANCH_COVERAGE_MINIMUM" <<'PY'
import sys
line, branch, minimum_line, minimum_branch = map(float, sys.argv[1:])
if line < minimum_line:
    raise SystemExit(f'M22 line coverage below {minimum_line:.3f} ratchet: {line}')
if branch < minimum_branch:
    raise SystemExit(f'M22 branch coverage below {minimum_branch:.3f} ratchet: {branch}')
PY
printf '%s\n' "JaCoCo: PASS (line=$LINE_RATIO, branch=$BRANCH_RATIO)"

SBOM_JSON="$REPO/target/m21-supply-chain/morpheus-sbom.json"
SBOM_XML="$REPO/target/m21-supply-chain/morpheus-sbom.xml"
if [[ ! -f "$SBOM_JSON" || ! -f "$SBOM_XML" ]]; then
  echo 'CycloneDX JSON/XML SBOM is missing' >&2
  exit 1
fi
bash scripts/write-build-provenance.sh
if [[ ! -f "$REPO/target/m21-supply-chain/build-provenance.properties" ]]; then
  echo 'Build provenance is missing' >&2
  exit 1
fi
printf '%s\n' 'Supply chain: PASS (CycloneDX JSON/XML + provenance)'

REFERENCE_JAR="$REPO/morpheus-provider-reference/target/morpheus-provider-reference-$VERSION.jar"
if [[ ! -f "$REFERENCE_JAR" ]]; then
  echo "M22 reference provider JAR missing after reactor verify: $REFERENCE_JAR" >&2
  exit 1
fi

if [[ "$SKIP_PORTABLE" != true ]]; then
  bash distribution/build-portable.sh "$VERSION" 'validation-output/m22/dist'
  LAUNCHER="$REPO/validation-output/m22/dist/.m20-linux/image/morpheus/bin/morpheus"
  if [[ ! -x "$LAUNCHER" ]]; then
    echo "Packaged launcher not found: $LAUNCHER" >&2
    exit 1
  fi

  JAR_TOOL="${JAVA_HOME:-}/bin/jar"
  if [[ -z "${JAVA_HOME:-}" || ! -x "$JAR_TOOL" ]]; then
    echo "jar tool not found under JAVA_HOME=${JAVA_HOME:-<unset>}" >&2
    exit 1
  fi
  SHADED_JAR="$(ls -1t "$REPO"/morpheus-cli/target/morpheus-cli-*-all.jar | head -n 1)"
  "$JAR_TOOL" tf "$SHADED_JAR" > "$OUTPUT/shaded-entries.txt"
  grep -Fxq 'com/morpheus/sdk/provider/ProviderPluginService.class' "$OUTPUT/shaded-entries.txt" || {
    echo 'M22 packaged runtime is missing ProviderPluginService' >&2
    exit 1
  }
  if grep -Fxq 'com/morpheus/provider/reference/ReferenceProviderPlugin.class' "$OUTPUT/shaded-entries.txt"; then
    echo 'M22 reference provider must remain external and must not be embedded in the MORPHEUS launcher' >&2
    exit 1
  fi
  printf '%s\n' 'Provider SDK embedded / reference provider external: PASS'

  PLUGIN_DIR="$OUTPUT/plugins"
  WORKSPACE="$OUTPUT/reference-workspace"
  rm -rf "$PLUGIN_DIR" "$WORKSPACE"
  mkdir -p "$PLUGIN_DIR" "$WORKSPACE"
  cp "$REFERENCE_JAR" "$PLUGIN_DIR/reference-provider.jar"
  printf '%s\n' reference > "$WORKSPACE/morpheus-reference.spec"

  DISCOVERY="$($LAUNCHER --json provider-plugins discover --directory "$PLUGIN_DIR")"
  morpheus_python - "$DISCOVERY" <<'PY'
import json
import sys
payload = json.loads(sys.argv[1])
assert payload['compatibleCount'] == 1, payload
assert payload['candidates'][0]['status'] == 'COMPATIBLE', payload
PY

  # Activation is fail-closed on a trusted SHA-256 pin, so the probe has to present one. This check was
  # written before that requirement and kept calling the probe without it, which the CLI refuses outright.
  PIN="$(morpheus_python - "$PLUGIN_DIR/reference-provider.jar" <<'PY'
import hashlib
import pathlib
import sys
print(hashlib.sha256(pathlib.Path(sys.argv[1]).read_bytes()).hexdigest())
PY
)"
  PROBE="$($LAUNCHER --json provider-plugins probe --directory "$PLUGIN_DIR" --plugin reference-provider-plugin --workspace "$WORKSPACE" --sha256 "$PIN")"
  morpheus_python - "$PROBE" <<'PY'
import json
import sys
payload = json.loads(sys.argv[1])
assert payload['probe']['status'] == 'SUPPORTED', payload
assert payload['probe']['providerId']['value'] == 'reference-plugin', payload
PY
  printf '%s\n' 'External reference provider discovery + isolated activation + probe: PASS'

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
  API_DATA_ROOT="$(mktemp -d "${TMPDIR:-/tmp}/morpheus-m22-api-XXXXXXXXXX")"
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
      echo 'Packaged API exited before M22 check' >&2
      exit 1
    fi
    if morpheus_python - "$PORT" "$VERSION" "$PLUGIN_DIR" "$API_DATA/local-api-capability" 2>/dev/null <<'PY'
import json
import sys
import urllib.parse
import urllib.request
port, expected, plugin_dir, capability_file = sys.argv[1:]
with open(capability_file, encoding='utf-8') as handle:
    headers = {'X-Morpheus-Local-Capability': handle.read().strip()}
with urllib.request.urlopen(
        urllib.request.Request(f'http://127.0.0.1:{port}/api/v1/version', headers=headers), timeout=0.5) as response:
    version = json.load(response)
assert version['data']['version'] == expected, version
query = urllib.parse.urlencode({'directory': plugin_dir})
with urllib.request.urlopen(
        urllib.request.Request(f'http://127.0.0.1:{port}/api/v1/provider-plugins/discover?{query}', headers=headers),
        timeout=0.5) as response:
    plugins = json.load(response)
assert plugins['data']['compatibleCount'] == 1, plugins
PY
    then
      API_OK=true
      break
    fi
    sleep 0.1
  done
  if [[ "$API_OK" != true ]]; then
    echo 'Packaged API M22 check timed out' >&2
    cat "$OUTPUT/api.stderr.log" >&2 || true
    exit 1
  fi
  cleanup_api
  trap - EXIT
  printf '%s\n' 'Packaged CLI/MCP/HTTP provider platform convergence: PASS'
fi

CURRENT_SHA="$(git rev-parse HEAD)"
if [[ "$CURRENT_SHA" != "$VALIDATION_SHA" ]]; then
  echo "HEAD changed during M22 validation: $VALIDATION_SHA -> $CURRENT_SHA" >&2
  exit 1
fi
if [[ -n "$(git status --porcelain --untracked-files=no)" ]]; then
  echo 'Tracked workspace delta appeared during M22 validation' >&2
  git status --short --untracked-files=no >&2
  exit 1
fi

cat > "$OUTPUT/validation-summary.txt" <<EOF
M22 VALIDATION PASS
sha=$VALIDATION_SHA
baseRef=$BASE_REF
version=$VERSION
tests=$TESTS
architectureTests=$ARCH_TESTS
lineCoverage=$LINE_RATIO
branchCoverage=$BRANCH_RATIO
sdkApiVersion=1
externalReferenceProvider=PASS
sbom=PASS
provenance=PASS
portable=$([[ "$SKIP_PORTABLE" == true ]] && echo false || echo true)
postGateExecutableDelta=NONE
EOF
cat "$OUTPUT/validation-summary.txt"
