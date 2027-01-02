# Windows desktop emulator + real iPod over USB passthrough

[Home](../README.md) · [Android procedure](car-usb.md) · [Acceptance and troubleshooting](hardware-test.md) · [Backend reference](architecture.md)

This records an engineering attempt to run PodBahn in a desktop Android emulator on Windows, with a real
iPod Classic passed through from the host into the guest over USB, so the app could be exercised end to
end without a physical Android head unit. It explains what now works, what was fixed, and why the
approach is **not recommended** for acceptance testing on this platform. None of this affects the
[direct USB guide](car-usb.md), which talks to real Android hardware and does not go through an emulator
or a host-side USB passthrough layer at all.

## Summary

| Step | Result |
|---|---|
| Real USB device reaches the guest kernel | Works, once the feature flag below is fixed |
| App sees the device and auto-launches on attach | Works |
| Audio permission grant | Works |
| USB storage-mode to control-mode switch | **Fails. This is what blocks the whole approach.** |

## Fix: the guest image never declared USB host support

A stock `android-automotive` x86_64 system image can boot with real USB devices visible at the kernel
level (`lsusb`, correct vendor/product IDs) while Android's own `UsbManager` reports nothing attached,
because the image never declares the `android.hardware.usb.host` feature. Android's `UsbService` only
instantiates its `UsbHostManager` when that feature is present, so `UsbManager.getDeviceList()` stays
empty regardless of what the kernel sees.

Confirm it with:

```bash
adb shell pm list features | grep usb.host   # empty on an affected image
adb shell dumpsys usb                        # no HostManager section, host_connected=false
```

Fix by pushing a permissions declaration and rebooting with a writable system partition
(`emulator ... -writable-system`, then `adb disable-verity`, `adb remount`):

```xml
<!-- /system/etc/permissions/android.hardware.usb.host.xml -->
<?xml version="1.0" encoding="utf-8"?>
<permissions>
    <feature name="android.hardware.usb.host" />
</permissions>
```

After this, `pm list features` lists `android.hardware.usb.host` and `dumpsys usb` tracks the attached
device with the correct vendor/product IDs, and the app's own attach-broadcast auto-launch fires with no
interaction once the device is plugged (or hot-plugged via the QEMU monitor's `device_add`/`device_del`).

## Fix: allow time for a passthrough link to confirm a configuration change

[`ClassicPort`](../app/src/main/java/org/podbahn/app/ClassicPort.java) already requests the disk-to-control
mode switch once and confirms it by re-reading the active configuration. On a host reached through an
extra USB layer (passthrough, a USB-IP link, and similar) that confirmation can lag slightly behind the
switch itself. The code now allows a short settle window (repeated re-reads, about two seconds total)
before giving up, rather than failing on the very next read. This is a genuine latency allowance, not a
workaround for the issue below — it does not change the outcome described there.

## The remaining block: live `SET_CONFIGURATION` over QEMU's `usb-host` on Windows

Once the two fixes above are in place, `ClassicPort`'s switch still fails every time with
`IOException: switch not confirmed; refresh USB report`, on a freshly enumerated device, with no other
driver holding the mass-storage interface. The evidence points at QEMU's own Windows `usb-host`
passthrough code, not at anything in the app or at a specific Windows driver choice:

- The failure is identical whether the device's Windows driver is WinUSB or libusbK. Swapping the driver
  changes nothing, which rules out a driver-specific bug.
- A direct `libusb_set_configuration()` call against the same physical device, issued from a real Linux
  kernel (the device shared in over USB/IP), succeeds and the new configuration reads back correctly.
  The same operation is a plain, well-supported kernel request on Linux.
- Running the Android emulator's own Linux build, with the device attached to that Linux host directly
  (no Windows in the path), avoids the Windows driver question entirely but hits a different problem:
  that build's `usb-host` device never actually opens the real device node, and reports a placeholder
  device instead. So a genuinely Linux-hosted emulator is not a working substitute today either, for an
  unrelated reason.

In short: getting a real iPod Classic's storage-mode switch to complete through an emulator's USB
passthrough is blocked on Windows by QEMU's own passthrough implementation, and the Linux build of the
same emulator has its own separate defect in the same code path. Neither is an application-level bug, and
neither is fixable from the app side. A fix would mean patching and rebuilding QEMU itself, which is out
of scope here.

## Recommendation

Use a real Android USB host for any hardware acceptance work involving the storage-mode switch or
anything past it — see the [direct USB guide](car-usb.md). Desktop emulator passthrough remains useful
for everything before that switch (discovery, permissions, the USB host feature check above), but should
not be relied on for P2 and later acceptance gates in [hardware-test.md](hardware-test.md).

A build meant for a single device with a guaranteed **exclusive** passthrough link (no other computer can
hold the disk, unlike the general emulator case) may reasonably treat the passthrough-ambiguity guard in
`AndroidHardware.emulator()` as not applicable, since the ambiguity it protects against does not exist on
such a link. That is a narrow, deployment-specific exception and should not be the default for general
contributors running the emulator against arbitrary setups.
