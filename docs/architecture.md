# Architecture

PodBahn is an accessory/host, not an iPod emulator or local music scanner.

| Layer | Implementation | Status |
|---|---|---|
| Android USB enumeration | public UsbManager/UsbDevice | read-only diagnostic + active configuration/HID report layout queries |
| iAP1 short frames and lingo 4 | BSD-licensed arduinaap port | JVM-tested |
| USB HID report fragmentation | MIT-licensed oandrew/ipod port, descriptor-defined report sizes | offline tested; actual endpoint I/O pending |
| Session | transport-neutral commands and validated playback snapshots | offline demo |
| USB configuration, identification and authentication | real hardware negotiation | pending |
| Digital audio | Android USB capture/output policy; native transport only if needed | pending |
| UI | Jetpack Compose adaptive views | diagnostic + offline player |
| Firmware | stock first | no changes required or made |

The preview intentionally sends short iAP frames through a simulated HID report link to the simulated device. Real USB uses 0x55 without the UART 0xff preamble. Long packets, identification and asynchronous notifications are not implemented. Production transports must serialize commands, enforce deadlines, handle reports from the selected descriptor, and distinguish unsolicited notifications from replies.

Reference: [third-party notices](../THIRD_PARTY_NOTICES.md), [Android USB host](https://developer.android.com/develop/connectivity/usb/host), [Android USB audio](https://source.android.com/docs/core/audio/usb). The pyPodControl refactor/transports branch illustrates the target architecture but has no verified redistribution licence; none of its source is included. Do not bundle authentication credentials, firmware or audio.

No configuration switch while a mounted volume is active; obtain explicit user approval, verify ejection and handle re-enumeration. The live diagnostics perform no configuration changes, interface claims, endpoint writes, media reads or iAP commands.

Proof order: USB descriptors → identification → supported lingoes → authentication where required → remote playback → audio routing → reconnect/power lifecycle. Unsupported hardware shows diagnostics rather than simulated playback.
