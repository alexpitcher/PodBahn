<p align="center"><img src="brand/podbahn-banner.svg" alt="PodBahn — Classic hardware. Modern roads." width="820"></p>

# PodBahn

Native legacy iPod accessory integration for Android head units. The physical iPod owns playback and its library; PodBahn is the accessory, not a USB-drive music player.

**Current status: diagnostics, offline player and opt-in car backend tests.** See [car USB testing](docs/car-usb.md) for the separate instrumentation path. Enumerates USB descriptors, reads the active configuration and available HID report layouts, and exports a redacted report. A transport-neutral iAP1 command codec and session drive a synthetic demo device (no audio). Real USB HID transport, authentication, audio routing and device compatibility still require validation.

## Build

Install JDK 17 and Android SDK 35. The checked-in Gradle wrapper downloads the checksum-pinned Gradle version in `gradle/wrapper/gradle-wrapper.properties`. From the repository root:

```sh
bash scripts/verify.sh
```

CI runs the same verification script and uploads the debug APK, SHA-256 checksum and test/lint reports. CI uses public GitHub-hosted runners. Install the APK on a parked head unit using Android's standard installer or `adb install -r app/build/outputs/apk/debug/app-debug.apk`. No root is needed for enumeration. Android 8.0+ is the initial baseline; Android 14 / 1024×600 is the first target, not a dependency.

## Preview in Android Studio

Clone the repo in Android Studio using Get from VCS, then open the repository root as a Gradle project (JDK 17, checked-in wrapper, SDK 35). Run the app on an emulator or Android device, then tap **Player preview**. The demo uses synthetic metadata and protocol replies; play/pause, previous/next, indexed library reads, and track selection exercise the iAP command layer without a physical iPod. Tap **Library** to browse tracks, albums or artists; tap a track to return to Now playing. The mini player can pause/resume while browsing. Returning to Library retains the selected category. No music is played. A landscape 1024×600 emulator is the design target.

### Edit the Compose UI

1. Pull the latest changes in Android Studio (Git → Pull), then choose Sync Project with Gradle Files if prompted.
2. Open `app/src/main/java/org/podbahn/app/ui/PlayerScreen.kt`. Switch to **Split** or **Design** in the editor to see the Eonon player, portrait, and Eonon library Compose previews. **Interactive** mode lets you try preview-only controls without an emulator.
3. Open `ui/DiagnosticsScreen.kt` to edit the USB connection screen and `ui/PodBahnTheme.kt` for the colour palette. The Java protocol files are independent of these composables.
4. Use the green Run button to install the actual application on the Eonon emulator. The in-app demo still exercises the iAP codec, HID framing and session, unlike the design-time interactive preview.

UI tests use Compose semantics and actual injected touch gestures; Android 8 and Android 14 still run in landscape and portrait.

## First hardware test

1. Open PodBahn with no iPod connected.
2. Plug a stock iPod Classic into a full-data USB port. Press Refresh if needed.
3. Select the Apple USB device to grant access. The background inspection attempts standard read-only USB requests for the active configuration and HID report sizes.
4. Wait until inspection completes, then share the redacted report. No serial numbers, music metadata or files are read. If a HID query is denied, that result is useful too; don't force an interface claim.
5. Follow [the hardware test plan](docs/hardware-test.md) before attempting iAP configuration switching.

## Architecture and scope

- [Architecture and dependency evaluation](docs/architecture.md)
- [Hardware verification](docs/hardware-test.md)
- [Brand assets](brand/)
- [Public release checklist](docs/release.md)

See [third-party notices](THIRD_PARTY_NOTICES.md) for the licensed arduinaap port. Do not copy pyPodControl code until upstream redistribution terms are established. No shipped certificates, keys, copyrighted audio, Apple firmware or proprietary resources. Android's public USB and audio APIs are preferred; no filesystem playback fallback. The original iPod firmware and storage remain untouched by the diagnostic APK.

No affiliation with Apple, BMW or Eonon.
