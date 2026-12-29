#!/usr/bin/env bash
# Takes the README's Cover Flow picture on a running emulator: the real app, browsing a scripted iPod.
# Uses the existing test; only the display is larger, at the head unit's shape.
set -euo pipefail
out="${1:-docs/screenshots}"
test_name=org.podbahn.app.LiveFlowTest#coverFlowBrowsingLeavesPlaybackAlone
mkdir -p "$out"
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
# The head unit's 1024x600 dp layout with more detail. The emulator allows no wider than 1920, and one pixel less in
# height keeps it below 600 dp, where Android 14 would add the tablet taskbar.
adb shell wm size 1920x1124
adb shell wm density 300
adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural
sleep 3
log="$(mktemp)"
timeout -k 10 420 adb shell am instrument -w -r -e orientation landscape -e class "$test_name" \
  org.podbahn.app.test/androidx.test.runner.AndroidJUnitRunner | tee "$log"
# am instrument can exit zero on test failure.
grep -Eq '^OK \(1 test\)' "$log"
adb exec-out run-as org.podbahn.app cat files/ui-landscape-live-coverflow.png > "$out/cover-flow.png"
python3 - "$out/cover-flow.png" <<'PY'
import struct, sys
data = open(sys.argv[1], "rb").read()
size = struct.unpack(">II", data[16:24])
print(sys.argv[1], size)
if data[:8] != b"\x89PNG\r\n\x1a\n" or size != (1920, 1124):
    raise SystemExit("Not a 1920x1124 PNG")
PY
