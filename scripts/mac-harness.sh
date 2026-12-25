#!/usr/bin/env bash
# Drive a USB iPod from a Mac with PodBahn's own protocol code. See docs/mac-testing.md.
#   bash scripts/mac-harness.sh switch --ejected   leave disk mode (Classic 05ac:1261), then basic check
#   bash scripts/mac-harness.sh basic [--power] [--next]
#   bash scripts/mac-harness.sh read [--albums]
#   bash scripts/mac-harness.sh self-test          no iPod needed
# Never run this with sudo.
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ ${1:-} == self-test ]]; then
  # The offline checks are portable Python; see scripts/test_harness.py.
  for python_cmd in python3 python; do
    if "$python_cmd" -c 'import sys' >/dev/null 2>&1; then exec "$python_cmd" -B scripts/test_harness.py; fi
  done
  echo "Python 3 required" >&2; exit 1
fi

# Refuse a wrong identity before compiling, installing or touching anything.
pid="${PODBAHN_PID:-1261}"
[[ $pid =~ ^[0-9a-fA-F]{4}$ ]] || { echo "PODBAHN_PID must be four hex digits" >&2; exit 2; }
if [[ ${1:-} == switch && $pid != 1261 ]]; then
  echo "switch is for the iPod Classic (05ac:1261) only; read and basic work for other models" >&2; exit 2
fi

jdk="${JAVA_HOME:-}"
studio="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
if [[ -z $jdk && -d $studio ]]; then jdk="$studio"; fi
javac="${jdk:+$jdk/bin/}javac"
java="${jdk:+$jdk/bin/}java"
out=build/mac-harness
app=app/src/main/java/org/podbahn/app

rm -rf "$out"
mkdir -p "$out"
files=()
while read -r name; do files+=("$app/${name%$'\r'}.java"); done < scripts/mac/sources.txt

"$javac" -d "$out" "${files[@]}" scripts/mac/MacHarness.java scripts/mac/FakeIpod.java

harness() { "$java" -cp "$out" org.podbahn.app.MacHarness "$@"; }

case "${1:-}" in
  switch|basic|read) ;;
  *) sed -n "2,7p" "$0"; exit 2 ;;
esac

env="${XDG_CACHE_HOME:-$HOME/.cache}/podbahn/probe-1"
[[ -d $env ]] || { mkdir -p "$(dirname "$env")"; python3 -m venv "$env"; }
python="$env/bin/python"
[[ -x $python ]] || python="$env/Scripts/python.exe"
"$python" -c 'import usb,libusb_package,hid' 2>/dev/null ||
  "$python" -m pip install --disable-pip-version-check pyusb==1.3.1 libusb-package==1.0.30.1 hidapi==0.16.0

harness "$pid" "$python" -B scripts/mac/hid_bridge.py "$pid" -- "$python" -B scripts/mac/usb_mode.py "$pid" -- \
  diskutil list external physical -- "$@"
