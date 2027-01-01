# Accessory authentication

[Home](../README.md)

## Finding
iPod nano 2nd generation (MA477, firmware 1.1.3, `05ac:1260`), USB HID, 2026-12-26. Extended Interface requires accessory authentication.

| Sent (payload) | Reply | Meaning |
|---|---|---|
| `00 01 04`, then `00 05` | `00 02 07 05` | legacy identify; enter mode: status 7, not authenticated |
| `00 13` lingoes `01`, options 0, then `00 05` | `00 02 00 13`, `00 27 00`, `00 02 07 05` | same |
| `00 13` lingoes `11`, options 0 | `00 02 02 13` | refused |
| `00 13` lingoes `11`, options 2, device ID `0x200` | `00 02 00 13`, `00 14` | iPod asks for authentication info |
| `00 01 02` (legacy, Simple Remote) | version 1.02 | accepted without authentication |

Lingo versions: general 1.06, simple remote 1.02, display remote 1.04, extended 1.10, digital audio 1.02. See the follow-up trials below for two more models. Serial transport and Display Remote commands were untested in this run.

## iPod Classic
`05ac:1261`, USB HID via usbipd-win and WSL Ubuntu, 2027-01-01. Model number and firmware were not recorded. **It also refuses Extended Interface without authentication.**

