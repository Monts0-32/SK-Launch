#!/usr/bin/env bash
# SK Launch - build installers (Linux/Mac)
#
# Usage:   ./build-installers.sh <AZURE_CLIENT_ID> <MANIFEST_URL>
#
# Produces two .msi/.dmg/.deb installers:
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

AZURE_CLIENT_ID="$1"
MANIFEST_URL="$2"

echo
echo "=== SK Launch installer build ==="
echo "  Azure client id : $AZURE_CLIENT_ID"
echo "  Manifest URL    : $MANIFEST_URL"
echo

echo "[1/3] Compiling..."
mvn -B clean package \
    -Dsk.azure.clientId="$AZURE_CLIENT_ID" \
    -Dsk.manifest.url="$MANIFEST_URL"

echo
echo "[2/3] Bundling launcher installer..."
mvn -B -pl launcher org.panteleyev:jpackage-maven-plugin:jlink \
    -Dsk.azure.clientId="$AZURE_CLIENT_ID"
mvn -B -pl launcher org.panteleyev:jpackage-maven-plugin:jpackage \
    -Dsk.azure.clientId="$AZURE_CLIENT_ID"

echo
echo "[3/3] Bundling installer..."
mvn -B -pl installer org.panteleyev:jpackage-maven-plugin:jlink \
    -Dsk.manifest.url="$MANIFEST_URL"
mvn -B -pl installer org.panteleyev:jpackage-maven-plugin:jpackage \
    -Dsk.manifest.url="$MANIFEST_URL"

echo
echo "=== Done ==="
echo
echo "Output files:"
echo "  launcher/target/dist/"
echo "  installer/target/dist/"
echo
echo "Upload these to wherever your players download from."
