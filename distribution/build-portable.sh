#!/usr/bin/env bash
set -euo pipefail

VERSION="${1:-1.2.2}"
OUTPUT_DIRECTORY="${2:-dist}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO="$(cd "$SCRIPT_DIR/.." && pwd)"
DIST="$REPO/$OUTPUT_DIRECTORY"
WORK="$DIST/.m20-linux"
INPUT="$WORK/input"
IMAGE_ROOT="$WORK/image"

JPACKAGE="${JAVA_HOME:-}/bin/jpackage"
JAR_TOOL="${JAVA_HOME:-}/bin/jar"
JIMAGE_TOOL="${JAVA_HOME:-}/bin/jimage"
if [[ -z "${JAVA_HOME:-}" || ! -x "$JPACKAGE" ]]; then
  echo "jpackage not found under JAVA_HOME=${JAVA_HOME:-<unset>}" >&2
  exit 1
fi
if [[ ! -x "$JAR_TOOL" ]]; then
  echo "jar not found under JAVA_HOME=${JAVA_HOME:-<unset>}" >&2
  exit 1
fi
if [[ ! -x "$JIMAGE_TOOL" ]]; then
  echo "jimage not found under JAVA_HOME=${JAVA_HOME:-<unset>}" >&2
  exit 1
fi

printf '%s\n' "Building MORPHEUS $VERSION CLI + MCP + API + provider SDK + optional MINOS/NEXUS adapters + M14-M28 contracts uber-JAR..."
# The dependency list is what the notices are written from: the runtime classpath Maven resolved for the launcher, in
# this very build. Each module of the reactor writes the file in turn and morpheus-cli, built last, has the last word.
RUNTIME_DEPENDENCIES="$REPO/morpheus-cli/target/runtime-dependencies.txt"
"$REPO/mvnw" -pl morpheus-cli -am -DskipTests package dependency:list \
  -DincludeScope=runtime -DoutputAbsoluteArtifactFilename=true -DoutputFile="$RUNTIME_DEPENDENCIES"

JAR="$(find "$REPO/morpheus-cli/target" -maxdepth 1 -type f -name 'morpheus-cli-*-all.jar' -print | sort | tail -n 1)"
if [[ -z "$JAR" ]]; then
  echo "Shaded MORPHEUS CLI JAR not found" >&2
  exit 1
fi

printf '%s\n' "Verifying baseline MCP/API/provider-SDK/MINOS/NEXUS classes are embedded in the shaded JAR..."
JAR_ENTRIES="$("$JAR_TOOL" tf "$JAR")"
for entry in \
  'com/morpheus/mcp/server/MorpheusMcpServer.class' \
  'com/morpheus/mcp/MorpheusJarvisOrchestrationMcpTools.class' \
  'com/morpheus/mcp/MorpheusProductMcpTools.class' \
  'com/morpheus/mcp/MorpheusProviderPluginMcpTools.class' \
  'io/modelcontextprotocol/server/McpServer.class' \
  'io/modelcontextprotocol/client/McpClient.class' \
  'io/modelcontextprotocol/client/transport/StdioClientTransport.class' \
  'com/morpheus/api/local/MorpheusHttpServer.class' \
  'com/morpheus/api/MorpheusOperabilityApiService.class' \
  'com/morpheus/api/MorpheusJarvisOrchestrationApiService.class' \
  'com/morpheus/api/MorpheusProviderPluginApiService.class' \
  'com/morpheus/cli/command/MorpheusJarvisOrchestrationCli.class' \
  'com/morpheus/cli/command/MorpheusProductCli.class' \
  'com/morpheus/cli/command/MorpheusProviderPluginCli.class' \
  'com/morpheus/sdk/provider/MorpheusProviderPlugin.class' \
  'com/morpheus/sdk/provider/ProviderPluginService.class' \
  'com/morpheus/application/product/ProductMetadata.class' \
  'com/morpheus/application/product/UpdateDiscoveryService.class' \
  'com/morpheus/application/orchestration/ChangeOrchestrationStateService.class' \
  'com/morpheus/application/orchestration/ChangeTransitionEvaluationService.class' \
  'com/morpheus/integration/minos/MinosMcpExternalReferenceResolver.class' \
  'com/morpheus/integration/minos/MinosMcpCodeGateway.class' \
  'com/morpheus/integration/minos/MinosIntegrationRuntime.class' \
  'com/morpheus/integration/nexus/NexusMcpContextGateway.class' \
  'com/morpheus/integration/nexus/NexusMcpTechnicalContextProvider.class' \
  'com/morpheus/integration/nexus/NexusIntegrationRuntime.class' \
  'tools/jackson/databind/json/JsonMapper.class'; do
  if ! grep -Fxq "$entry" <<<"$JAR_ENTRIES"; then
    echo "Baseline packaging proof failed; shaded JAR is missing $entry" >&2
    exit 1
  fi
