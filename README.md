<p align="center"><img src="brand/podbahn-banner.svg" alt="PodBahn — Classic hardware. Modern roads." width="820"></p>

# PodBahn

PodBahn is a native Android USB accessory for legacy iPods. The goal is to plug a stock iPod into the head unit with one data cable, browse its library and control playback from the car. The iPod owns playback. PodBahn does not scan the disk for music.

**Current build** — the app opens in read-only diagnostics. The player preview and Cover Flow design lab use synthetic data and are silent. Live commands run only through an explicit Android instrumentation test. The test audio path is muted. No stock device has passed physical acceptance yet.

## Start here

| What you have | What to do | What you can verify |
|---|---|---|
| Mac, iPod and cable | [First connection](docs/first-contact.md) | USB detection and advertised interfaces |
| Mac and iPod, going further | [Mac testing](docs/mac-testing.md) | Emulator passthrough, or the protocol code run natively |
| Android Studio and an emulator | [Build and run](docs/development.md) | Player behaviour, navigation and Android media controls |
| Android USB host and iPod | [Direct USB guide](docs/car-usb.md) | Permission, active configuration and optional live remote commands |
| A test result or error | [Acceptance and troubleshooting](docs/hardware-test.md) | The last successful step and what to report |
| Backend source | [Architecture and protocol](docs/architecture.md) | Connection lifecycle, authentication boundary and PCM routing |

## First connection on a Mac

Leave the iPod unplugged. From the repository root in Android Studio's Terminal, run

```bash
bash scripts/first-contact.sh
```

Press Return for the baseline, connect the iPod when prompted, wait for detection and press Return again. Save the report path printed by the script. If Finder mounts the iPod, eject it before disconnecting. This check needs neither an emulator nor an Android device.

## Try the interface

Open the repository root in Android Studio, let Gradle sync, select **app** and run on a landscape emulator. Open **Player preview** for the synthetic library or **Design lab** from the preview for the Cover Flow prototype. Connecting a real iPod does not populate those screens.

The initial target is an Eonon E39X7A at 1024 × 600 and a stock sixth-generation Classic. Android 8.0 is the minimum. The Classic's capacity and firmware should be recorded from the actual unit. Nano 3G, Mini and iPhone 3GS are additional test candidates. The optional storage transition checks Apple USB descriptors as described in the [USB guide](docs/car-usb.md). See the [nano 2G test results](docs/authentication.md) for the limits of accessory control.

## Build and evidence

With JDK 17, Android platform 35 and build-tools 35.0.0 installed, run `bash scripts/verify.sh`. [Android CI](https://github.com/alexpitcher/PodBahn/actions/workflows/ci.yml) publishes the debug app, instrumentation APK, verification reports and Android 8 and 14 emulator evidence. See the [developer guide](docs/development.md) for installation and reproduction.

## Distribution

Read the [third-party notices](THIRD_PARTY_NOTICES.md) and [release checklist](docs/release.md). The project uses licensed portions of arduinaap and oandrew/ipod. No pyPodControl code, Apple firmware, credentials or copyrighted recordings are bundled. Keep personal device traces out of public issues.

[Brand assets](brand/) · Independent project with no affiliation to Apple, BMW or Eonon.
