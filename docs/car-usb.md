# Direct USB on Android

[Home](../README.md) · [Mac first connection](first-contact.md) · [Acceptance log](hardware-test.md) · [Backend reference](architecture.md)

Use this guide with a **physical Android USB host** and a stock iPod. Keep the vehicle parked.

Normally there is nothing to do here: open PodBahn or plug the iPod in, allow USB and audio access, and the player appears. It never presses play for you. In disk mode it switches a Classic only after Android reports no removable storage mounted, and otherwise tells you to eject it.

The rest of this guide is for engineering: inspecting a device and running the separate [CarHardwareTest](../app/src/androidTest/java/org/podbahn/app/CarHardwareTest.java), which sends real commands. Close the app first so the two do not share the iPod.

## 1. Prepare Android

For diagnostics alone, run the app from Android Studio. For live tests, install both debug packages from the same checkout or CI run. See [build instructions](development.md). Keep a separate authorised ADB connection to the Android target while the iPod occupies its USB host port. If you cannot keep ADB connected, stop after diagnostics.

```bash
adb devices -l
adb shell pm list instrumentation
```

Use one authorised Android target. Disconnect spare emulators or select the correct target with `ANDROID_SERIAL`. Confirm the runner is `org.podbahn.app.test/androidx.test.runner.AndroidJUnitRunner`. Do not share the device list.

## 2. Inspect before sending commands

1. Connect one iPod, open PodBahn, press **Debug** and refresh. Select its Apple USB entry and grant access if prompted.
2. Wait for inspection to finish. Record the product ID, active configuration, candidate configuration values and the HID interface number. Also record the active alternate and input/output report sizes when available.
3. Use the table below. The Mac report cannot supply the active state. Repeat Android discovery after every reconnect or USB mode change.

| Android result | Action |
|---|---|
| Permission denied, active state unknown, configuration zero or ambiguous device | Stop. Restore access and refresh. |
| Active HID interface identified, no storage in that configuration | Start with the basic test below. |
| Active storage and a separate control plus capture candidate | Read the guarded transition section before sending anything. |
| Only storage, no candidate or unexpected device | Keep the report. Do not pick a configuration based on another iPod. |

The fields are different number spaces. `PRODUCT` is four hexadecimal digits after `05ac:`. `CONFIG` is the decimal configuration value. `IFACE` is the decimal HID interface number in that configuration. Do not enter the audio interface, alternate setting, endpoint address or configuration count.

## 3. Define the test command

Paste this block into a Bash or zsh terminal on the computer running ADB. It collects the numbers and defines a function. It does not contact the iPod until you call the function.

```bash
printf 'USB product ID (hex, no 0x) > '
read -r PRODUCT
printf 'Configuration value (decimal) > '
read -r CONFIG
printf 'HID interface number (decimal) > '
read -r IFACE

podbahn_test() {
  adb shell am instrument -w -r \
    -e class org.podbahn.app.CarHardwareTest \
    -e podbahn active-hid \
    -e product "${PRODUCT:?missing product}" \
    -e config "${CONFIG:?missing configuration}" \
    -e iface "${IFACE:?missing HID interface}" \
    "$@" org.podbahn.app.test/androidx.test.runner.AndroidJUnitRunner
}
```

Use only the numeric values you verified. For the ordinary path enter the **active** configuration. For the explicitly authorised disk transition enter the **target** configuration instead.

## 4. Start with one remote profile

Run one command at a time, inspect its outcome and start a fresh session for each experiment. These examples assume the HID configuration is already active.

| Command | Effect | Success indicates |
|---|---|---|
| `podbahn_test -e profile basic` | Identify Simple and Display Remote, request the Simple Remote version and close | Simple Remote version reply |
| `podbahn_test -e profile basic -e power yes` | Also request Display Remote power status | Power reply parsed, no claim about battery accuracy |
| `podbahn_test -e profile basic -e next yes` | Actually press and release Next | Writes completed. Verify a track change on the iPod separately. |
| `podbahn_test` | Request Extended Interface, refresh metadata and acquire audio focus for a short media session | Current track and state readable. Android media clients may see that metadata. |
| `podbahn_test -e browse yes` | Also query up to three albums under the current selection | Database transaction completed. An empty page is possible. |

The extended test keeps the session open for about ten seconds after setup. Use a known track with a valid queue. It can affect other audio through focus changes. The basic profile closes immediately. Never combine basic with a sample rate. Unexpected profile values fall through to extended mode, so copy the spelling exactly.

Check the instrumentation summary for `OK (1 test)`, no assumption failure and the expected stage. An ADB exit code alone is insufficient. In a second terminal, `adb logcat -s PodBahnTest:I` can show stage messages. Clear old results from your interpretation by checking timestamps. Do not upload raw logs.

## 5. Optional storage transition

**This changes the USB configuration.** Only consider it for a directly attached Apple device (any product ID) with an active storage configuration and a separate verified candidate containing HID interrupt input and audio capture without storage. The product ID is not part of the explicit engineering check; the descriptor shape is. Automatic switching by the normal launcher remains restricted to the Classic.

- Eject the disk safely in Android and verify it is unmounted. Stop if the OS cannot confirm ejection, another host has access, the device disappears or the configuration changes unexpectedly.
- Do not use USB passthrough for this path. PodBahn can check only the removable volumes visible to Android. It cannot establish that another computer has released the disk.
- Recheck the report. Set `CONFIG` and `IFACE` to the verified **target** values using step 3. If Android already switched to that configuration, omit the storage flag.
- Only after these checks, run `podbahn_test -e profile basic -e storage ejected`. The word `ejected` is your confirmation. The command does not eject anything.

