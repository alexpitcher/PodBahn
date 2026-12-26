# Testing a real iPod from a Mac

[Home](../README.md) · [Descriptor check](first-contact.md) · [Android procedure](car-usb.md) · [Acceptance log](hardware-test.md)

Three steps, in order. **None has been tried with an iPod yet.** Never use `sudo` for any of them.

## 1. Descriptor check

```bash
bash scripts/first-contact.sh
```

Keep the `Apple USB` and `USB config` lines. Note the four hex digits after `05ac:`.

## 2. Emulator passthrough

Runs the real app against the iPod. Needs the Android 14 **Google APIs** system image (not Google Play) from SDK Manager.

With the iPod unplugged, once:

```bash
bash scripts/mac-emulator.sh setup
```

Plug the iPod in, eject it in Finder, leave the cable connected, then use the digits from step 1:

```bash
bash scripts/mac-emulator.sh start 1261
```

In the app, refresh diagnostics. Whatever happens, then run:

```bash
bash scripts/mac-emulator.sh report
```

Stop at diagnostics if the active configuration still has storage. The app cannot tell whether the Mac has released the disk, so the mode switch is not allowed through passthrough.

`setup` makes a separate virtual device, `podbahn-usb`, with a writable system image, permissive SELinux and the USB host feature added. It was rehearsed on Windows without an iPod. Passing the device through on macOS is the unknown: macOS has its own drivers for the iPod's disk, HID and audio interfaces and may not give them up. If the app lists no device, or the report shows an access or claim error, quit the emulator, unplug, and go to step 3.

## 3. Native harness

Runs PodBahn's protocol classes directly on the Mac. It talks to the iPod's HID interface through the driver macOS already has, so nothing is detached.

```bash
bash scripts/mac-harness.sh self-test
```

The self-test needs no iPod. Then plug in the iPod, eject it in Finder, unplug any other external drives and run:

```bash
bash scripts/mac-harness.sh switch --ejected
```

This works for any Apple product ID in disk mode, not only the Classic (`05ac:1261`) — the actual gate is the descriptor shape (storage in the active configuration, HID input plus audio capture and no storage in the target), not the product ID. It applies the same [rules](../app/src/main/java/org/podbahn/app/ClassicSwitch.java) as the Android switch, refuses while `diskutil` lists any external disk, requests the new configuration once and runs the basic version check. Unplugging returns the iPod to normal.

If the first check already showed HID without storage as the active mode, skip the switch. Then, one at a time:

```bash
bash scripts/mac-harness.sh basic
bash scripts/mac-harness.sh read --albums
bash scripts/mac-harness.sh basic --next
```

For a different product ID set `PODBAHN_PID` to its four hex digits. `switch` works for it too, as long as its descriptors have the same shape.

The harness covers identification, remote control, current track and albums. It does not cover audio, artwork, authentication or anything Android does (permission, MediaSession, focus). A pass here is evidence about the protocol and this iPod, not about the Eonon.

| Result | Meaning |
|---|---|
| `0 HID interfaces` | macOS is not offering HID in this configuration. Record the step 1 report. |
| `open failed` | Check System Settings, Privacy & Security, Input Monitoring for Android Studio or Terminal, and record whether that changed it. |
| `USBError` during `switch` | macOS refused the configuration change. Unplug. Do not retry with `sudo`. |
| `AUTH_REQUIRED` | The iPod wants an authenticated accessory. No provider is installed. |
| `switch not confirmed` | Unplug, reconnect and repeat the descriptor check. |

## Offline checks, including on Windows

```powershell
python scripts/test_harness.py
```

This needs Python 3 and a JDK 17 or newer (`JAVA_HOME` or `javac` on `PATH`). It uses a fake iPod and stub USB modules, installs nothing and touches no device. `scripts/mac/sources.txt` lists the Android-free classes the harness compiles.

The harness depends on the guarded switch and `CarLink` changes in [#7](https://github.com/alexpitcher/PodBahn/pull/7). It does not depend on the interface changes in #8.

Any Apple product ID can be switched, provided its descriptors have the storage/HID/audio shape the guard checks for. `PODBAHN_PID` selects which model `read`, `basic` and `switch` target.
