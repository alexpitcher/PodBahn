# Build, run and review PodBahn

[Home](../README.md) · [Architecture](architecture.md) · [Hardware tests](car-usb.md)

## Open the project

1. In Android Studio open the repository root containing `settings.gradle`, `gradlew` and `app`. Pull updates before starting a test. Record `git rev-parse --short HEAD`.
2. Use JDK 17 for Gradle to match CI. In SDK Manager install Android SDK Platform 35, build-tools 35.0.0 and platform-tools. For local emulation also install Android Emulator and an API 34 system image appropriate for your Mac or PC.
3. Sync Gradle. Select the **app** run configuration and a running virtual device. The project builds against API 35 and supports API 26 and later.
4. For the head unit layout use a landscape tablet profile approximating 1024 × 600 at 160 dpi. The profile can reproduce screen geometry. It cannot emulate the Eonon USB stack, firmware or steering wheel electronics.
5. Run the app. It opens on the player, waiting for an iPod. Press **Try the demo**, then exercise the transport, seek bar, **Library** and **Cover Flow**. Tap the centre sleeve to open its tracks. **Debug** opens the USB inspection screen.

### Edit the Compose UI

The source lives in [the UI package](../app/src/main/java/org/podbahn/app/ui/). In Android Studio press Shift twice and search by filename.

| File | Purpose |
|---|---|
| `PlayerScreen.kt` | Connection states, player, library and Compose previews |
| `CoverFlow.kt` | Cover Flow and its album index |
| `DiagnosticsScreen.kt` | Debug screen |
| `Aluminium.kt` | Shared finishes, transport panel, progress groove, index rows and sleeve art |
| `PodBahnTheme.kt` | Colours and type |

The live connection is `LiveController`, one per process. Everything it needs from Android is behind `Hardware`, which the emulator tests replace with `ScriptedHardware` and the shared `ScriptedIpod` (`app/src/testShared`).

For a file containing previews, use **Split** or **Design** and rebuild if prompted. Interactive Preview uses preview data. The running player uses the simulated transport. Neither verifies physical hardware.

## Command-line build

On macOS, substitute the SDK path shown in Android Studio if yours differs.

```bash
export ANDROID_HOME="$HOME/Library/Android/sdk"
export PATH="$ANDROID_HOME/platform-tools:$PATH"
java -version
adb version
bash scripts/verify.sh
```

On Windows run the same script from Git Bash with `ANDROID_HOME` pointing at the SDK, for example `C:/Users/you/AppData/Local/Android/Sdk`.

[verify.sh](../scripts/verify.sh) checks the first-contact launcher syntax, runs Python tests when Python 3 is available, checks the pinned Gradle distribution and SDK tools, runs JVM tests and lint, builds both APKs, verifies the debug APK signature and writes its SHA-256 checksum. It does not launch an emulator.

For faster feedback while developing, use one of these commands.

```bash
./gradlew :app:testDebugUnitTest --tests org.podbahn.app.CarLinkTest
./gradlew :app:lintDebug
python3 -B -m unittest discover -s scripts -p test_ipod_probe.py
```

The parser fuzz tests run 20,000 seeded inputs each. For a longer run set the count:

```bash
PODBAHN_FUZZ=5000000 ./gradlew :app:testDebugUnitTest --tests org.podbahn.app.ParserFuzzTest --rerun
```

## Install matching packages

Check `adb devices -l` first. Select one device with `ANDROID_SERIAL` if needed. For a local build run `./gradlew :app:installDebug :app:installDebugAndroidTest`. Alternatively download and extract **PodBahn-debug** and **PodBahn-instrumentation** from the same [CI run](https://github.com/alexpitcher/PodBahn/actions/workflows/ci.yml). From the directory containing both APKs and the checksum on macOS, run the following commands.

```bash
shasum -a 256 -c app-debug.apk.sha256
adb install -r app-debug.apk
adb install -r app-debug-androidTest.apk
adb shell pm list instrumentation
```

A debug signature mismatch often means the installed build came from a different signing key. Prefer rebuilding both packages locally with the existing key. Uninstalling loses local app state and permissions. Never mix an old test APK with a new app when investigating a failure.

## Reproduce CI

The [workflow](../.github/workflows/ci.yml) builds once and runs [emulator-smoke.sh](../scripts/emulator-smoke.sh) on API 26 and 34. It tests media commands with a synthetic HID peer, then exercises the shipping app, with its demo and with a scripted device (`LiveFlowTest`), in landscape and portrait.

**Only run the following on a disposable emulator.** The script installs packages, overrides display size, density and rotation, stops the app and saves logs. Disconnect physical targets and select the intended emulator first. From the repository root after verification:

```bash
mkdir -p apk
cp app/build/outputs/apk/debug/app-debug.apk apk/
cp app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk apk/
bash scripts/emulator-smoke.sh
```

Keep generated APKs, screenshots and logs out of commits. Review these artifacts before concluding a change works.

| Artifact | What to check |
|---|---|
| `verification-reports` | Unit test XML, failures, skipped tests and lint findings |
| `emulator-api-26` and `emulator-api-34` | `media-test.txt`, `landscape-test.txt`, `portrait-test.txt` and screenshot evidence |
| `ui-*-live-*.png` and the demo screenshots inside emulator evidence | Inspect clipping, reflections, typography and navigation visually. File checks alone cannot judge appearance. |
| `PodBahn-debug` | Installable debug application plus checksum |
| `PodBahn-instrumentation` | Android test package, no standalone launcher |

If a run fails, start with the earliest failed job. An SDK or runner setup failure says nothing about the USB protocol. For a JVM failure find the first failed assertion. For an emulator failure check the test summary and the last completed screenshot before reading logcat. The physical [CarHardwareTest](../app/src/androidTest/java/org/podbahn/app/CarHardwareTest.java) is deliberately excluded from these automated runs.

## Audio stream lifecycle

`PcmPump` copies samples and `PcmRoute` keeps at most one stream, both without Android types; `UsbPcm` supplies the `AudioRecord` and `AudioTrack` ends. `PcmTest` drives them with fake devices and a fake clock. No test here touches sound hardware, so the Android ends are only compiled.

## Transcript replay

Fixtures in `app/src/test/resources/replay` pin the exact HID reports of a session, the device's answers and virtual time. The format is documented at the top of `Replay.java`. `ReplayTest` runs them on the JVM; this runs one alone, without Gradle:

```powershell
python scripts/replay.py detach-during-skip
```

The traffic is synthetic. It was not captured from an iPod and says nothing about what a real one sends.

## USB layout matrix

`app/src/test/resources/usb/matrix.txt` holds hypothetical descriptor layouts with the expected decisions. The Python probe and the Java classes read the same file; this compares them and writes `build/usb-matrix.md`:

```powershell
python scripts/usb_matrix.py
```

A "candidate" is a layout that advertises control and capture. It does not permit a switch, which `ClassicSwitch` decides separately.
