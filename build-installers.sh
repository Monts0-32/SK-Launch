#!/usr/bin/env bash
# SK Launch - build installers (Linux/Mac)
#
# Usage:   ./build-installers.sh <AZURE_CLIENT_ID> <MANIFEST_URL>
#
# Produces two installer files in:
#   launcher/target/dist/
#   installer/target/dist/

set -euo pipefail

if [[ $# -lt 2 ]]; then
  echo
  echo "Usage:   ./build-installers.sh <AZURE_CLIENT_ID> <MANIFEST_URL>"
  echo
  echo "Get the Azure client id from:"
  echo "  https://portal.azure.com -> Microsoft Entra ID -> App registrations"
  exit 1
fi

if [[ -z "${JAVA_HOME:-}" ]]; then
  echo
  echo "JAVA_HOME is not set. jlink + jpackage require the JDK."
  echo "  export JAVA_HOME=/path/to/jdk"
  exit 1
fi

AZURE_CLIENT_ID="$1"
MANIFEST_URL="$2"

echo
echo "=== SK Launch installer build ==="
echo "  Azure client id : $AZURE_CLIENT_ID"
echo "  Manifest URL    : $MANIFEST_URL"
echo "  JAVA_HOME       : $JAVA_HOME"
echo

echo "[1/5] Compiling + copying dependencies..."
mvn -B clean package \
    -Dsk.azure.clientId="$AZURE_CLIENT_ID" \
    -Dsk.manifest.url="$MANIFEST_URL" \
    -q

echo
echo "[2/5] Building launcher custom JRE via jlink..."
"$JAVA_HOME/bin/jlink" \
    --module-path "$JAVA_HOME/jmods:launcher/target/dependency" \
    --add-modules java.base,java.net.http,jdk.crypto.ec,java.sql,javafx.controls,javafx.fxml,java.management \
    --output launcher/target/jlink-runtime \
    --strip-debug --no-man-pages --no-header-files

echo
echo "[3/5] Bundling launcher installer..."
mvn -B -pl launcher org.panteleyev:jpackage-maven-plugin:jpackage \
    -Dsk.azure.clientId="$AZURE_CLIENT_ID" -q

echo
echo "[4/5] Building installer custom JRE via jlink..."
"$JAVA_HOME/bin/jlink" \
    --module-path "$JAVA_HOME/jmods:installer/target/dependency" \
    --add-modules java.base,java.net.http,jdk.crypto.ec,java.sql,javafx.controls,javafx.fxml \
    --output installer/target/jlink-runtime \
    --strip-debug --no-man-pages --no-header-files

echo
echo "[5/5] Bundling installer installer..."
mvn -B -pl installer org.panteleyev:jpackage-maven-plugin:jpackage \
    -Dsk.manifest.url="$MANIFEST_URL" -q

echo
echo "=== Done ==="
echo
echo "Output files:"
echo "  launcher/target/dist/"
echo "  installer/target/dist/"
echo
echo "Upload these to wherever your players download from."
