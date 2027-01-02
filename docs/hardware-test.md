# Hardware acceptance and troubleshooting

[Home](../README.md) · [Mac check](first-contact.md) · [Android procedure](car-usb.md) · [Emulator passthrough findings](windows-emulator-passthrough.md)

Use one record per iPod, firmware, host and port combination. Start with the stock Classic on its original drive. Record actual capacity and software version. The Eonon E39X7A is the intended head unit. Confirm the Android build and port on the unit before attributing a result to it.

**Baseline:** all physical gates below remain unverified. Keep results for an Android phone, a Mac, an emulator and the Eonon separate. A successful test on one host does not qualify another.

## Acceptance gates

| Gate | Evidence to retain | Limits |
|---|---|---|
| P0 — discovery | App waits, sees attachment, handles denial and clears the player after unplug | A charging indicator alone is insufficient. |
| P1 — descriptors | Product ID, configuration values, active state, HID interface and alternate, report sizes, capture candidate | Mark blocked requests as unavailable. The Mac probe supplies only part of this evidence. |
| P2 — configuration | Verified ejection if needed, active value before and after, permission after rediscovery | If already in the right mode, mark switch unnecessary. The guarded switch is implemented for one Classic product ID only. |
| P3 — identification | Requested profile, version-query result, explicit refusal or authentication request | A basic reply does not establish Extended Interface support. |
| P4 — control and browsing | Known track state, observed response to a deliberate Next press, separate metadata and album query results | Report each independently. A successful write cannot prove that a track changed. |
| P5 — audio | Rate requested, USB route verified, muted PCM transfer result, separate audible playback result | The app plays at full level under the system volume; instrumentation is muted. Start with the volume low. |
| P6 — vehicle behaviour | Explicit reconnect result, focus loss, steering wheel commands, sleep and ignition behaviour on a parked vehicle | Emulator media keys cover Android callbacks only. Replugging reconnects the app; that is untested on hardware. |

## Diagnose by the first failing step

| Symptom | Interpretation and next action |
|---|---|
| Mac sees the iPod but Android reports no device | Check which host physically owns USB. Run Android diagnostics on a direct data port. |
| `grant USB access first` or `multiple matches` | Connect one matching iPod, refresh, confirm the product ID and grant access. Repeat after re-enumeration. |
| Active configuration unavailable or HID report unavailable | The OS may deny an unclaimed descriptor read. Record that result. Do not force a driver detach. |
| `inactive USB configuration` or `storage present` | Re-read the active value. Stop and review the guarded transition in the Android guide. |
| `removable storage still present or busy` | Confirm all relevant disks are safely unmounted. The guard also sees unrelated removable volumes. Never override it. |
| `switch not confirmed` or `USB changed` | End this attempt. Rediscover and compare configuration values and permissions before any further command. |
| `no requested lingo version` | Record which profile failed. On a fresh connection try the basic version check before any playback command. |
| `accessory authentication requested` | Stop. This build has no licensed provider installed. Record the profile and stage. |
| `HID input timeout`, malformed reply or short write | The session closes. Check whether the last action took effect before retrying. A second Next press could skip another track. |
| `focus denied` | Bring the test app to the foreground, check competing audio sources and run a fresh session. |
| `cannot verify matching USB audio route` | Recheck the Android port ID, number of USB inputs and built-in output. Do not select the microphone. |
| `no USB PCM received` | Check playback state, negotiated rate and Android routing. A silent test is expected, but a zero-transfer test is a failure. |

## Copyable test record

```text
PodBahn commit / build
Host model, OS version and physical port
iPod model, capacity, firmware and storage type
Cable and adapters
Highest gate reached and first failure
USB product ID, configurations, active value
HID interface, alternate, input/output report lengths
Capture candidate and requested sample rate
Profile and flags used
Action taken and expected outcome
Observed device behaviour and exact redacted error
What happened after safe disconnect and rediscovery
Untested items
```

Keep serial numbers, personal paths, ADB identifiers, music titles, raw USB traffic, certificates, audio and vehicle identifiers out of public reports. Share the minimum redacted evidence needed. For any in-car experiment, park first and keep power stable.
