#!/usr/bin/env bash
# Experimental: give an Android Studio emulator a USB iPod. See docs/mac-testing.md.
#   bash scripts/mac-emulator.sh setup          once, iPod unplugged
#   bash scripts/mac-emulator.sh start [PID]    PID is the four hex digits after 05ac:
#   bash scripts/mac-emulator.sh report         redacted guest USB state
# Never run this with sudo. It does not detach drivers, mount or eject anything.
set -euo pipefail
cd "$(dirname "$0")/.."

default_sdk="$HOME/Library/Android/sdk"
[[ -d $default_sdk ]] || default_sdk="$HOME/AppData/Local/Android/Sdk"  # Windows default, via git-bash's $HOME
sdk="${ANDROID_HOME:-$default_sdk}"
avd=podbahn-usb
port=5580
serial=emulator-$port
log="${TMPDIR:-/tmp}/podbahn-emulator.log"
export MSYS_NO_PATHCONV=1

die() { echo "$*" >&2; exit 1; }
tool() { local p; for p in "$sdk/$1" "$sdk/$1.exe" "$sdk/$1.bat"; do [[ -f $p ]] && { echo "$p"; return; }; done; die "Missing $sdk/$1 (set ANDROID_HOME, or install it in SDK Manager)"; }
adb_() { "$(tool platform-tools/adb)" -s "$serial" "$@"; }

running() { [[ "$(adb_ get-state 2>/dev/null || true)" == device ]]; }

wait_boot() {
  local i
  for i in $(seq 150); do
    [[ "$(adb_ shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]] && return
    sleep 2
  done
  die "Emulator did not finish booting. See $log"
}

# boot [extra emulator flags]
boot() {
  running && die "$serial is already running. Close it first."
  nohup "$(tool emulator/emulator)" -avd "$avd" -port "$port" -writable-system -selinux permissive -no-snapshot "$@" >"$log" 2>&1 &
  echo "Starting $avd (log: $log)"
  sleep 5
  kill -0 $! 2>/dev/null || { tail -20 "$log"; die "Emulator exited."; }
  wait_boot
}

has_usb_host() { adb_ shell pm list features | tr -d '\r' | grep -qx 'feature:android.hardware.usb.host'; }

root_remount() {
  adb_ root >/dev/null; sleep 3; adb_ wait-for-device
  adb_ remount
}

setup() {
  local arch abi image
  arch="$(uname -m)"
  case "$arch" in arm64|aarch64) abi=arm64-v8a ;; *) abi=x86_64 ;; esac
  image="system-images;android-34;google_apis;$abi"
  if ! "$(tool emulator/emulator)" -list-avds | tr -d '\r' | grep -qx "$avd"; then
    [[ -d "$sdk/system-images/android-34/google_apis/$abi" ]] ||
      die "Install the image first. Android Studio > SDK Manager > SDK Platforms > Show Package Details > Android 14 > Google APIs $abi (not Google Play)."
    echo no | "$(tool cmdline-tools/latest/bin/avdmanager)" create avd -n "$avd" -k "$image" -d pixel_c
  fi
  boot
  if ! has_usb_host; then
    local xml=build/android.hardware.usb.host.xml
    mkdir -p build
    printf '<permissions>\n    <feature name="android.hardware.usb.host"/>\n</permissions>\n' >"$xml"
    root_remount
    # The first remount only disables verity; a reboot makes /system writable.
    adb_ reboot; sleep 5; adb_ wait-for-device; wait_boot
    root_remount
    adb_ push "$xml" /system/etc/permissions/android.hardware.usb.host.xml
    adb_ reboot; sleep 5; adb_ wait-for-device; wait_boot
    has_usb_host || die "usb.host feature still missing after reboot."
  fi
  adb_ shell sync
  adb_ emu kill >/dev/null
  echo "Setup complete: USB host feature present. Next: bash scripts/mac-emulator.sh start <PID>"
}

start() {
  local pid="${1:-}"
  if [[ -n $pid ]]; then
    [[ $pid =~ ^[0-9a-fA-F]{4}$ ]] || die "PID must be four hex digits, for example the value after 05ac: in the Mac report."
    boot -usb-passthrough "vendorid=0x05ac,productid=0x$pid"
  else
    boot
  fi
  has_usb_host || die "usb.host feature missing. Run setup again."
  echo "Building and installing"
  ./gradlew -q :app:assembleDebug :app:assembleDebugAndroidTest
  adb_ install -r app/build/outputs/apk/debug/app-debug.apk
  adb_ install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
  adb_ shell am start -n org.podbahn.app/.PlayerActivity >/dev/null
  echo "Ready on $serial. In Android Studio pick it from the device list."
}

report() {
  running || die "$serial is not running."
  echo "commit $(git rev-parse --short HEAD)"
  echo "-- features"; adb_ shell pm list features | grep -i usb || true
  echo "-- selinux $(adb_ shell getenforce | tr -d '\r')"
  # Only Apple and hub lines: no serial numbers or names.
  echo "-- guest lsusb"; adb_ shell lsusb | grep -Ei '05ac|1d6b' || echo "no Apple or hub device"
  echo "-- emulator USB messages (review before sharing)"
  grep -iE 'usb|libusb' "$log" | grep -vi serial | sed "s|$HOME|~|g" | tail -20 || true
}

case "${1:-}" in
  setup) setup ;;
  start) shift; start "$@" ;;
  report) report ;;
  *) sed -n '2,6p' "$0"; exit 2 ;;
esac