done
if grep -Eq '^com/minos/' <<<"$JAR_ENTRIES"; then
  echo "Packaging proof failed; MINOS implementation classes must not be embedded" >&2
  exit 1
fi
if grep -Eq '^com/nexus/' <<<"$JAR_ENTRIES"; then
  echo "Packaging proof failed; NEXUS implementation classes must not be embedded" >&2
  exit 1
fi
if grep -Eq '^com/jarvis/' <<<"$JAR_ENTRIES"; then
  echo "Packaging proof failed; JARVIS implementation classes must not be embedded" >&2
  exit 1
fi
if grep -Eq '^com/morpheus/provider/reference/' <<<"$JAR_ENTRIES"; then
  echo "Packaging proof failed; the reference provider plugin must remain external to the MORPHEUS launcher" >&2
  exit 1
fi
printf '%s\n' "Baseline MCP/API/provider-SDK/MINOS/NEXUS packaging proof: PASS"

rm -rf "$WORK"
mkdir -p "$INPUT" "$IMAGE_ROOT" "$DIST"
cp "$JAR" "$INPUT/morpheus.jar"

printf '%s\n' "Creating self-contained Linux app-image with embedded runtime + jdk.httpserver + java.sql + java.net.http..."
"$JPACKAGE" \
  --type app-image \
  --name morpheus \
  --app-version "$VERSION" \
  --description "MORPHEUS Specification & Intent Intelligence Engine" \
  --input "$INPUT" \
  --main-jar morpheus.jar \
  --main-class com.morpheus.cli.MorpheusMain \
  --add-modules jdk.httpserver,java.sql,java.net.http \
  --java-options "--enable-native-access=ALL-UNNAMED -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8" \
  --jlink-options "--strip-debug --no-man-pages --no-header-files" \
  --dest "$IMAGE_ROOT"

LAUNCHER="$IMAGE_ROOT/morpheus/bin/morpheus"
if [[ ! -x "$LAUNCHER" ]]; then
  echo "Packaged launcher not found: $LAUNCHER" >&2
  exit 1
fi

# The isolated provider probe starts its child from the MORPHEUS runtime alone -- java.home/bin/java -- and never
# from PATH, so the distribution has to carry that launcher. jpackage's default jlink options include
# --strip-native-commands, which removed it: discovery worked in the packaged build while the probe could not run
# at all. The options above are those defaults minus that one, so nothing else about the runtime changes. The
# launcher is located rather than assumed, because the runtime directory sits at a different depth per platform.
RUNTIME_JAVA="$(find "$IMAGE_ROOT/morpheus" -type f -name java -perm -u+x -print -quit 2>/dev/null || true)"
if [[ -z "$RUNTIME_JAVA" ]]; then
  echo "Embedded runtime is missing the Java launcher the isolated provider probe starts" >&2
  find "$IMAGE_ROOT/morpheus" -maxdepth 3 -type d >&2
  exit 1
fi
printf '%s\n' "Embedded runtime child Java launcher: PASS ($RUNTIME_JAVA)"

