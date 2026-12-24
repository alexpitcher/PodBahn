#!/usr/bin/env bash
set -euo pipefail
mkdir -p emulator-evidence
trap 'adb logcat -d -t 1500 > emulator-evidence/logcat.txt || true' EXIT
adb install -r apk/app-debug.apk
adb shell wm size 1024x600
adb shell wm density 160
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
adb shell am start -W -n org.podbahn.app/.MainActivity
snapshot() {
  local name="$1"
  adb shell uiautomator dump /sdcard/podbahn.xml >/dev/null
  adb pull /sdcard/podbahn.xml "emulator-evidence/$name.xml" >/dev/null
  adb exec-out screencap -p > "emulator-evidence/$name.png"
}
tap_text() {
  local label="$1" xml="$2"
  read -r x y < <(python3 - "$label" "$xml" <<'PY'
import sys,xml.etree.ElementTree as ET,re
for n in ET.parse(sys.argv[2]).iter('node'):
    if n.get('text')==sys.argv[1] and n.get('clickable')=='true':
        x1,y1,x2,y2=map(int,re.findall(r'\d+',n.get('bounds')))
        print((x1+x2)//2,(y1+y2)//2)
        break
else: raise SystemExit("Missing clickable control: "+sys.argv[1])
PY
)
  adb shell input tap "$x" "$y"
  sleep 1
}
snapshot diagnostics
grep -q 'Waiting for an iPod' emulator-evidence/diagnostics.xml
tap_text 'Player preview' emulator-evidence/diagnostics.xml
snapshot player-paused
grep -q 'DEMO · NO AUDIO' emulator-evidence/player-paused.xml
grep -q 'text="Northbound"' emulator-evidence/player-paused.xml
tap_text Play emulator-evidence/player-paused.xml
snapshot player-playing
grep -q 'PLAYING (SIMULATED)' emulator-evidence/player-playing.xml
tap_text Next emulator-evidence/player-playing.xml
snapshot next-track
grep -q 'NOW PLAYING · 2 / 5' emulator-evidence/next-track.xml
tap_text 'Last Exit' emulator-evidence/next-track.xml
snapshot selected-track
grep -q 'NOW PLAYING · 5 / 5' emulator-evidence/selected-track.xml
adb shell wm size 600x1024
sleep 2
snapshot portrait
grep -q 'DEMO · NO AUDIO' emulator-evidence/portrait.xml
tap_text 'USB diagnostics' emulator-evidence/portrait.xml
snapshot returned
grep -q 'Waiting for an iPod' emulator-evidence/returned.xml
