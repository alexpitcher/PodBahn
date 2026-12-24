<p align="center"><img src="brand/podbahn-banner.svg" alt="PodBahn — Classic hardware. Modern roads." width="820"></p>

# PodBahn

Native legacy iPod accessory integration for Android head units. The physical iPod owns playback and its library; PodBahn is the accessory, not a USB-drive music player.

**Current status: diagnostic prototype (0.1.0).** Enumerates USB configurations, interfaces and endpoints, requests permission to read descriptors and exports a redacted diagnostic report. It does not yet negotiate iAP, authenticate, stream audio, or operate an iPod. No hardware compatibility is claimed.

## Build

Install JDK 17, Android SDK 35 and Gradle 8.10.2. From the repository root:

```sh
bash scripts/verify.sh
```

CI runs the same verification script and uploads the debug APK, SHA-256 checksum and test/lint reports. See [CI runners and fallback](docs/ci-runners.md). Install the APK on a parked head unit using Android's standard installer or `adb install -r app/build/outputs/apk/debug/app-debug.apk`. No root is needed for enumeration. Android 8.0+ is the initial baseline; Android 14 / 1024×600 is the first target, not a dependency.

## First hardware test

1. Open PodBahn with no iPod connected.
2. Plug a stock iPod Classic into a full-data USB port. Press Refresh if needed.
3. Select the Apple USB device to grant access and inspect raw descriptors.
4. Share the redacted report. No serial numbers, music metadata or files are read.
5. Follow [the hardware test plan](docs/hardware-test.md) before attempting iAP configuration switching.

## Architecture and scope

- [Architecture and dependency evaluation](docs/architecture.md)
- [Hardware verification](docs/hardware-test.md)
- [Brand assets](brand/)
- [Public release checklist](docs/release.md)

Do not copy pyPodControl code until upstream redistribution terms are established. No shipped certificates, keys, copyrighted audio, Apple firmware or proprietary resources. Android's public USB and audio APIs are preferred; no filesystem playback fallback. The original iPod firmware and storage remain untouched by the diagnostic APK.

No affiliation with Apple, BMW or Eonon.
