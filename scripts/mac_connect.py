"""Guided first connection of a real iPod to PodBahn from a Mac.

    bash scripts/connect.sh

Finds the iPod itself, walks through ejecting it, runs the app in the emulator if the
emulator can actually see the device, and otherwise offers the protocol check that runs
directly on the Mac. Nothing is switched without typing the word it asks for. No serial
numbers, names of your music or other identifiers are printed or saved by this script.

    python3 scripts/mac_connect.py --check     only look, change nothing
"""
import os
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
AVD = "podbahn-usb"
SERIAL = "emulator-5580"
CLASSIC = "1261"
APPLE = 0x05AC


class System:
    """Everything that touches the computer. Tests replace it."""

    def capture(self, command, timeout=120):
        try:
            done = subprocess.run(command, capture_output=True, text=True, timeout=timeout, cwd=ROOT)
        except FileNotFoundError:
            return 127, ""
        except subprocess.TimeoutExpired:
            return 124, ""
        return done.returncode, done.stdout + done.stderr

    def run(self, command):
        """With the person watching: output goes straight to the terminal."""
        return subprocess.call(command, cwd=ROOT)

    def ask(self, prompt):
        try:
            return input(prompt).strip()
        except EOFError:
            return "q"

    def say(self, text=""):
        print(text, flush=True)

    def sdk(self):
        return Path(os.environ.get("ANDROID_HOME") or Path.home() / "Library" / "Android" / "sdk")


def find_ipods(ioreg):
    """Product IDs of attached iPods from `ioreg -p IOUSB -l -w0`. Serial numbers are never read."""
    found = []
    for block in re.split(r"\n(?=[| ]*\+-o )", ioreg or ""):
        vendor = re.search(r'"idVendor" = (\d+)', block)
        product = re.search(r'"idProduct" = (\d+)', block)
        if not vendor or not product or int(vendor.group(1)) != APPLE:
            continue
        number = int(product.group(1))
        # iPods are 05ac:12xx and 13xx; keyboards, trackpads and hubs are not.
        if 0x1200 <= number < 0x1400:
            found.append(f"{number:04x}")
    return found


def look(system):
    code, text = system.capture(["ioreg", "-p", "IOUSB", "-l", "-w0"])
    if code != 0:
        return None
    return find_ipods(text)


def disks(system):
    code, text = system.capture(["diskutil", "list", "external", "physical"])
    # A failed check counts as a disk still attached.
    return text.strip() if code == 0 else "unknown"


def one_ipod(system):
    while True:
        ipods = look(system)
        if ipods is None:
            system.say("Could not list USB devices. This script needs macOS.")
            return None
        if len(ipods) == 1:
            kind = "iPod Classic" if ipods[0] == CLASSIC else "iPod or iPhone-family device"
            system.say(f"Found one {kind}.")
            return ipods[0]
        problem = "No iPod found." if not ipods else "More than one Apple device found. Leave only the iPod plugged in."
        if system.ask(f"{problem} Fix that and press Return (q to stop). ").lower() == "q":
            return None


def released(system):
    while disks(system):
        if system.ask("Eject the iPod in Finder (leave the cable in), unplug other external drives, "
                      "then press Return (q to stop). ").lower() == "q":
            return False
    system.say("No external disk is attached to the Mac.")
    return True


def adb(system, *args):
    return system.capture([str(system.sdk() / "platform-tools" / "adb"), "-s", SERIAL, *args])


def guest_sees(system, product):
    code, text = adb(system, "shell", "lsusb")
    return code == 0 and f"05ac:{product}" in text.lower()


def emulator_ready(system):
    code, text = system.capture([str(system.sdk() / "emulator" / "emulator"), "-list-avds"])
    return code == 0 and AVD in text.split()


def stage_lines(logcat):
    """The app's own redacted stage log: `I PodBahn : +1.2s USB inspected`."""
    return [m.group(1).strip() for m in re.finditer(r"PodBahn\s*:\s*(\+\d.*)", logcat or "")]


def run_app(system, product):
    if not emulator_ready(system):
        system.say("The emulator for USB has not been set up yet. It is needed once.")
        if system.ask("Unplug the iPod, then press Return to set it up (s to skip). ").lower() in ("s", "q"):
            return False
        if system.run(["bash", "scripts/mac-emulator.sh", "setup"]) != 0:
            system.say("Setup did not finish. The message above says what is missing.")
            return False
        system.ask("Plug the iPod in, eject it in Finder, then press Return. ")
        product = one_ipod(system)
        if product is None or not released(system):
            return False
    system.say("Starting the emulator and installing the app. This takes a few minutes the first time.")
    if system.run(["bash", "scripts/mac-emulator.sh", "start", product]) != 0:
        system.say("The emulator did not start with the iPod. Nothing was changed on the iPod.")
        adb(system, "emu", "kill")
        return False
    if not guest_sees(system, product):
        system.say("The emulator cannot see the iPod: macOS has kept it. That is not a fault in the app.")
        adb(system, "emu", "kill")
        return False
    system.say("The emulator can see the iPod.")
    system.say("Use the app in the emulator window. Allow USB access and audio if it asks.")
    system.say("If it says the iPod is in disk mode, that is deliberate: an emulator cannot switch it safely.")
    system.ask("Press Return here when you have seen enough. ")
    code, text = adb(system, "logcat", "-d", "-s", "PodBahn:I")
    lines = stage_lines(text) if code == 0 else []
    system.say("\nWhat the app recorded (safe to share):" if lines else "\nThe app recorded no stages.")
    for line in lines[-25:]:
        system.say("  " + line)
    adb(system, "emu", "kill")
    return True


def run_check(system, product):
    system.say("\nProtocol check from the Mac. This exercises PodBahn's protocol code, not the app or audio.")
    if not released(system):
        return 1
    if product == CLASSIC and system.ask(
            "If the iPod showed as a disk, it must be switched to accessory mode once. "
            "Type switch to do that, or press Return if it is already there. ") == "switch":
        return system.run(["bash", "scripts/mac-harness.sh", "switch", "--ejected"])
    os.environ["PODBAHN_PID"] = product
    return system.run(["bash", "scripts/mac-harness.sh", "read", "--albums"])


def main(system, args):
    if args == ["--check"]:
        ipods = look(system)
        if ipods is None:
            system.say("Could not list USB devices.")
            return 1
        system.say(f"iPods attached: {len(ipods)}")
        system.say("External disks attached: " + ("yes or unknown" if disks(system) else "no"))
        system.say("USB emulator set up: " + ("yes" if emulator_ready(system) else "no"))
        return 0
    system.say("PodBahn: connect an iPod. Nothing here has been proven with a real one yet.\n")
    product = one_ipod(system)
    if product is None or not released(system):
        return 1
    choice = system.ask("Return to run the app in the emulator, or type c for the Mac protocol check only. ").lower()
    if choice == "q":
        return 1
    if choice != "c":
        run_app(system, product)
        if system.ask("\nAlso run the Mac protocol check? Type y, or press Return to finish. ").lower() != "y":
            return 0
        product = one_ipod(system)
        if product is None:
            return 1
    code = run_check(system, product)
    system.say("\nUnplug the iPod to return it to normal. Remove any track or album names before sharing output.")
    return code


if __name__ == "__main__":
    sys.exit(main(System(), sys.argv[1:]))
