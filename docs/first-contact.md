# First connection with a Mac

[Home](../README.md) · [Android USB tests](car-usb.md) · [Report template](hardware-test.md)

Use this check to see which USB configurations the iPod advertises. This is a useful first test even if the car is elsewhere. It does not play audio, send iAP commands or determine whether the iPod will authenticate an accessory.

## Before plugging in

1. Keep the current firmware and disk. Note the model, capacity and software version from the device's About screen if available. Leave the serial number out.
2. Use a 30-pin **data** cable and a data-capable adapter. A charging symbol alone says nothing about the data connection.
3. In Android Studio, pull the latest branch and open **View → Tool Windows → Terminal**. Work from the folder containing `gradlew` and `scripts`.
4. Check the prerequisites. The first run needs internet access for Python packages. No Android SDK or root access is required for this step.

```bash
git rev-parse --short HEAD
python3 --version
ls scripts/first-contact.sh
```

## Run the check

Start with the iPod disconnected.

```bash
bash scripts/first-contact.sh
```

The [launcher](../scripts/first-contact.sh) prepares a private Python environment under `${XDG_CACHE_HOME:-$HOME/.cache}/podbahn/probe-1`, installs PyUSB and libusb-package if missing, runs parser tests and prints a unique report path. A test result of `OK` at this point covers the parser only.

1. Press Return to record the Apple devices already present.
2. Plug in the iPod. Keep other Apple devices connected as they were. Wait until macOS finishes detecting it.
3. Decline any sync, restore or initialise operation. Press Return again.
4. Keep the lines beginning with `Apple USB` and `USB config`. A prompt may share a line with the first result.
5. If Finder mounted a disk, eject it and wait for safe removal. If eject fails, close any application using the volume and retry.

Already connected? Run `bash scripts/first-contact.sh --now`. This lists all Apple USB devices visible to the probe, potentially including unrelated equipment. Use the baseline method when the identity is ambiguous.

## Reading the result

Illustrative values only. Never copy these numbers into a hardware command.

```text
Apple USB 05ac:1261, configurations=2
USB config 1 (active unknown) storage
USB config 7 (active unknown) HID-IN(if=4,alt=2,ep=0x81) AudioStreaming-IN(if=5,alt=1,ep=0x82) [control + capture candidate only]
```

| Field | Meaning |
|---|---|
| `05ac:1261` | Hexadecimal vendor and product IDs. Many devices can share these values. |
| `configurations=2` | Number of configurations. Their values need not be consecutive. |
| `active unknown` | Deliberate. The Mac probe only enumerates descriptors. Android separately queries active state. |
| `storage` | A mass-storage interface exists in that configuration. |
| `HID-IN` | An interrupt input endpoint on a human interface device. The numbers give interface, alternate setting and endpoint address. |
| `AudioStreaming-IN` | A candidate isochronous audio input to the host. The parser excludes explicit feedback endpoints. |
| `candidate only` | Both kinds of endpoint were advertised in one configuration. This does not establish iAP support, simultaneous use or audio playback. |

## When the result is unexpected

| Observation | Next check |
|---|---|
| No new Apple device, exit 1 | Confirm the baseline was taken unplugged. Try a direct USB port and known data cable. Check whether macOS sees the device in System Information → USB. |
| `NoBackendError`, `USBError` or `OSError`, exit 2 during enumeration | Record the exception name. Check the Python environment, USB access and connection. Avoid running as root or forcing a driver detach. |
| Package installation or tests fail before the prompt | Keep the first error. Check Python 3, venv support and package download access. No device conclusion is possible yet. |
| Only storage, HID alone or several Apple devices | Save the complete numeric configuration list. Do not select an interface by guesswork. |
| Both control and capture appear | Record the report. Continue on a physical Android host when available. |

The [probe](../scripts/ipod_probe.py) omits serial strings and music metadata. The terminal also shows local paths and package messages. Review any shared output and omit your username and unrelated devices. The USB cable connects to the Mac in this test. Starting an emulator does not establish that Android owns that connection.

## Checking captured output

[preflight.py](../scripts/preflight.py) reads saved command output and names the first unmet stage with one next step. It probes and changes nothing, so it also runs on Windows. Its header lists the input keys. Home-folder names, serial numbers and titles are removed from the report; read it before sharing all the same.

```powershell
python scripts/preflight.py captured.json
```