[ClassicPort](../app/src/main/java/org/podbahn/app/ClassicPort.java) checks device identity, permission, descriptors and removable volumes. It requests the change once and verifies the active value. A refused switch or re-enumeration ends the attempt. Refresh, reacquire permission if necessary and read the new state. Android's storage driver stays bound after an unmount and makes the kernel refuse the change, so ClassicPort detaches it, but only once every removable volume reports released. Never force it off a mounted or checking disk. Android's HID driver is detached from the control interface in the same way, and gets it back when the session closes.

The **25-second warm-up** applies only when the same test invocation requests both a storage transition and audio. It opens a control-only session, waits while checking the connection, closes that session and opens another. This experimental delay comes from [ipod-auth-control](https://github.com/matteosandrin/ipod-auth-control). It has not been measured on the target Classic. A separate later audio invocation does not repeat it automatically.

## 6. Optional muted audio test

This is an engineering check. It does not produce audible music. A genuine authentication request ends the current test because no hardware provider is installed.

Requirements include an identified USB source, one USB audio input, a built-in speaker output, recording permission for the debug app and the Android **AudioDeviceInfo port ID** of that specific USB input. USB diagnostics do not provide this ID. Inspect the target's audio routes with `adb shell dumpsys audio` and `adb shell dumpsys media.audio_policy`. If you cannot match the input unambiguously to an Android port ID, stop. Never substitute a USB interface number or a microphone.

On a trusted test device, grant recording permission temporarily if needed. Record whether it was already granted. Start with the verified supported sample rate, for example 44100 Hz.

```bash
adb shell pm grant org.podbahn.app android.permission.RECORD_AUDIO
printf 'Verified USB audio input port ID (decimal) > '
read -r INPUT_ID
podbahn_test -e rate 44100 -e inputId "${INPUT_ID:?missing port ID}"
```

Use `48000` instead if required. Add `-e dualRate yes` only if both are supported. The requested rate is provisional after the capabilities query until the iPod announces a track rate. Start with the iPod playing a known track. If the test fails after a paused resume, distinguish missing attributes from a missing input route.

The recorder checks routing, and the output gain is zero. A passing sample check means data reached the muted output buffer. It cannot prove non-silent source data, correct volume, speaker routing in the car or stability across ignition cycles. No samples are saved. If you granted permission solely for this test, revoke it afterwards.

```bash
adb shell pm revoke org.podbahn.app android.permission.RECORD_AUDIO
```

## 7. USB audio: what a real head-unit run found, and what's still open

A real run reached a control-only session (library, metadata and artwork all worked) but never got a USB audio input: Android reported zero USB audio input devices even after an extended wait, with authentication and the accessory-control session both working correctly.

[`CarLink`](../app/src/main/java/org/podbahn/app/CarLink.java)'s Digital Audio lingo (0x0A) handling was checked against an independent reference implementation ([mojyack/libiap](https://github.com/mojyack/libiap), MIT licensed): the capability-request frame (`0x0A:0x02` → `0x0A:0x03` with a big-endian rate list) and the `TrackNewAudioAttributes` acknowledgement (`0x0A:0x04` → `AccessoryAck` with `status=0, id=4`) both match that reference's documented frame formats exactly. That library also confirms sample-rate negotiation is gated on authentication completing first, which this session's authentication did. On the evidence available, the app's own iAP-level audio negotiation is not the cause.

That points the remaining gap below the accessory protocol entirely, most likely one of:
- The head unit's kernel not binding a USB Audio Class driver to the interface at all (check `adb shell cat /proc/asound/cards` right after the switch; no card listed for the iPod means the kernel never created the device, which the app cannot fix).
- A vendor `audio_policy_configuration.xml` missing an `AUDIO_DEVICE_IN_USB_*` module for this port, a known failure mode on other Android/automotive boards reported as *"could not find HW module for device type AUDIO_DEVICE_OUT_USB_HEADSET"* in unrelated vendor bug reports.
- A head-unit-specific "disable USB audio routing" developer setting.

[`AndroidHardware.audio()`](../app/src/main/java/org/podbahn/app/AndroidHardware.java) now logs every input **and** output `AudioDeviceInfo` type Android reports when no USB input is found, so the next run's report settles which of these it is instead of leaving "no USB audio input" as a dead end.

Separately, the real run needed several retries to connect at all. Unrelated public research into two recent fixes in a Rockbox/RepriseOS fork ([`4ce5cea`](https://github.com/ciroiriarte/rockbox/commit/4ce5cea23135a5b4511ca02dc2a25638ce2d8b52), rejecting an echoed iPod-only notification that previously fell through into `PlayCurrentSelection`; [`42c52f8`](https://github.com/ciroiriarte/rockbox/commit/42c52f8f6af49f21c295ed9d5bbab17ce3e8f5b8), accepting `SetiPodPreferences`/`GetiPodPreferences` classes the firmware didn't implement, previously causing *"disconnected and retried in an endless loop"*) describes matching symptoms. Confirmed: PodBahn's own code never sends the frames either bug is about (`0x29`/`0x2B` General-lingo preference commands, or an echoed Extended-Interface `0x0027`), so this isn't a bug in this app — but if the iPod's RepriseOS build predates these fixes (marked "not submitted yet" to upstream Rockbox as of late 2026), it's worth checking and updating, since the symptom match is real even though the trigger in PodBahn's own traffic isn't.

Disconnect ends the session. Reconnect requires discovery and explicit selection. Use the [troubleshooting table](hardware-test.md) before repeating a failure.
