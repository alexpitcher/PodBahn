"""Read descriptors, or request a configuration once on an Apple USB device.

    usb_mode.py PID describe
    usb_mode.py PID set TARGET BUS ADDRESS ACTIVE

"describe" is read-only and works for any Apple product ID. "set" works for any
product ID too; the descriptor-shape check (storage in the active configuration,
HID input plus audio capture and no storage in the target) is what gates it, not
the product ID itself. It needs the bus, address and active configuration that
"describe" reported, so a replaced or changed device is left alone. The ejection
and disk gates live in MacHarness; do not call "set" by hand. Never detaches a driver.
"""
import re
import sys

import libusb_package


class Refused(Exception):
    pass


def classes(config):
    return {h.bInterfaceClass for h in config}


def run(argv):
    if len(argv) < 2 or not re.fullmatch(r"[0-9a-fA-F]{4}", argv[0]):
        raise Refused("usage: PID(four hex digits) describe|set ...")
    product, action = int(argv[0], 16), argv[1]
    if action not in ("describe", "set"):
        raise Refused("unknown action")
    if action == "set":
        if len(argv) != 6 or not all(value.isdecimal() for value in argv[2:]):
            raise Refused("set needs TARGET BUS ADDRESS ACTIVE from describe")
    found = list(libusb_package.find(find_all=True, idVendor=0x05AC, idProduct=product))
    if len(found) != 1:
        raise Refused(f"{len(found)} devices for 05ac:{product:04x}; expected 1")
    device = found[0]
    if device.idProduct != product:
        raise Refused("device identity changed")
    active = device.get_active_configuration().bConfigurationValue
    if action == "set":
        target, bus, address, expected = map(int, argv[2:])
        if (device.bus, device.address) != (bus, address):
            raise Refused("device changed since it was described")
        if active != expected:
            raise Refused("active configuration changed since it was described")
        configs = {config.bConfigurationValue: config for config in device}
        if (target == active or target not in configs or active not in configs
                or 8 not in classes(configs[active])
                or 8 in classes(configs[target]) or 3 not in classes(configs[target])):
            raise Refused("unexpected source or target configuration")
        device.set_configuration(target)
        print(f"ACTIVE {device.get_active_configuration().bConfigurationValue}")
        return
    print(f"ACTIVE {active}")
    print(f"DEVICE {device.idProduct:04x} {device.bus} {device.address}")
    for config in device:
        print(f"CONFIG {config.bConfigurationValue}")
        for h in config:
            print(f"INTERFACE {h.bInterfaceNumber} {h.bInterfaceClass} {h.bInterfaceSubClass}")
            for e in h:
                print(f"ENDPOINT {e.bEndpointAddress & 128} {e.bmAttributes & 3} "
                      f"{e.bmAttributes} {e.wMaxPacketSize}")


def main():
    try:
        run(sys.argv[1:])
    except Refused as exc:
        print(f"ERR {exc}")
        return 1
    except Exception as exc:  # backend errors differ by platform; report, never retry
        print(f"ERR {type(exc).__name__}: {exc}")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
