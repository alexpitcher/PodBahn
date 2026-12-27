#!/usr/bin/env bash
set -euo pipefail
mkdir -p emulator-evidence
# Streamed, not dumped at the end: a cancelled job or a frozen device still leaves a log to upload.
adb logcat -v time > emulator-evidence/logcat.txt 2>/dev/null &
logger=$!
trap 'kill "$logger" 2>/dev/null || true' EXIT
adb install -r apk/app-debug.apk
adb install -r apk/app-debug-androidTest.apk
adb shell wm density 160
# The one-off "Viewing full screen" bubble would cover the immersive screenshots.
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0

# A test that never returns must not use up the job without saying where it stopped.
instrument() {
  local out="$1" status=0; shift
  timeout -k 10 420 adb shell am instrument -w -r "$@" org.podbahn.app.test/androidx.test.runner.AndroidJUnitRunner \
    | tee "emulator-evidence/$out" || status=$?
  if [[ $status == 124 || $status == 137 ]]; then
    echo "Instrumentation hung: $out" >&2
    timeout -k 5 30 adb exec-out screencap -p > "emulator-evidence/hang.png" || true
    timeout -k 5 30 adb root >/dev/null 2>&1 && sleep 5 || true
    timeout -k 5 30 adb shell 'kill -3 $(pidof org.podbahn.app)' || true
    sleep 8
    timeout -k 5 30 adb shell 'cat $(ls -t /data/anr/* | head -1)' > "emulator-evidence/hang-threads.txt" || true
    grep -A40 -E '^"(main|Instr)' "emulator-evidence/hang-threads.txt" | head -120 || true
    timeout -k 5 30 adb logcat -d -s PodBahn:I TestRunner:I AndroidRuntime:E Choreographer:I | tail -80 || true
    ls emulator-evidence
  fi
  return $status
}

# Keep real-device tests opt-in. This class uses only an in-process HID peer.
instrument media-test.txt -e class org.podbahn.app.CarMediaTest
grep -Eq '^OK \([0-9]+ tests?\)' emulator-evidence/media-test.txt

instrument state-test.txt -e class org.podbahn.app.PlayerStateTest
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
  instrument "$mode-test.txt" -e orientation "$mode" -e class org.podbahn.app.PlayerSmokeTest
  # The production launcher and controller over a scripted device.
  instrument "$mode-live-test.txt" -e orientation "$mode" -e class org.podbahn.app.LiveFlowTest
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
