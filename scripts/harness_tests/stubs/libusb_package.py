"""Spy stand-in for libusb-package. Never touches USB.

PODBAHN_STUB names a JSON file: {"finds": [[device, ...], ...], "log": path}.
Each find() takes the next list and the last one repeats. A device is
{"pid", "bus", "address", "active", "configs": {"1": [[class, subclass, endpoints]]}}.
Every configuration write is appended to the log.
"""
import json
import os
import time


class Endpoint:
    def __init__(self, address, attributes, packet):
        self.bEndpointAddress, self.bmAttributes, self.wMaxPacketSize = address, attributes, packet


class Interface(list):
    def __init__(self, number, cls, sub, endpoints):
        super().__init__(Endpoint(*e) for e in endpoints)
        self.bInterfaceNumber, self.bInterfaceClass, self.bInterfaceSubClass = number, cls, sub


class Config(list):
    def __init__(self, value, interfaces):
        super().__init__(Interface(n, *i) for n, i in enumerate(interfaces))
        self.bConfigurationValue = value


class Device:
    def __init__(self, spec, log):
        self.spec, self.log = spec, log
        self.idProduct, self.bus, self.address = spec["pid"], spec["bus"], spec["address"]
        self.active = spec["active"]

    def __iter__(self):
        return (Config(int(value), i) for value, i in self.spec["configs"].items())

    def get_active_configuration(self):
        return Config(self.active, [])

    def set_configuration(self, value):
        with open(self.log, "a", encoding="utf-8") as log:
            log.write(f"{value}\n")
        self.active = value
        if self.spec.get("hang_on_set"):
            time.sleep(60)


def find(find_all=False, idVendor=None, idProduct=None):
    path = os.environ.get("PODBAHN_STUB")
    if not path:
        return []
    with open(path, encoding="utf-8") as handle:
        stub = json.load(handle)
    counter = path + ".calls"
    call = int(open(counter).read()) if os.path.exists(counter) else 0
    with open(counter, "w") as handle:
        handle.write(str(call + 1))
    listed = stub["finds"][min(call, len(stub["finds"]) - 1)]
    return [Device(spec, stub["log"]) for spec in listed if spec["pid"] == idProduct]
