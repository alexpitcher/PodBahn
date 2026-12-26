#!/usr/bin/env bash
# Guided first connection from a Mac. See docs/mac-testing.md. Never run with sudo.
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ $EUID -eq 0 ]]; then echo "Do not run this with sudo." >&2; exit 2; fi
if [[ -z ${JAVA_HOME:-} && -d "/Applications/Android Studio.app/Contents/jbr/Contents/Home" ]]; then
  export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
fi
exec python3 -B scripts/mac_connect.py "$@"
