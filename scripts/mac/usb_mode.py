"""describe: print the Classic's cached descriptors. set N: request configuration N once.

The safety rules are applied by MacHarness using ClassicSwitch. Never detaches a driver.
"""
import sys

import libusb_package


def main():
    product, action = int(sys.argv[1], 16), sys.argv[2]
    found = list(libusb_package.find(find_all=True, idVendor=0x05AC, idProduct=product))
    if len(found) != 1:
        print(f"ERR {len(found)} devices for 05ac:{product:04x}; expected 1")
        return 1
    device = found[0]
    try:
        if action == "set":
            device.set_configuration(int(sys.argv[3]))
        print(f"ACTIVE {device.get_active_configuration().bConfigurationValue}")
        if action == "describe":
            for config in device:
                print(f"CONFIG {config.bConfigurationValue}")
                for h in config:
                    print(f"INTERFACE {h.bInterfaceNumber} {h.bInterfaceClass} {h.bInterfaceSubClass}")
                    for e in h:
                        print(f"ENDPOINT {e.bEndpointAddress & 128} {e.bmAttributes & 3} "
                              f"{e.bmAttributes} {e.wMaxPacketSize}")
    except Exception as exc:  # backend errors differ by platform; report, never retry
        print(f"ERR {type(exc).__name__}: {exc}")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
