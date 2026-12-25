"""Offline checks for the USB harness: fake iPod, stub USB modules, no hardware.

    python scripts/test_harness.py

Needs a JDK 17 or newer (JAVA_HOME or javac on PATH). Nothing is installed or downloaded.
"""
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MAC = ROOT / "scripts" / "mac"
STUBS = ROOT / "scripts" / "harness_tests" / "stubs"
APP = ROOT / "app" / "src" / "main" / "java" / "org" / "podbahn" / "app"


def tool(name):
    home = os.environ.get("JAVA_HOME")
    if home:
        found = shutil.which(name, path=str(Path(home) / "bin"))
        if found:
            return found
        raise SystemExit(f"JAVA_HOME={home} has no {name}. Point it at a JDK 17 or newer.")
    found = shutil.which(name)
    if not found:
        raise SystemExit(f"No {name} found. Install a JDK 17 or newer and set JAVA_HOME.")
    return found


def sources():
    names = (MAC / "sources.txt").read_text(encoding="utf-8").split()
    return [APP / f"{name}.java" for name in names] + [MAC / "MacHarness.java", MAC / "FakeIpod.java"]


class Harness(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        # A space in the path catches quoting mistakes.
        cls.work = tempfile.TemporaryDirectory(prefix="podbahn harness ")
        cls.out = Path(cls.work.name) / "class files"
        cls.java = tool("java")
        subprocess.run([tool("javac"), "--release", "17", "-encoding", "UTF-8", "-d", str(cls.out),
                        *map(str, sources())], check=True, timeout=120)

    @classmethod
    def tearDownClass(cls):
        cls.work.cleanup()

    def harness(self, *action, ipod="ok", disks=(), bridge=None, usb=None, product="1261"):
        fake = [self.java, "-cp", str(self.out), "org.podbahn.app.FakeIpod"]
        command = [self.java, "-cp", str(self.out), "org.podbahn.app.MacHarness", product,
                   *(bridge or [*fake, ipod]), "--", *(usb or [*fake, "usb"]), "--",
                   *fake, "disks", *disks, "--", *action]
        return subprocess.run(command, capture_output=True, text=True, timeout=60)

    def expect(self, result, status, text):
        output = result.stdout + result.stderr
        self.assertEqual(status, result.returncode, output)
        self.assertIn(text, output)

    def test_source_list_is_free_of_android(self):
        for source in sources():
            self.assertNotIn("import android", source.read_text(encoding="utf-8"), source.name)

    def test_basic(self):
        self.expect(self.harness("basic", "--power", "--next"), 0, "Simple Remote version")

    def test_read(self):
        self.expect(self.harness("read"), 0, "Now playing #0")

    def test_switch(self):
        self.expect(self.harness("switch", "--ejected"), 0, "Configuration 1 -> 2")

    def test_switch_needs_ejection(self):
        self.expect(self.harness("switch"), 1, "eject the iPod")

    def test_switch_refuses_an_attached_disk(self):
        self.expect(self.harness("switch", "--ejected", disks=["busy"]), 1, "external disk is still attached")

    def test_authentication_required(self):
        self.expect(self.harness("basic", ipod="auth"), 1, "AUTH_REQUIRED")

    def helper(self, script, *args):
        env = dict(os.environ, PYTHONPATH=str(STUBS), PYTHONDONTWRITEBYTECODE="1")
        return [sys.executable, str(MAC / script), *args], env

    def test_hid_bridge_with_stub(self):
        command, env = self.helper("hid_bridge.py", "1261")
        result = subprocess.run(command, input="W 0100\nR 5\n", capture_output=True, text=True,
                                env=env, timeout=30)
        self.assertEqual(["DESC 85017508953f8102953f9102", "OK 2", "TIMEOUT"], result.stdout.split("\n")[:3])

    def test_usb_helper_with_no_device(self):
        command, env = self.helper("usb_mode.py", "1261", "describe")
        result = subprocess.run(command, capture_output=True, text=True, env=env, timeout=30)
        self.expect(result, 1, "0 devices")


if __name__ == "__main__":
    unittest.main()
