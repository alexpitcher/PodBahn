<p align="center"><img src="brand/podbahn-banner.svg" alt="PodBahn — Classic hardware. Modern roads." width="820"></p>

# PodBahn

Native legacy iPod accessory integration for Android head units. The physical iPod owns playback and its library; PodBahn is the accessory, not a USB-drive music player.

**Current status: diagnostic + offline player preview.** Enumerates USB descriptors and exports a redacted report. A transport-neutral iAP1 command codec and session drive a synthetic demo device (no audio). Real USB HID transport, authentication, audio routing and device compatibility still require validation.

## Build

Install JDK 17 and Android SDK 35. The checked-in Gradle wrapper downloads pinned Gradle 8.10.2. From the repository root:

```sh
bash scripts/verify.sh
```

CI runs the same verification script and uploads the debug APK, SHA-256 checksum and test/lint reports. CI uses public GitHub-hosted runners. Install the APK on a parked head unit using Android's standard installer or `adb install -r app/build/outputs/apk/debug/app-debug.apk`. No root is needed for enumeration. Android 8.0+ is the initial baseline; Android 14 / 1024×600 is the first target, not a dependency.

## Preview in Android Studio

Clone the repo in Android Studio using Get from VCS, then open the repository root as a Gradle project (JDK 17, checked-in wrapper, SDK 35). Run the app on an emulator or Android device, then tap **Player preview**. The demo uses synthetic metadata and protocol replies; play/pause, previous/next and track selection actually exercise the iAP command layer without a physical iPod. No music is played. A landscape 1024×600 emulator is the design target.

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

See [third-party notices](THIRD_PARTY_NOTICES.md) for the licensed arduinaap port. Do not copy pyPodControl code until upstream redistribution terms are established. No shipped certificates, keys, copyrighted audio, Apple firmware or proprietary resources. Android's public USB and audio APIs are preferred; no filesystem playback fallback. The original iPod firmware and storage remain untouched by the diagnostic APK.

No affiliation with Apple, BMW or Eonon.
