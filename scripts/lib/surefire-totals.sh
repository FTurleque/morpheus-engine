# shellcheck shell=bash
# Counts the executions the Maven build recorded, for the validators that compare them with a presence ratchet.
#
# Usage (sourced): read -r WRITTEN GENERATED FAILURES ERRORS SKIPPED SUITES < <(surefire_totals <repository root> [<module>])
#
# The only reports read are <root>/<module>/target/surefire-reports/TEST-*.xml, for the modules the root POM declares in
# its <module> elements. A copy of the repository under .claude/worktrees/, an archive unpacked under the tree or any
# other directory that happens to hold surefire reports is never counted: a walk over the whole tree counted every one of
# them and made a total that no ratchet is calibrated on. A declared module that has no report contributes nothing.
#
# Surefire names each invocation of a test factory, of a parameterised or of a repeated test `method()[N]`; a declared
# test method keeps its bare name. The written and the generated counts are the two parts of the Surefire total.
# scripts/lib/Get-SurefireTotals.ps1 counts the same on the other platform; scripts/tests/test_surefire_totals.py
# replays the same cases against both.

_SUREFIRE_TOTALS_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
. "$_SUREFIRE_TOTALS_DIR/python.sh"

surefire_totals() {
  local root="$1" module="${2:-}"
  morpheus_python - "$root" "$module" <<'PY'
import pathlib
import re
import sys
import xml.etree.ElementTree as ET

root = pathlib.Path(sys.argv[1])
only = sys.argv[2]
GENERATED = re.compile(r'\[[0-9]+\]$')
namespace = '{http://maven.apache.org/POM/4.0.0}'
try:
    project = ET.parse(root / 'pom.xml').getroot()
except (OSError, ET.ParseError) as failure:
    raise SystemExit(f'Surefire totals: the root POM of {root} cannot be read: {failure}')
modules = [node.text.strip() for node in project.findall(f'{namespace}modules/{namespace}module')
           if node.text and node.text.strip()]
if not modules:
    raise SystemExit(f'Surefire totals: the root POM declares no reactor module: {root / "pom.xml"}')
if only:
    if only not in modules:
        raise SystemExit(f'Surefire totals: {only} is not a module the root POM declares')
    modules = [only]
written = generated = failures = errors = skipped = suites = 0
for module in modules:
    for report in sorted((root / module / 'target' / 'surefire-reports').glob('TEST-*.xml')):
        suite = ET.parse(report).getroot()
        invoked = sum(1 for case in suite.iter('testcase') if GENERATED.search(case.attrib.get('name', '')))
        written += int(suite.attrib.get('tests', 0)) - invoked
        generated += invoked
        failures += int(suite.attrib.get('failures', 0))
        errors += int(suite.attrib.get('errors', 0))
        skipped += int(suite.attrib.get('skipped', 0))
        suites += 1
print(written, generated, failures, errors, skipped, suites)
PY
}
