"""Carries raw HID reports between MacHarness and macOS. No protocol logic lives here.

Uses the driver macOS already has on the HID interface: nothing is detached and no
root is needed. Lines on stdin are "W <hex>" or "R <milliseconds>".
"""
import sys

try:
    import hidraw as hid  # Linux: keep the kernel HID driver attached
except ImportError:
    import hid


def say(line):
    print(line, flush=True)


def main():
    product = int(sys.argv[1], 16)
    paths = sorted({d["path"] for d in hid.enumerate(0x05AC, product)})
    if len(paths) != 1:
        say(f"ERR {len(paths)} HID interfaces for 05ac:{product:04x}; expected 1")
        return 1
    device = hid.device()
    try:
        device.open_path(paths[0])
        say("DESC " + bytes(device.get_report_descriptor()).hex())
        for line in sys.stdin:
            op, _, arg = line.strip().partition(" ")
            if op == "W":
                say(f"OK {device.write(bytes.fromhex(arg))}")
            elif op == "R":
                data = bytes(device.read(1024, max(1, int(arg))))
                say("R " + data.hex() if data else "TIMEOUT")
    except (OSError, ValueError) as exc:
        say(f"ERR {type(exc).__name__}: {exc}")
        return 1
    finally:
        device.close()
    return 0


if __name__ == "__main__":
    sys.exit(main())
