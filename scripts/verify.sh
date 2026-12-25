#!/usr/bin/env bash
# Shared build gate for hosted Actions, dedicated runners, Jenkins and local developers.
set -euo pipefail
cd "$(dirname "$0")/.."
bash -n scripts/first-contact.sh
if command -v python3 >/dev/null; then
  python3 -B -m unittest discover -s scripts -p test_ipod_probe.py
fi
gradle_cmd=./gradlew
# The wrapper properties are the single source of truth; Android Studio can update them.
wrapper=gradle/wrapper/gradle-wrapper.properties
distribution="$(sed -n 's/^distributionUrl=//p' "$wrapper")"
expected="$(printf '%s\n' "$distribution" | tr -d '\\' | sed -nE 's@^https://services\.gradle\.org/distributions/gradle-([0-9]+\.[0-9]+(\.[0-9]+)?)-bin\.zip$@\1@p')"
checksum="$(sed -n 's/^distributionSha256Sum=//p' "$wrapper")"
[[ -n "$expected" && "$checksum" =~ ^[0-9a-fA-F]{64}$ ]] || { echo "Expected an official, checksum-pinned Gradle binary distribution" >&2; exit 1; }
version="$("$gradle_cmd" --version)"
printf '%s\n' "$version"
grep -Fxq "Gradle $expected" <<<"$version" || { echo "Expected Gradle $expected" >&2; exit 1; }
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$sdk" || ! -f "$sdk/platforms/android-35/android.jar" ]]; then
  echo "Set ANDROID_HOME to an SDK containing Android platform 35." >&2
  exit 1
fi
signer="$sdk/build-tools/35.0.0/apksigner"
[[ -x "$signer" ]] || { echo "Android build-tools 35.0.0 required" >&2; exit 1; }
"$gradle_cmd" --no-daemon --stacktrace :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest
apk=app/build/outputs/apk/debug/app-debug.apk
test -s "$apk"
"$signer" verify --verbose "$apk"
(
  cd "$(dirname "$apk")"
  if command -v sha256sum >/dev/null; then sha256sum app-debug.apk > app-debug.apk.sha256
  else shasum -a 256 app-debug.apk > app-debug.apk.sha256
  fi
)
echo "Verified debug APK: $apk"
