#!/usr/bin/env bash
# Shared build gate for hosted Actions, dedicated runners, Jenkins and local developers.
set -euo pipefail
cd "$(dirname "$0")/.."
command -v gradle >/dev/null || { echo "Gradle 8.10.2 is required" >&2; exit 1; }
version="$(gradle --version)"
printf '%s\n' "$version"
grep -q '^Gradle 8\.10\.2$' <<<"$version" || { echo "Expected Gradle 8.10.2" >&2; exit 1; }
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$sdk" || ! -f "$sdk/platforms/android-35/android.jar" ]]; then
  echo "Set ANDROID_HOME to an SDK containing Android platform 35." >&2
  exit 1
fi
signer="$sdk/build-tools/35.0.0/apksigner"
[[ -x "$signer" ]] || { echo "Android build-tools 35.0.0 required" >&2; exit 1; }
gradle --no-daemon --stacktrace :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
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
