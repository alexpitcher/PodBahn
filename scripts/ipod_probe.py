"""Read cached USB descriptors only. No interface claims, strings or mode changes."""
import argparse
import sys


def describe(config):
    routes = []
    storage = False
    for interface in config:
        cls = interface.bInterfaceClass
        storage |= cls == 8
        for ep in interface:
            addr, attr = ep.bEndpointAddress, ep.bmAttributes
            if not (addr & 128 and addr & 15 and ep.wMaxPacketSize & 2047):
                continue
            if cls == 3 and attr & 3 == 3:
                kind = "HID-IN"
            elif (cls == 1 and interface.bInterfaceSubClass == 2 and
                  attr & 3 == 1 and attr & 48 != 16):
                kind = "AudioStreaming-IN"
            else:
                continue
            routes.append((kind, interface.bInterfaceNumber, interface.bAlternateSetting, addr))
    summary = f"USB config {config.bConfigurationValue} (active unknown)"
    if storage:
        summary += " storage"
    for kind, number, alt, addr in routes:
        summary += f" {kind}(if={number},alt={alt},ep=0x{addr:02x})"
    if len({route[0] for route in routes}) == 2:
        summary += " [control + capture candidate only]"
    return summary


def main():
    import libusb_package
    from usb.core import USBError, NoBackendError
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--now", action="store_true", help="include existing Apple USB devices")
    args = parser.parse_args()

    def devices():
        return {(d.bus, d.address, d.idProduct): d
                for d in libusb_package.find(find_all=True, idVendor=0x05ac)}

    try:
        before = set()
        if not args.now:
            input("Start with the iPod disconnected. Press Return to take a baseline. ")
            before = set(devices())
            input("Connect the iPod, wait for detection, then press Return. ")
        found = devices()
        added = found.keys() - before
        if not added:
            print("No new Apple USB device detected. Check the data cable and port.")
            return 1
        for key in sorted(added):
            device = found[key]
            print(f"Apple USB 05ac:{device.idProduct:04x}, configurations={device.bNumConfigurations}")
            for config in device:
                print(describe(config))
        return 0
    except (USBError, NoBackendError, OSError) as exc:
        print(f"Could not inspect USB ({type(exc).__name__}). Check backend and connection.")
        return 2


if __name__ == "__main__":
    sys.exit(main())