# A distribution redistributes third-party components and a Java runtime; their licences ask for their texts to travel
# with them. The product licence and the notices go to the root of the image, where someone who unpacks the archive
# sees them; the runtime keeps the legal notices the JDK ships, and stripping them is refused here.
RUNTIME_HOME="$(dirname "$(dirname "$RUNTIME_JAVA")")"
cp "$REPO/LICENSE" "$IMAGE_ROOT/morpheus/LICENSE"
python3 "$REPO/scripts/write-third-party-notices.py" \
  --dependencies "$RUNTIME_DEPENDENCIES" \
  --third-party "$REPO/distribution/third-party" \
  --jdk-release "$JAVA_HOME/release" \
  --runtime-release "$RUNTIME_HOME/release" \
  --output "$IMAGE_ROOT/morpheus/THIRD-PARTY-NOTICES"
for required in LICENSE THIRD-PARTY-NOTICES; do
  if [[ ! -s "$IMAGE_ROOT/morpheus/$required" ]]; then
    echo "Packaging proof failed; $required is missing or empty at the root of the image" >&2
    exit 1
  fi
done
RUNTIME_MODULES="$(sed -n 's/^MODULES="\(.*\)"$/\1/p' "$RUNTIME_HOME/release")"
if [[ -z "$RUNTIME_MODULES" ]]; then
  echo "Packaging proof failed; the embedded runtime's release file lists no module, so no legal notice was checked" >&2
  exit 1
fi
for module in $RUNTIME_MODULES; do
  # On Linux a module's notices are links to those of java.base, so links count as much as files.
  if [[ -z "$(find -L "$RUNTIME_HOME/legal/$module" -type f -print -quit 2>/dev/null)" ]]; then
    echo "Packaging proof failed; the embedded runtime carries no legal notice for $module" >&2
    exit 1
  fi
done
printf '%s\n' "Product licence, third-party notices and runtime legal notices: PASS"

INTEGRATION_SOURCE="$REPO/integration"
INTEGRATION_TARGET="$IMAGE_ROOT/morpheus/integration"
if [[ ! -f "$INTEGRATION_SOURCE/configure-mcp-clients.ps1" || \
      ! -f "$INTEGRATION_SOURCE/configure-mcp-clients-setup.ps1" || \
      ! -f "$INTEGRATION_SOURCE/README.md" ]]; then
  echo "M28 MCP client integration files are missing under $INTEGRATION_SOURCE" >&2
  exit 1
fi
cp -R "$INTEGRATION_SOURCE" "$INTEGRATION_TARGET"
if [[ ! -f "$INTEGRATION_TARGET/README.md" ]]; then
  echo "M28 MCP client integration packaging proof failed" >&2
  exit 1
fi
printf '%s\n' "Packaged MCP client integration guidance: PASS"

printf '%s\n' "Smoke testing packaged launcher without MINOS/NEXUS/JARVIS or external provider-plugin configuration..."
"$LAUNCHER" --version
JSON_VERSION="$("$LAUNCHER" --json version)"
python3 - "$JSON_VERSION" "$VERSION" <<'PY'
import json
import sys
payload = json.loads(sys.argv[1])
expected = sys.argv[2]
if payload.get("version") != expected:
    raise SystemExit(f"packaged version mismatch: {payload!r}, expected={expected}")
PY
printf '%s\n' "$JSON_VERSION"
PRODUCT_INFO="$("$LAUNCHER" --json product-info)"
if [[ "$PRODUCT_INFO" != *'"updateChannel":"stable"'* ]]; then
  echo "Packaged product-info smoke failed: $PRODUCT_INFO" >&2
  exit 1
fi
printf '%s\n' "$PRODUCT_INFO"
MINOS_STATUS="$("$LAUNCHER" --json minos-status)"
if [[ "$MINOS_STATUS" != *'"state":"DISABLED"'* ]]; then
  echo "Packaged standalone MINOS status smoke failed: $MINOS_STATUS" >&2
  exit 1
fi
printf '%s\n' "$MINOS_STATUS"
NEXUS_STATUS="$("$LAUNCHER" --json nexus-status)"
if [[ "$NEXUS_STATUS" != *'"state":"DISABLED"'* ]]; then
  echo "Packaged standalone NEXUS status smoke failed: $NEXUS_STATUS" >&2
  exit 1
fi
printf '%s\n' "$NEXUS_STATUS"
HELP="$("$LAUNCHER" help)"
if [[ "$HELP" != *'change-orchestration'* || "$HELP" != *'update-check'* || "$HELP" != *'provider-plugins'* ]]; then
  echo "Packaged baseline CLI help smoke failed" >&2
  exit 1
