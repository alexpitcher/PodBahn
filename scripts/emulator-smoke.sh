#!/usr/bin/env bash
set -euo pipefail
mkdir -p emulator-evidence
trap 'adb logcat -d -t 1500 > emulator-evidence/logcat.txt || true' EXIT
adb install -r apk/app-debug.apk
adb install -r apk/app-debug-androidTest.apk
adb shell wm density 160
# The one-off "Viewing full screen" bubble would cover the immersive screenshots.
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0

# Keep real-device tests opt-in. This class uses only an in-process HID peer.
adb shell am instrument -w -r -e class org.podbahn.app.CarMediaTest \
  org.podbahn.app.test/androidx.test.runner.AndroidJUnitRunner \
  | tee emulator-evidence/media-test.txt
grep -Eq '^OK \([0-9]+ tests?\)' emulator-evidence/media-test.txt

adb shell am instrument -w -r -e class org.podbahn.app.PlayerStateTest \
  org.podbahn.app.test/androidx.test.runner.AndroidJUnitRunner \
  | tee emulator-evidence/state-test.txt
grep -Eq '^OK \(1 test\)' emulator-evidence/state-test.txt

collect_screenshots() {
  local mode="$1"
  local names="diagnostics player-paused player-playing next-track library-tracks library-albums library-album-tracks selected-track returned failure"
  for name in idle blocked connecting playing library coverflow index unplugged storage failure; do names="$names live-$name"; done
  for name in $names; do
    local file="ui-$mode-$name.png"
    # The failure frame only exists after a failed run, and exec-out does not
    # report a missing file, so ask first.
    adb shell run-as org.podbahn.app /system/bin/ls "files/$file" 2>/dev/null | grep -q "^files/$file" || continue
    # Android 8 only provides test as a shell builtin; run-as cannot exec it.
    # Read the file directly using absolute cat and validate on the host.
    if ! adb exec-out run-as org.podbahn.app /system/bin/cat "files/$file" > "emulator-evidence/$file"; then
      rm -f "emulator-evidence/$file"
    fi
  done
}

for mode in landscape portrait; do
  if [[ "$mode" == landscape ]]; then
    if [[ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" == 26 ]]; then
      adb shell wm size 600x1024
      adb shell settings put system user_rotation 1
    else
      adb shell wm size 1024x600
    fi
  else
    adb shell settings put system user_rotation 0
    adb shell wm size 600x1024
  fi
  adb shell am force-stop org.podbahn.app
  sleep 2
  echo "Running live UI test in $mode"
  adb shell am instrument -w -r -e orientation "$mode" \
    -e class org.podbahn.app.PlayerSmokeTest \
    org.podbahn.app.test/androidx.test.runner.AndroidJUnitRunner \
    | tee "emulator-evidence/$mode-test.txt"
  # The production launcher and controller over a scripted device.
  adb shell am instrument -w -r -e orientation "$mode" \
    -e class org.podbahn.app.LiveFlowTest \
    org.podbahn.app.test/androidx.test.runner.AndroidJUnitRunner \
    | tee "emulator-evidence/$mode-live-test.txt"
  collect_screenshots "$mode"
  # am instrument can exit zero on test failure. Require the runner's actual success summary.
  grep -Eq '^OK \(1 test\)' "emulator-evidence/$mode-test.txt"
  grep -Eq '^OK \([0-9]+ tests\)' "emulator-evidence/$mode-live-test.txt"
  for name in diagnostics player-paused player-playing next-track library-tracks library-albums library-album-tracks selected-track returned live-idle live-blocked live-connecting live-playing live-library live-coverflow live-index live-unplugged live-storage; do
    python3 - "emulator-evidence/ui-$mode-$name.png" <<'PY'
import pathlib, sys
p = pathlib.Path(sys.argv[1])
if not p.is_file() or p.stat().st_size < 24 or p.read_bytes()[:8] != b"\x89PNG\r\n\x1a\n":
    raise SystemExit("Missing or invalid PNG: " + str(p))
PY
  done
done
