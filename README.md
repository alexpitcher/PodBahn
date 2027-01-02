<p align="center"><img src="brand/podbahn-banner.svg" alt="PodBahn — Classic hardware. Modern roads." width="820"></p>

# PodBahn

PodBahn is a native Android USB accessory for legacy iPods. The goal is to plug a stock iPod into the head unit with one data cable, browse its library and control playback from the car. The iPod owns playback. PodBahn does not scan the disk for music.

**Current build** — PodBahn opens as the player. Plug in an iPod, allow USB access and it shows the real track, with play/pause, previous, next, seek, library, Cover Flow and USB audio. The Android app has been tested against a scripted iPod only: **no physical iPod or head unit has run the app yet.** Separate bench tools have talked to real iPods, including a Classic, and found that they refuse library access without accessory authentication.

![Cover Flow with an album in the centre and others angled either side](docs/screenshots/cover-flow.png)
*Cover Flow in PodBahn 0.1.0 on an Android 14 emulator. The iPod, its library and the playback are simulated.*

## First time with your iPod

On a Mac, from this folder:

```bash
bash scripts/connect.sh
```

In Android Studio it is also the run configuration **Connect iPod (Mac)**. It finds the iPod, asks you to eject it, tries the app in an emulator and, if macOS will not let the emulator have the device, offers a protocol check that runs on the Mac itself. It tells you which of those actually worked. See [Mac testing](docs/mac-testing.md).

On an Android device or head unit: install, plug the iPod in, allow the two prompts (USB, then audio, which Android calls recording). If the screen says to eject storage, do that in Android's storage settings and press Retry. **Debug** in the top right has a report you can share; it holds stages and errors, not serial numbers or your music.

## What is and is not proven

| | State |
|---|---|
| Connect, permission, now playing, controls, seek, library, Cover Flow, detach and replug | Pass on an emulator against a scripted iPod |
| Real iPod: identification and remote control | Classic and nano 2G over WSL: Extended Interface refused without authentication, so no tracks, browsing or seek. Classic plays and pauses from the Simple Remote; nano playback not confirmed. [Details](docs/authentication.md) |
| Real iPod: sound | Classic and nano 2G: USB audio captured without authentication was silent. The screen says "Control only", with the reason, when no audio route exists |
| Real iPod: seek | Untested, and may be refused: other implementations require accessory authentication for it. The bar then stops being draggable |
| Mac USB passthrough to the emulator | Untested on macOS. On Windows, the storage-mode switch fails over QEMU's USB passthrough; [details](docs/windows-emulator-passthrough.md) |
| Playback with another app in front | Not supported; Android silences the capture in the background |
| iPods that demand authentication | Not supported. The app is meant to say so, but would probably report a Classic as failing to connect |
| Eonon head unit, BMW buttons, ignition cycles | Untested |

## Start here

| What you have | What to do | What you can verify |
|---|---|---|
| Mac, iPod and cable | [Mac testing](docs/mac-testing.md) | Detection, emulator passthrough, or the protocol code run natively |
| Android Studio and an emulator | [Build and run](docs/development.md) | The whole player, with the built-in demo |
| Android USB host and iPod | [Direct USB guide](docs/car-usb.md) | The app itself, plus optional engineering tests |
| A test result or error | [Acceptance and troubleshooting](docs/hardware-test.md) | The last successful step and what to report |
| Backend source | [Architecture and protocol](docs/architecture.md) | Connection lifecycle, authentication boundary and PCM routing |

## Try the interface without an iPod

Open the repository root in Android Studio, let Gradle sync, select **app** and run on a landscape emulator. Press **Try the demo**. It is labelled as a demo, makes no sound and is never mixed with a connected iPod.

The initial target is an Eonon E39X7A at 1024 × 600 and a stock sixth-generation Classic. Android 8.0 is the minimum. The Classic's capacity and firmware should be recorded from the actual unit. Nano 3G, Mini and iPhone 3GS are additional test candidates. The explicit engineering storage transition checks Apple USB descriptors (the automatic launcher remains Classic-only) as described in the [USB guide](docs/car-usb.md). See the [nano 2G test results](docs/authentication.md) for the limits of accessory control.

## Build and evidence

With JDK 17, Android platform 35 and build-tools 35.0.0 installed, run `bash scripts/verify.sh`. [Android CI](https://github.com/alexpitcher/PodBahn/actions/workflows/ci.yml) publishes the debug app, instrumentation APK, verification reports and Android 8 and 14 emulator evidence. See the [developer guide](docs/development.md) for installation and reproduction.

## Distribution

Read the [third-party notices](THIRD_PARTY_NOTICES.md) and [release checklist](docs/release.md). The project uses licensed portions of arduinaap and oandrew/ipod. No pyPodControl code, Apple firmware, credentials or copyrighted recordings are bundled. Keep personal device traces out of public issues.

[Brand assets](brand/) · Independent project with no affiliation to Apple, BMW or Eonon.
