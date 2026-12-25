# Stock iPod over a car USB port

Benchmark: [2012 Civic audio guide](https://owners.honda.com/utility/download?path=%2Fstatic%2Fpdfs%2F2012%2FCivic+HF%2Faudio_system1.pdf).
One data cable. Selecting the source starts playback. The receiver and steering wheel can skip tracks.
Keep the iPod responsible for playback. When reconnecting, read state before sending controls.
Never toggle blindly on attach, silently substitute demo tracks or read the disk library.

## Mac first contact

In the project root, with Python 3 and the iPod initially disconnected:

```sh
bash scripts/first-contact.sh
```

Follow both prompts. If already attached use `--now` (includes other Apple USB hardware).
Keep the numeric Apple USB and USB config lines. Record the model and firmware separately.
The probe only enumerates descriptors. It does not claim interfaces, query serials, mount volumes,
change modes or sync music. macOS itself may mount the disk or offer to sync. Decline sync
and eject in Finder before unplugging. Do not initialise or restore the iPod.
Run the parser tests with `python3 -m unittest discover -s scripts -p test_ipod_probe.py`.

## What to look for

* Storage alone in the active configuration is inconclusive. Examine every configuration value.
* HID interrupt IN and AudioStreaming isochronous data IN in the same configuration are a lead.
  Alternate settings are advertised possibilities. Neither endpoint proves iAP, authentication,
  simultaneous availability, a negotiated sample rate or streaming. The Mac tool deliberately
  leaves active state unknown. Android also attempts GET_CONFIGURATION.
* If only storage appears, save the result. Check the model, cable and descriptor completeness
  before considering a different firmware. Do not guess a configuration number.
* Next hardware gates: eject and verify no active storage users before any authorised mode change,
  identify and negotiate supported lingoes, observe the actual authentication outcome, read
  metadata, then test an explicit skip. Verify USB capture separately with muted initial gain,
  confirm the selected input is USB and stop on detach. Never route a fallback microphone.

[Host implementation research](https://github.com/RaduTek/pyPodControl) describes iUI, HID and
Digital Audio 0x0A. [Android USB audio](https://source.android.com/docs/core/audio/usb) depends
on host kernel and audio policy. Neither establishes E39X7A support. No third-party source copied.

## Active-interface Android check (optional, sends commands)

The app still opens in read-only diagnostics. Normal CI runs CarMediaTest with an in-process peer.
CarHardwareTest only runs with an explicit instrumentation argument. By default it does not switch USB configurations. Stop at the report if the active configuration has storage, the HID interface
is unidentified or permission is missing. Do not try random Apple peripherals or interface IDs.

For an identified iPod on a parked test system, install matching debug and test APKs
(`./gradlew :app:installDebug :app:installDebugAndroidTest`). Grant the iPod USB permission
in diagnostics, wait for inspection to finish, and take the numeric values from that report.
Use the four-digit hexadecimal product ID and decimal active configuration value and HID
interface number. This will send legacy Identify and version queries, read current metadata
and hold a media session for ten seconds. It can change the iPod's remote-control mode.
Android may publish current track details to other media clients. Do not share raw logs.

```sh
adb shell am instrument -w -r \
  -e class org.podbahn.app.CarHardwareTest \
  -e podbahn active-hid -e product "$PRODUCT" -e config "$CONFIG" -e iface "$IFACE" \
  org.podbahn.app.test/androidx.test.runner.AndroidJUnitRunner
```

* Add `-e browse yes` for a first page of up to three albums in the current selection.
* Only after verifying USB input routing, a separate muted experiment accepts
  `-e rate 44100 -e inputId "$INPUT_ID"` (or 48000). INPUT_ID is the Android AudioDeviceInfo
  port ID, **not** the USB interface number. Requires Android recording permission already
  granted to the debug app. The test refuses multiple USB inputs. Never grant this on an
  untrusted system. By default it advertises a single rate, waits for the iPod's audio attributes and
  checks Android routing. It does not certify audible output. No samples are saved.
* Disconnect ends the session. For a new attachment repeat discovery and explicitly reselect.
  There is no auto-attach, stored pairing or blind resume. A real authentication request ends
  the experiment. No Apple credential or authentication hardware is included.
* Raw artwork uses an ordered, bounded pixel buffer. No format conversion, cache or UI binding
  is included. Media commands are tested through Android's framework, not a BMW bus adapter.

## Direct USB test options

The Mac helper creates an isolated cached Python environment and saves the redacted descriptor
report under the user cache. It never requests an Android mode switch.

The following flags belong to the Android instrumentation command above. Add each before
the test runner name. Choose one remote profile per connection.

* `-e profile basic` identifies Simple and Display Remote and checks the Simple Remote version.
  An optional `-e power yes` queries power. `-e next yes` explicitly sends one next-track
  press and release. Neither is sent by default. Do not combine basic with audio.
* The default profile uses Extended Interface. For a muted audio test, add `-e dualRate yes`
  only when both 44100 and 48000 are supported. The requested rate is provisional after
  the capabilities query until a track announces its actual rate. On changes the previous
  stream must stop before reopening. A test with no transferred samples fails.
* Only for a verified Classic (05ac:1261) connected directly to Android, after a successful
  safe eject and confirmation that the disk is no longer mounted, `-e storage ejected`
  explicitly requests a switch from storage to the reported non-storage HID + USB capture
  configuration. Pass its target config and HID interface. Do not use this flag if unsure,
  on Mac USB passthrough, or if any other host can still access storage. Android checks
  visible removable volumes but cannot verify other hosts. No drivers are forcibly detached.
  If Android refuses the switch or the device re-enumerates, rediscover before continuing.
  Audio startup on this path holds a separate control-only connection for 25 seconds,
  an experimental compatibility delay based on [ipod-auth-control](https://github.com/matteosandrin/ipod-auth-control).
* AccessoryAuth is a session provider boundary only. No licensed hardware provider is installed.
  Real authentication requests stop the standard test. Diagnostics remain read-only.
