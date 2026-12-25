# Stock iPod over a car USB port

Benchmark: [2012 Civic audio guide](https://owners.honda.com/utility/download?path=%2Fstatic%2Fpdfs%2F2012%2FCivic+HF%2Faudio_system1.pdf).
One data cable. Selecting the source starts playback. The receiver and steering wheel can skip tracks.
Keep the iPod responsible for playback. When reconnecting, read state before sending controls.
Never toggle blindly on attach, silently substitute demo tracks or read the disk library.

## Mac first contact

In the project root, with Python 3 and the iPod initially disconnected:

```sh
python3 -m venv /tmp/podbahn-usb
/tmp/podbahn-usb/bin/python -m pip install pyusb==1.3.1 libusb-package==1.0.30.1
/tmp/podbahn-usb/bin/python scripts/ipod_probe.py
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
