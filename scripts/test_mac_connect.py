"""Offline checks for the guided Mac connection: fake command outputs, no USB, no emulator."""
import unittest
from pathlib import Path

import mac_connect


def ioreg(*devices):
    text = "+-o Root  <class IORegistryEntry>\n"
    for vendor, product in devices:
        text += (f"  +-o Thing@0100000  <class IOUSBHostDevice>\n    |   {{\n"
                 f'    |     "idProduct" = {product}\n    |     "idVendor" = {vendor}\n'
                 f'    |     "USB Serial Number" = "000A27001D2B3C4D"\n    |   }}\n')
    return text


IPOD = (1452, 0x1261)


class Fake(mac_connect.System):
    def __init__(self, answers=(), devices=((IPOD,),), disks=("",), guest="", avds=mac_connect.AVD,
                 logcat="", start=0):
        self.answers, self.devices, self.disks = list(answers), list(devices), list(disks)
        self.guest, self.avds, self.logcat, self.start = guest, avds, logcat, start
        self.output, self.ran, self.captured = [], [], []

    def capture(self, command, timeout=120):
        self.captured.append(command)
        name = Path(command[0]).name
        if name == "ioreg":
            return 0, ioreg(*(self.devices.pop(0) if len(self.devices) > 1 else self.devices[0]))
        if name == "diskutil":
            return 0, self.disks.pop(0) if len(self.disks) > 1 else self.disks[0]
        if name == "emulator":
            return 0, self.avds
        if "lsusb" in command:
            return 0, self.guest
        if "logcat" in command:
            return 0, self.logcat
        return 0, ""

    def run(self, command):
        self.ran.append(command[1:])
        return self.start if "start" in command else 0

    def ask(self, prompt):
        self.output.append(prompt)
        return self.answers.pop(0) if self.answers else "q"

    def say(self, text=""):
        self.output.append(text)

    def sdk(self):
        return Path("sdk")

    def text(self):
        return "\n".join(self.output)

    def killed(self):
        return any("kill" in c for c in self.captured)


class Discovery(unittest.TestCase):
    def test_only_ipods_are_found(self):
        others = [(1452, 0x0267), (1452, 0x8104), (1133, 0x1261)]
        self.assertEqual(["1261"], mac_connect.find_ipods(ioreg(*others, IPOD)))
        self.assertEqual([], mac_connect.find_ipods(""))

    def test_serial_numbers_never_reach_the_screen(self):
        system = Fake(answers=["", ""], guest="Bus 001 Device 002: ID 05ac:1261")
        mac_connect.main(system, [])
        self.assertNotIn("000A27001D2B3C4D", system.text())

    def test_two_devices_are_not_guessed_between(self):
        system = Fake(answers=["q"], devices=[(IPOD, (1452, 0x1262))])
        self.assertEqual(1, mac_connect.main(system, []))
        self.assertEqual([], system.ran)


class Safety(unittest.TestCase):
    def test_nothing_runs_while_a_disk_is_attached(self):
        system = Fake(answers=["", "q"], disks=["/dev/disk4 (external, physical):"])
        self.assertEqual(1, mac_connect.main(system, []))
        self.assertEqual([], system.ran)

    def test_emulator_success_is_claimed_only_when_the_guest_sees_the_device(self):
        system = Fake(answers=["", ""], guest="ID 1d6b:0002")
        mac_connect.main(system, [])
        self.assertIn("cannot see the iPod", system.text())
        self.assertNotIn("can see the iPod.", system.text())
        self.assertTrue(system.killed())

    def test_passthrough_reports_the_apps_own_stages(self):
        system = Fake(answers=["", "", ""], guest="ID 05ac:1261",
                      logcat="12-26 10:00:00 I PodBahn : +0.4s USB inspected\n I PodBahn : +0.5s audio: no\n")
        self.assertEqual(0, mac_connect.main(system, []))
        self.assertIn("+0.4s USB inspected", system.text())
        self.assertEqual(["scripts/mac-emulator.sh", "start", "1261"], system.ran[0])
        # The app route never asks the Mac to switch the device.
        self.assertFalse(any("switch" in c for c in system.ran))

    def test_the_switch_needs_its_word(self):
        for answer, action in (("switch", "switch"), ("", "read"), ("yes", "read")):
            system = Fake(answers=["c", answer])
            mac_connect.main(system, [])
            self.assertEqual(["scripts/mac-harness.sh", action], system.ran[-1][:2], answer)

    def test_check_changes_nothing(self):
        system = Fake()
        self.assertEqual(0, mac_connect.main(system, ["--check"]))
        self.assertEqual([], system.ran)
        self.assertIn("iPods attached: 1", system.text())


if __name__ == "__main__":
    unittest.main()
