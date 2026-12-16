#!/usr/bin/env bash
# SK Launch - dev launcher
#
# Usage:   ./start.sh launcher
#          ./start.sh installer
set -euo pipefail

if [[ $# -lt 1 ]]; then
  echo
  echo "Usage:   ./start.sh launcher"
  echo "         ./start.sh installer"
  echo
  echo "First time? See CHECKLIST.md to install Java + Maven."
  exit 1
fi

case "$(echo "$1" | tr '[:upper:]' '[:lower:]')" in
  launcher)
    echo "Starting SK Launch launcher (dev mode)..."
    mvn -B -pl launcher -am javafx:run
    ;;
  installer)
    echo "Starting SK Mod Installer (dev mode)..."
    mvn -B -pl installer -am javafx:run
    ;;
  *)
    echo "Unknown target: $1"
    echo "Expected 'launcher' or 'installer'."
    exit 1
    ;;
esac
