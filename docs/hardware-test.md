# Hardware acceptance

Initial platform: Eonon E39X7A, RK3562, advertised Android 14, 1024x600, and stock 80 GB sixth-generation iPod Classic. Actual firmware and USB behaviour are unverified. Other candidates: iPod nano 3G, iPod mini and iPhone 3GS. No compatibility claim until a physical test passes.

Perform tests parked, ignition safely managed. Start with stock firmware and original storage. Use a known working data cable and full-data USB port. Never remove or format a user's storage for this test.

| Gate | Evidence required | Status |
|---|---|---|
| P0 | APK launches, no device and attached/detached states work | not run |
| P1 | permission and config/interface/endpoint report; active config and active HID alternate + input/output/feature report lengths where readable; denial and disconnect handled | not run |
| P2 | safe iUI configuration selection after eject, no disk writes | not implemented |
| P3 | iAP identification and negotiated capabilities | partial backend, [hardware test](car-usb.md) not run |
| P4 | genuine remote metadata/control and authentication outcome | partial backend, [hardware test](car-usb.md) not run |
| P5 | digital PCM audio through speakers, sample rate, focus, interruption | partial backend, [hardware test](car-usb.md) not run |
| P6 | ignition, cold start, reconnect, steering wheel controls, no regressions | partial backend, [hardware test](car-usb.md) not run |

Record model, OS build/version, device generation, firmware version, gate, expected/observed result and redacted diagnostic output. Do not log serials, music names, raw certificate/key material, private paths or photos of vehicle identifiers. Emulator tests cannot satisfy USB or audio hardware gates.

For P1, a failed GET_CONFIGURATION, GET_INTERFACE or HID GET_DESCRIPTOR is valid diagnostic evidence. These bounded standard IN requests never claim an interface or alter configuration. HID report sizes alone do not identify the Apple accessory protocol. Share the report after inspection finishes; do not force-detach an Android driver.
