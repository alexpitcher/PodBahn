# Architecture

PodBahn is an accessory/host, not an iPod emulator. No local music scanner or iTunesDB parser.

| Layer | Reuse plan | Status |
|---|---|---|
| Android USB enumeration | public UsbManager/UsbDevice API | diagnostic implementation |
| iAP host engine | evaluate RaduTek/pyPodControl refactor/transports branch | licensing and embedding unresolved |
| USB HID transport | upstream framing with Android USB permission/delegated descriptor | untested |
| Digital audio | Android USB capture and output policy; libusb only if needed | untested |
| Media controls | AndroidX Media3 session backed by physical device | planned |
| UI | native Android views, designed for landscape then adaptive | diagnostic screen |
| Optional firmware | user-supplied firmware, stock first | out of scope for APK |

References: https://github.com/RaduTek/pyPodControl/tree/refactor/transports ; https://github.com/oandrew/ipod (MIT, device side, useful reference not drop-in host) ; https://developer.android.com/develop/connectivity/usb/host ; https://source.android.com/docs/core/audio/usb

The pyPodControl branch README describes USB HID, extended interface, notifications and Linux audio routing. Its main package licensing was not found in LICENSE/LICENSE.md or pyproject.toml at evaluation. Do not bundle, port or distribute that implementation until terms are clarified. Never bundle accessory authentication credentials or Apple firmware. Public-facing sources must have attribution and redistribution permission.

Separate the transport from the state machine, audio routing and UI. Preserve a vendor-neutral interface. No root or device-specific source calls by default. No configuration switch while a mounted volume is active; obtain explicit user approval, verify ejection and handle re-enumeration. This milestone performs no configuration changes, interface claims, endpoint writes, media reads or iAP commands.

The proof order is USB descriptors -> identification -> supported lingoes -> authenticated capabilities where required -> remote playback -> audio routing -> reconnect/power lifecycle. Unsupported devices show actionable diagnostics, not fake playback.
