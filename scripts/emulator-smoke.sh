#!/usr/bin/env bash
set -euo pipefail
mkdir -p emulator-evidence
trap 'adb logcat -d -t 1500 > emulator-evidence/logcat.txt || true' EXIT
adb install -r apk/app-debug.apk
adb install -r apk/app-debug-androidTest.apk
adb shell wm density 160
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0

collect_screenshots() {
  local mode="$1"
  for name in diagnostics player-paused player-playing next-track selected-track returned; do
    local file="ui-$mode-$name.png"
    if adb shell run-as org.podbahn.app test -s "files/$file"; then
      adb exec-out run-as org.podbahn.app cat "files/$file" > "emulator-evidence/$file"
    fi
  done
}

for mode in landscape portrait; do
  if [[ "$mode" == landscape ]]; then
    adb shell wm size 1024x600
  else
    adb shell wm size 600x1024
  fi
  adb shell am force-stop org.podbahn.app
  sleep 2
  echo "Running live UI test in $mode"
  adb shell am instrument -w -r -e orientation "$mode" \
    -e class org.podbahn.app.PlayerSmokeTest \
    org.podbahn.app.test/androidx.test.runner.AndroidJUnitRunner \
    | tee "emulator-evidence/$mode-test.txt"
  collect_screenshots "$mode"
  # am instrument can exit zero on test failure. Require the runner's actual success summary.
  grep -Eq '^OK \(1 test\)' "emulator-evidence/$mode-test.txt"
  for name in diagnostics player-paused player-playing next-track selected-track returned; do
    test -s "emulator-evidence/ui-$mode-$name.png"
  done
done
