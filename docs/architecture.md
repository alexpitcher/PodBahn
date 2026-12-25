# How PodBahn talks to an iPod

[Home](../README.md) · [Build and test](development.md) · [USB runbook](car-usb.md)

PodBahn acts as a USB host accessory. The iPod owns the queue, database and playback clock. Android sends iAP1 commands over HID. Digital audio, when negotiated, travels separately through a USB audio input.

## Execution paths

| Entry | Behaviour | Boundary |
|---|---|---|
| [MainActivity](../app/src/main/java/org/podbahn/app/MainActivity.java) | Enumerates Apple USB devices and queries descriptors with permission | No mode changes or playback commands |
| [Player preview](../app/src/main/java/org/podbahn/app/DemoActivity.kt) | Synthetic metadata and playback through the demo stack | No hardware or audible music |
| [Design lab](../app/src/main/java/org/podbahn/app/ui/AluminiumLab.kt) | Local artwork and prototype interactions | Independent of the physical library |
| [CarMediaTest](../app/src/androidTest/java/org/podbahn/app/CarMediaTest.java) | Real Android media framework and codecs with an in-process HID peer | Runs on both CI emulators |
| [CarHardwareTest](../app/src/androidTest/java/org/podbahn/app/CarHardwareTest.java) | Explicit product, configuration, interface and profile selection | Live USB, temporary test session, muted audio |

## Connection lifecycle

1. **Inspect.** [CarUsbProfile](../app/src/main/java/org/podbahn/app/CarUsbProfile.java) groups endpoints by configuration. A candidate combines HID interrupt input with an AudioStreaming data input. An explicit feedback endpoint is excluded. Configuration values, interface numbers and alternate settings are separate identifiers.
2. **Select.** [BootSequence](../app/src/main/java/org/podbahn/app/BootSequence.java) is single-use. It opens an active interface directly or asks [ClassicPort](../app/src/main/java/org/podbahn/app/ClassicPort.java) for a guarded transition after confirmed ejection. A storage transition combined with audio adds a 25-second basic session. READY means a link opened. Authentication, metadata and audio still need their own evidence.
3. **Claim.** [AndroidReports](../app/src/main/java/org/podbahn/app/AndroidReports.java) checks active configuration, refuses storage and requires one interrupt input on the selected active HID alternate. It claims without force. The report descriptor determines input and output sizes separately. Writes use HID SET_REPORT. Reads use a queued UsbRequest with a finite wait.
4. **Identify.** [CarLink](../app/src/main/java/org/podbahn/app/CarLink.java) serialises transactions. Basic requests Simple and Display Remote and verifies the Simple Remote version. Extended control without audio or a provider uses legacy Identify. Audio uses multi-lingo identification and requests remote UI mode. A version reply establishes protocol availability only.
5. **Release.** Detach, permanent focus loss or a failed exchange ends the session. A transient focus loss pauses, keeps the session, and resumes on regain only if the device was playing, or as last asked while focus was away. [SourceLifecycle](../app/src/main/java/org/podbahn/app/SourceLifecycle.java) settles bursts of focus changes by where focus ended up. A complete refusal of one Extended Interface command is not a failed exchange. The session stays open and the command is neither resent nor replaced. Five consecutive polls that cannot produce a snapshot end it. The app does not automatically reissue a command after a lost reply. Start with fresh discovery and read current state after reconnect.

## Frames and events

[Iap](../app/src/main/java/org/podbahn/app/Iap.java) checks length and checksum. [HidFraming](../app/src/main/java/org/podbahn/app/HidFraming.java) removes the UART preamble for USB, fragments into numbered reports and checks sequence, padding and lengths on reassembly. Payloads are bounded at 4096 bytes. Outgoing command construction uses short frames.

Identification has a four-second transaction budget. Normal requests share an eight-second deadline across writes, fragments and replies. Track changes can arrive during a request and set a dirty flag. Audio events are handled while collecting replies. There is no independent continuous event reader or transaction-ID multiplexing. The media session polls state at roughly 1.5-second intervals after setup.

| Lingo | Current use |
|---|---|
| General, 0x00 | Identification, versions, remote mode and authentication messages |
| Simple Remote, 0x02 | Button press and release. No acknowledgement proves the physical effect. |
| Display Remote, 0x03 | Optional raw power and battery status |
| Extended Interface, 0x04 | Queue metadata, playback, database and artwork |
| Digital Audio, 0x0A | Rate capabilities and track attributes. PCM arrives through Android audio. |

[AccessoryAuth](../app/src/main/java/org/podbahn/app/AccessoryAuth.java) defines the lifetime and response contract for a licensed provider. No provider is installed in the hardware harness. The default path reports AUTH_REQUIRED and closes when challenged. A timeout alone is not an authentication diagnosis.

## Playback, database and artwork

[PlayerSession](../app/src/main/java/org/podbahn/app/PlayerSession.java) reads the queue index before and after metadata to detect a track change. It retries a changing snapshot once, and a queue that is still moving is read again at the next poll. An index of `0xFFFFFFFF` means nothing is queued and produces an empty snapshot; this has not been observed on a physical device. Queue indices belong to the current playing list.

[CarLibrary](../app/src/main/java/org/podbahn/app/CarLibrary.java) uses a separate device-side database selection. Reset the selection for top-level browsing. Count the category before selecting an entry or reading a page. Pages contain at most 64 ordered records. A database index cannot be passed directly to a queue jump.

Artwork requests use a queue index and a device-reported format ID. The collector checks packet sequence, dimensions, stride and a 4 MiB allocation ceiling. Its result is raw pixel data. `ArtworkImage` decodes RGB 565 in either byte order (codes `0x02` and `0x03`, after the artwork tables in [Rockbox `iap-lingo4.c`](https://github.com/Rockbox/rockbox/blob/master/apps/iap/iap-lingo4.c)); monochrome is not decoded, and inset corners are kept but not cropped because the reference does not say whether they are inclusive. `ArtworkCache` holds images by artist and album within a byte budget, for one device session. Neither is connected to Cover Flow yet, and neither has been checked against an iPod.

## Android media and audio

[CarSource](../app/src/main/java/org/podbahn/app/CarSource.java) owns the worker, audio focus and MediaSession. It reads the current snapshot before advertising controls. Play and Pause are distinct commands. A rejected request does not fall back to a toggle. The framework integration test sends Play twice to catch accidental toggles.

[UsbPcm](../app/src/main/java/org/podbahn/app/UsbPcm.java) accepts stereo PCM16 from a selected USB device and targets the built-in speaker. The requested rate becomes provisional only after the device asks for capabilities. In dual-rate mode, a supported new track rate triggers stream replacement at refresh. The previous thread must stop before reopening. Focus loss and detach signal the pump independently of pending USB replies.

The harness passes zero gain. Recording permission enables Android capture, not accessory authentication. The route check rejects a different input. The current test cannot verify audible fidelity or route stability on the Eonon.

## References and reuse

See [third-party notices](../THIRD_PARTY_NOTICES.md) for the licensed arduinaap and oandrew/ipod portions. [pyPodControl](https://github.com/RaduTek/pyPodControl) and [ipod-auth-control](https://github.com/matteosandrin/ipod-auth-control) are behavioural references. No implementation or credentials from those projects are bundled. Consult [Android USB host](https://developer.android.com/develop/connectivity/usb/host) and [USB audio architecture](https://source.android.com/docs/core/audio/usb) for host responsibilities.
