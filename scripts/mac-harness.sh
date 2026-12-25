#!/usr/bin/env bash
# Drive a USB iPod from a Mac with PodBahn's own protocol code. See docs/mac-testing.md.
#   bash scripts/mac-harness.sh switch --ejected   leave disk mode (Classic 05ac:1261), then basic check
#   bash scripts/mac-harness.sh basic [--power] [--next]
#   bash scripts/mac-harness.sh read [--albums]
#   bash scripts/mac-harness.sh self-test          no iPod needed
# Never run this with sudo.
set -euo pipefail
cd "$(dirname "$0")/.."

jdk="${JAVA_HOME:-}"
studio="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
if [[ -z $jdk && -d $studio ]]; then jdk="$studio"; fi
javac="${jdk:+$jdk/bin/}javac"
java="${jdk:+$jdk/bin/}java"
out=build/mac-harness
app=app/src/main/java/org/podbahn/app

rm -rf "$out"
mkdir -p "$out"
"$javac" -d "$out" \
  "$app"/{Iap,HidFraming,HidReportLayout,CarLink,CarLibrary,PlayerSession,AccessoryAuth,BootSequence,ClassicSwitch,DemoTransport}.java \
  scripts/mac/MacHarness.java scripts/mac/FakeIpod.java

harness() { "$java" -cp "$out" org.podbahn.app.MacHarness "$@"; }

self_test() {
  local fake=("$java" -cp "$out" org.podbahn.app.FakeIpod) output
  try() { # expected-text ipod-mode disk-argument action...
    local want="$1" mode="$2" disk="$3"; shift 3
    output="$(harness 1261 "${fake[@]}" "$mode" -- "${fake[@]}" usb -- "${fake[@]}" disks $disk -- "$@" || true)"
    grep -qF -- "$want" <<<"$output" || { printf 'FAIL: %s\n%s\n' "$*: expected $want" "$output"; return 1; }
  }
  try "Simple Remote version" ok "" basic --power --next
  try "Configuration 1 -> 2" ok "" switch --ejected
  try "eject the iPod" ok "" switch
  try "external disk is still attached" ok busy switch --ejected
  try "Now playing #0" ok "" read
  try "AUTH_REQUIRED" auth "" basic
  echo "Mac harness self-test OK"
}

case "${1:-}" in
  self-test) self_test; exit ;;
  switch|basic|read) ;;
  *) sed -n "2,7p" "$0"; exit 2 ;;
esac

env="${XDG_CACHE_HOME:-$HOME/.cache}/podbahn/probe-1"
[[ -d $env ]] || { mkdir -p "$(dirname "$env")"; python3 -m venv "$env"; }
python="$env/bin/python"
[[ -x $python ]] || python="$env/Scripts/python.exe"
"$python" -c 'import usb,libusb_package,hid' 2>/dev/null ||
  "$python" -m pip install --disable-pip-version-check pyusb==1.3.1 libusb-package==1.0.30.1 hidapi==0.16.0

pid="${PODBAHN_PID:-1261}"
harness "$pid" "$python" -B scripts/mac/hid_bridge.py "$pid" -- "$python" -B scripts/mac/usb_mode.py "$pid" -- \
  diskutil list external physical -- "$@"