fi
printf '%s\n' "Packaged standalone optional-engines + provider SDK + CLI baseline smoke: PASS"

test_packaged_api_operability() (
  local launcher="$1"
  local work_directory="$2"
  local port api_data stdout stderr api_pid ready
  port="$(python3 - <<'PY'
import socket
with socket.socket() as sock:
    sock.bind(("127.0.0.1", 0))
    print(sock.getsockname()[1])
PY
)"
  # Keep proof logs in the build work directory, but let MORPHEUS itself create and harden a fresh data
  # directory under the user's temp root -- the Windows smoke already does this. Pre-creating it under the
  # repository preserves inherited permissions and never exercises the owner-controlled storage creation path.
  api_data_root="$(mktemp -d "${TMPDIR:-/tmp}/morpheus-portable-api-XXXXXXXXXX")"
  api_data="$api_data_root/data"
  stdout="$work_directory/api-smoke.stdout.log"
  stderr="$work_directory/api-smoke.stderr.log"
  "$launcher" --data-dir "$api_data" api --host 127.0.0.1 --port "$port" >"$stdout" 2>"$stderr" &
  api_pid=$!
  trap 'kill "$api_pid" >/dev/null 2>&1 || true; wait "$api_pid" >/dev/null 2>&1 || true; rm -rf "$api_data_root"' EXIT
  ready=false
  for _ in $(seq 1 40); do
    if ! kill -0 "$api_pid" >/dev/null 2>&1; then
      echo "Packaged API exited before operability checks" >&2
      cat "$stderr" >&2
      return 1
    fi
    if python3 - "$port" "$VERSION" "$api_data/local-api-capability" 2>/dev/null <<'PY'
import json
import sys
import urllib.request

port, expected_version, capability_file = sys.argv[1:]
with open(capability_file, encoding="utf-8") as handle:
    capability = handle.read().strip()
def get(path, protected=True):
    headers = {"X-Morpheus-Local-Capability": capability} if protected else {}
    request = urllib.request.Request(f"http://127.0.0.1:{port}{path}", headers=headers)
    with urllib.request.urlopen(request, timeout=0.5) as response:
        if response.status != 200:
            raise RuntimeError(response.status)
        return json.load(response)["data"]

assert get("/api/v1/health", protected=False)["status"] == "UP"
assert get("/api/v1/readiness", protected=False)["status"] == "READY"
assert "counters" in get("/api/v1/metrics")
assert get("/api/v1/version")["version"] == expected_version
PY
    then
      ready=true
      break
    fi
    sleep 0.25
  done
  if [[ "$ready" != true ]]; then
    echo "Packaged API operability/version smoke timed out" >&2
    cat "$stderr" >&2
    return 1
  fi
  printf '%s\n' "Packaged API health/readiness/metrics/version smoke: PASS (http://127.0.0.1:$port/api/v1)"
)

test_packaged_api_operability "$LAUNCHER" "$WORK"

PACKAGED_MODULES="$("$JIMAGE_TOOL" list "$IMAGE_ROOT/morpheus/lib/runtime/lib/modules")"
for module in jdk.httpserver java.sql java.net.http; do
  if ! grep -Fxq "Module: $module" <<<"$PACKAGED_MODULES"; then
    echo "Packaged runtime does not contain $module" >&2
    exit 1
  fi
done
printf '%s\n' "Packaged jdk.httpserver + java.sql + java.net.http module proof: PASS"

ARCHIVE="$DIST/morpheus-$VERSION-linux-x64.tar.gz"
rm -f "$ARCHIVE"
tar -C "$IMAGE_ROOT" -czf "$ARCHIVE" morpheus

printf '%s\n' "Portable Linux distribution: $ARCHIVE"
printf '%s\n' "The archive contains MORPHEUS $VERSION, its Java runtime, provider SDK, MCP/API, optional MINOS/NEXUS client adapters, M14-M28 contracts and MCP client integration guidance; external provider plugins, MINOS, NEXUS and JARVIS are not embedded or required."