Windows itself cannot switch the configuration ([#37](https://github.com/alexpitcher/PodBahn/issues/37)). The route used here:

1. As administrator, `usbipd bind --busid <id>`, then `usbipd attach --wsl --busid <id>`.
2. Make sure the disk is not mounted, then in WSL as root release `usb-storage` from the iPod's interface (`/sys/bus/usb/drivers/usb-storage/unbind`).
3. Run `MacHarness switch --ejected` with `lsblk` standing in for `diskutil`. `hid_bridge.py` uses `hidraw` on Linux.

The guarded harness switch moved it from configuration 1 to 2, after which Linux showed the HID interface and a USB sound card. Each row below was a separate run on that connection.

| Sent (payload) | Reply | Meaning |
|---|---|---|
| `00 01 02`, `00 0F 02` | Simple Remote version 1.02 | accepted without authentication; no button was pressed |
| `00 01 04`, `00 05` | `00 02 07 05` | legacy identify; enter mode: status 7, not authenticated |
| `00 01 04`, `00 0F 04` | version 1.13 | the lingo answers a version query, but command `04 00 1E` was then refused with status 4 |
| `00 13` lingoes `19`, `11` or `0D`, options 0 | `00 02 04 13` | refused with status 4 |
| `00 13` lingoes `11`, options 2, device ID `0x200` | `00 02 04 13` | refused; unlike the nano 2G, no `00 14` followed |
| `00 05` after the refused `00 13` with lingoes `19` or `11` | `00 02 07 05` | status 7 |
| `00 01 03`, `00 0F 03` | Display Remote version 1.05 | handshake accepted |
| `03 0C 00`, `03 0C 01`, `03 0F`, `03 14` | `03 00 04 ..` | Display Remote queries refused with status 4 |

The iPod showed an "accessory is not supported" message during the session. Which exchange caused it was not established. No library content was read.

**Playback and audio.** After `00 01 02`, one Play/Pause tap was sent with the Simple Remote (`02 00 01`, then `02 00 00`), the USB sound card was recorded for 10 seconds at 44.1 kHz stereo, and a second tap was sent. Every sample was zero, as it was before the first tap. The owner then reported that the iPod was playing, so the Simple Remote does control it without authentication. Which of the two taps started it was not established. A further 8 second recording made while it was playing was also all zeros, and a third tap was sent to pause it. So no audio arrived over USB with this handshake, in which no digital audio rate is negotiated. The audio was only measured, not saved.

So on this unit, over USB and without a coprocessor, the app cannot read tracks, browse or seek. The Android app has not been run against it. From the code, it would probably report that the iPod did not connect rather than that it requires authentication, because a status 7 reply to `00 05` is not recognised as an authentication demand.

## Handshake
`00 13` (options 2) -> ACK -> iPod `00 14` -> certificate `00 15 02 00 section max data`, each section but the last ACKed -> `00 16 00` -> iPod may send `00 27` (answer `00 28`) -> `00 17 challenge[20] retry` -> `00 18 signature` -> `00 19 00`.

Checked against Rockbox `apps/iap/iap-lingo0.c` (the iPod side). Four defects were fixed in `CarLink`: options 1 instead of 2, section ACKs treated as failure, a 4 second limit on the whole exchange, and `00 27` treated as failure.

## Hardware needed
- A genuine Apple authentication coprocessor, 2.0B or 2.0C, from a donor MFi accessory. It holds its own certificate and key. PodBahn contains neither and does not emulate them.
- A 3.3 V I2C path from the phone to the chip: a USB-I2C bridge or a microcontroller.
- A USB hub on the phone, because the iPod and the bridge both need the host port.

## State of the code
`CoprocessorAuth` implements `AccessoryAuth` over a small `Bus` interface, using the register map in Apple's HomeKit ADK (`HAPMFiHWAuth`). Tested only against a fake chip and a scripted iPod.

Remaining: choose the bridge, implement `Bus` for it, and call `CarLink.configure` from the app (nothing does today). Whether this iPod accepts a given chip is unknown until tried.

## Route without a chip: dock serial (untested on hardware)
The dock connector also speaks iAP on its serial pins at 19200 8N1. The `arduinaap` library browses the library and controls playback this way ("Advanced Remote") with no authentication; its mode switch `00 01 04` is what `CarLink` already sends when there is no provider. Audio comes from the dock's analogue line-out.

`SerialReports` carries `CarLink` over a UART supplied by the platform. Tested only against a scripted line. Remaining: an Android USB-serial `Uart`, connecting it in the app, and playback without USB audio.

Parts: 30-pin dock breakout cable, 3.3 V USB-serial adapter, accessory-identify resistor, lead from line-out to the head unit's aux input. Confirm the pinout and resistor value against the breakout's documentation before wiring.

## Test log for 26 December 2026

The target is native browsing and playback on stock firmware. The nano switched USB modes repeatedly without rebooting through usbipd-win and WSL Ubuntu. Full library control over USB HID remains blocked at authentication on this unit. No result in this log establishes how a stock Classic or mini behaves; see the Classic section above.

### Host and device observations

| Path | Observed result |
|---|---|
| Windows and VMware | Earlier WinUSB attempts failed to select configuration 2. The VMware and composite driver attempts also failed to establish a usable session. |
| Android emulator | The app ran, but USB attachment failed with “Cannot load Android USB Assistant Driver” even after driver installation. The cause remains open. |
| WSL Ubuntu via usbipd-win | After disk ejection, the nano exposed HID and registered as a USB sound card. One reattach needed extra time. This was a bench experiment. Follow the direct connection and ejection checks in the [car guide](car-usb.md) for Android. |
| Simple Remote | The device accepted identification and a play/pause request. Playback was never confirmed and the captured audio was silent. |
| Disk mode | The read-only iTunesDB reader found 123 tracks with titles, paths and durations. This demonstrates metadata access only. The reader is separate from the Android UI and does not handle compressed iTunesCDB files. |

### Selected console output

Times are UTC from the session transcript, rounded down to seconds. These are separate runs. The reply suffix came from temporary diagnostics. Device IDs unique to the unit, local paths, track names and raw captures are omitted.

~~~text
13:43:08  FAILED: iAP session ended: general command refused: 19
13:43:26  FAILED: iAP session ended: general command refused: 19 reply=00020213
13:44:04  FAILED: iAP session ended: report size
13:45:16  FAILED: iAP session ended: general command refused: 19 reply=00020213
13:45:41  tracks: ERR command 24 rejected with status 4
13:57:41  tracks 123 titled 123 artists 92 albums 66 with path 123 timed 123
13:57:52  OK (3 tests)
14:03:05  OK (70 tests)
14:03:05  Ran 31 tests in 32.046s
14:14:22  OK (2 tests)
~~~

Command 19 is hexadecimal 0x13. Its status 2 only showed that the identification request was refused. The decisive evidence was the separate status 7 response to Enter Extended Interface, followed in another negotiation by a request for authentication information. The table above records each exchange. The report-size failure and rejected track query do not establish why authentication was needed.

### Software verification and remaining work

The three reader tests, the intermediate 70-test Java run and the two serial tests above overlap with later coverage. The 31-test harness run was separate. An earlier timeout regression led to an eight-second cap per transfer while allowing a longer overall handshake.

For the PR, Gradle 8.13 failed to create the Android unit test task on Java 25. With Java 21, `./gradlew testDebugUnitTest` succeeded (153 tests reported). `python -B -m unittest discover -s scripts` passed 42 tests. These runs used no live iPod.

The next hardware check is to record the stock model, firmware and available interfaces before considering a mode change. Verify library browsing, track selection, playback state and audible output independently. The coprocessor and serial implementations still need platform integration and hardware validation. No firmware changes are planned.

## Follow-up USB trials on 27 December 2026

All three devices returned status 7 when asked to enter Extended Interface over USB. The results apply to the firmware versions tested. The mini and Classic remain untested.

| Device | Model | Firmware | USB ID | General | Simple Remote | Display Remote | Extended | Digital Audio |
|---|---|---|---|---|---|---|---|---|
| nano 2G | MA477 | 1.1.3 | 05ac:1260 | 1.06 | 1.02 | 1.04 | 1.10 | 1.02 |
| nano 3G, 8 GB | MB249 | 1.1.3 | 05ac:1262 | 1.07 | 1.02 | 1.05 | 1.13 | 1.03 |
| iPhone 3GS | MC131B | 6.1.6 | 05ac:1294 | 1.09 | 1.03 | 1.05 | 1.14 | 1.02 |

The last five columns show the protocol versions each device reported. A version response alone does not establish permission to use a command.

### Host observations

- The iPhone advertised four configurations. Windows held the device busy until a temporary usbipd driver change and device restart. Under WSL, configuration 1 exposed imaging. The phone displayed an unsupported accessory warning during testing.
- The nano 3G advertised two configurations. Windows ejected its storage volume before attachment. WSL showed an unmounted zero-byte disk before the switch.
- Both devices switched to configuration 2 and exposed HID and stereo USB audio. These were direct bench probes using WSL and hidraw. The Android app did not perform the switches. The iPhone lacked the storage interface required by the current app switch logic.
- Both devices returned to Windows with sharing disabled. The nano volume remounted and was ejected again.

### Selected HID payloads

Both follow-up devices gave the same replies to these requests. Values are hexadecimal, with framing omitted.

| Request | Reply | Observation |
|---|---|---|
| 00 01 04 | No reply within 3 seconds | Legacy identification |
| 00 05 | 00 02 07 05 | Enter Extended Interface refused, status 7 |
| 00 03 | 00 02 07 03 | Remote UI mode query refused, status 7 |
| 04 00 1c | 04 00 01 04 00 1c | Playback status query returned status 4 |
| 04 00 18 05 | 04 00 01 04 00 18 | Track count query returned status 4 |

The firmware query (00 09) returned 00 0a 06 01 06 on the iPhone and 00 0a 01 01 03 on the nano. The two status 4 replies mean bad parameter. The evidence for an authentication requirement comes from the status 7 replies.

Each two-second capture returned 352,800 bytes of stereo 44.1 kHz signed 16-bit PCM with a peak amplitude of zero. Playback was unconfirmed, so the cause of the silence remains unknown. Neither run demonstrated native library browsing, track selection or audible playback. Testing with a compatible authentication accessory remains open.

## RepriseOS unsigned-auth bench trial, 1 January 2027 (authenticated)

The `05ac:1261` Classic used in the trials above turns out to run [RepriseOS](https://github.com/RepriseOS/repriseos), not stock Apple firmware: a crash during testing showed its own "WE RAN INTO AN ERROR / REPRISEOS" screen, with reports saved to `/Reprise/Crashes/*.txt` (model MB029, 80 GB, Apple base firmware 2.0.5). The owner set this unit up deliberately as a testbed: RepriseOS ships an installed extension, documented in [`RepriseOS/reversing`'s `docs/2.0.5/iap-auth.md`](https://github.com/RepriseOS/reversing/blob/main/docs/2.0.5/iap-auth.md), that hooks both call sites of `IAP_HandleDeviceAuthenticationSignature` (`IAP_VerifyDeviceSignatureRSA_call` and `IAP_VerifyDeviceSignatureAlternate_call`) to unconditionally return success. The handshake itself is unpatched, original Apple code: an accessory still has to walk it — answer `GetDevAuthenticationInfo` (`0x14`) with `RetDevAuthenticationInfo` (`0x15`) and `GetDevAuthenticationSignature` (`0x17`) with `RetDevAuthenticationSignature` (`0x18`) — but the certificate and signature no longer need to be genuine or chip-signed.

Three crash reports were produced during this trial (`1C46E6E0`, `A837DDC3`, `BD9F7A57`), all with the same exception type (8) and a call chain through the same `0x08b3cxxx`/`0x08b3dxxx` addresses. The first two came from malformed ad hoc frames (missing the lingo-ID byte, and an internally inconsistent certificate section count); reusing `CarLink`'s own `CoprocessorAuth` framing (correct by construction) avoided that. The third came from adding live `System.out` debug logging inside the handshake itself: the extra I/O latency likely blew through an iPod-side timeout mid-transfer, and a reply then landed on an already-freed per-accessory record (the crash stack held what looks like poisoned/freed-memory fill bytes). Debug logging must be buffered and printed only after the session ends, never inline during a live exchange.

Bench-only tooling was added to exercise this without a real coprocessor:

- `scripts/mac/FakeAuthBus.java`: a `CoprocessorAuth.Bus` that answers with a structurally-shaped but unsigned certificate and signature (configurable length and a one-byte marker via constructor args). Never ship this; it exists only to test whether a given unit checks content versus shape.
- `scripts/mac/FakeAuthHarness.java`: drives `CarLink`'s real handshake (`CarLink.configure` + `identify()`) against a live HID session using that bus. `-Dpodbahn.authKind=N` and `-Dpodbahn.certLength=N` vary the fake certificate; `-Dpodbahn.authDebug=true` dumps `CarLink.debugLog` (buffered, printed post-session) for every auth-lingo frame seen.
- `CarLink` and `Iap` gained a small always-off debug hook (`podbahn.authDebug`, `Iap.hexDebug`) for this purpose.

Furthest reached: Identify with the authenticate-immediately option (`0x13`, options 2, device ID `0x200`) is accepted (unlike the plain bench trial above, which got status 4 — this may depend on the accessory's per-session state rather than being a fixed refusal). `GetDevAuthenticationInfo` (`0x14`) follows, and every intermediate certificate section is accepted (general-lingo ack, status 0) regardless of content — only the final section's dedicated ack (`0x16`) ever comes back, with status `0x0a`, which is Rockbox's `IAP_ACK_CERT_INVAL` ("certificate invalid"). Four distinct certificate contents all fail identically at that same point: 1216 and 1232 bytes of plain filler, filler with a marker byte at offset 0 (a guess at selecting `IAPAuthRecord_verifier_kind` 1 vs. 2), a minimal self-signed X.509 DER certificate (444 bytes), and that same certificate wrapped in a PKCS#7 SignedData "certs-only" bundle (491 bytes, matching the container format MFi 2.0C certificates are actually published in, per the public MFi Authentication Coprocessor spec). `GetDevAuthenticationSignature` (`0x17`) has never been reached.

That four structurally different contents all fail identically, at the identical stage, is evidence this is not a format/parsing check at all: it is far more likely verifying the certificate's signature chains to Apple's actual accessory-certification root CA, a check [`RepriseOS/reversing`'s `iap-auth.md`](https://github.com/RepriseOS/reversing/blob/main/docs/2.0.5/iap-auth.md) does not describe and the installed extension's patch (which only replaces the two calls inside `IAP_HandleDeviceAuthenticationSignature`, the *signature*-over-challenge step, not certificate validation) does not touch. If so, no certificate content fabricated on the bench can pass it; only a certificate genuinely signed by Apple's CA (from a real coprocessor or a captured real exchange) would. Further blind content variation on live hardware is low-probability and not worth the crash risk; this needs either a captured real certificate/signature to replay, or confirmation (from the extension's actual patch list) that certificate validation is bypassed too.

Also observed: this unit's HID session is noticeably flaky under WSL/usbipd testing, independent of crashes — it can stop answering even simple Simple Remote queries for 10-30+ seconds after a configuration switch or after any window where the disk side was touched (e.g. mounting to check crash logs leaves the iPod showing "Syncing" and unresponsive to iAP until it is properly ejected again), and a `usbipd detach`/`attach` cycle (equivalent to a real unplug) sometimes, not always, clears it. Build in a generous settle time, a basic-query sanity check, and a proper eject (never a bare `umount`) before attempting the real handshake.

Not yet done: obtaining a certificate the unit will actually accept as valid; reaching and answering `0x17`/`0x18`; confirming `IAPManager_IsPortAuthenticated`-gated commands (state ≥ 4, reached "after the certificate" per the reversing docs) actually unlock before signature completion; reaching state 6 (post-signature) and trying Extended Interface for real.

### Resolution: a genuine Apple certificate is required, and a real one authenticates

The hypothesis above was right, and [RaduTek/pyPodControl](https://github.com/RaduTek/pyPodControl) (an independent Python iAP implementation) confirms it directly. Its `BypassedAuthenticationProvider` docstring: *"The iPod still performs a genuine X.509 certificate check, so a real Apple certificate must be provided; the library ships one captured from a successful authentication."* Its own extension-source reading agrees with this trial's: `RepriseOS/extensions`' `iap-auth-bypass/main.c` patches only the two signature-verifier calls; the README's "the iPod accepts any answer" line is broader than the code — it's true of the signature, not the certificate.

Feeding that library's captured real certificate (`apple_auth_cert_2.bin`, 945 bytes, PKCS#7 SignedData, device ID `0x200` — matching what this trial already used) into `FakeAuthBus` via the existing `-Dpodbahn.certFile=` support authenticated cleanly on the first attempt: every certificate section accepted, final section ack status `0x00`, `GetDevAuthenticationSignature` answered with a zero-filled 128-byte signature (accepted by the patched verifier), `AckDevAuthenticationStatus` status `0x00`, and `CarLink.identify()` returned a real Extended Interface version (269). The certificate itself must be genuine and Apple-signed; the signature over the challenge genuinely can be arbitrary bytes once a real certificate is accepted.

This certificate file isn't vendored into this repository (pyPodControl carries no stated license, so it isn't redistributed here) — obtain it from that project directly (`pip install pyPodControl`, or its `src/pypodcontrol/auth/apple_auth_cert_2.bin`) for any further bench work. `scripts/mac/FakeAuthBus.java` and `FakeAuthHarness.java` already support loading real certificate bytes from a file; no further changes were needed.

### Confirmed: real library browsing and playback control work end to end

With the real certificate, `FakeAuthHarness` went on to exercise `CarLibrary` (unmodified, production code) over the authenticated session: `reset()`, then `count()`/`page()` for every category. All returned genuine data from the device's actual library — 2 playlists, 4 artists, 16 albums, 29 genres, 171 tracks, 4 composers, with real names (artists including Muse and The Strokes, albums including *Drones* and *Absolution*). `select(TRACK, 0)` followed by `play(0)` actually started playback: a `PlayerSession` refresh immediately after showed track #9, "Aftermath" by Muse from *Drones*, `playing=true`.

This confirms the whole stack — `CarLink`'s handshake and command framing, `CoprocessorAuth`'s real (unmodified) certificate/signature exchange, `CarLibrary`'s database browsing, `PlayerSession`'s now-playing state — works against this real, RepriseOS-patched hardware once given a genuinely Apple-signed certificate, with a merely well-formed (not cryptographically valid) signature.

## Accessory authentication in the app

`LiveController` uses a certificate at `app/src/main/assets/accessory_cert.bin`, if present, to authenticate automatically (via `ReplayAuthBus` and the existing `CoprocessorAuth` exchange) instead of connecting unauthenticated. Without that file, nothing changes: the app behaves exactly as it always has.

This only gets you anywhere on an iPod whose firmware has had its signature check patched to always succeed (for example RepriseOS's `iap-auth-bypass` extension on the Classic, see above) — the certificate still has to be genuinely Apple-issued, but the signature over the challenge does not, since the patched firmware never actually checks it. A stock iPod performs a real signature check and will refuse the connection regardless.

PodBahn does not supply a certificate. If your device needs one, provide your own `accessory_cert.bin` before building.
