"""Offline checks for the USB harness: fake iPod, stub USB modules, no hardware.

    python scripts/test_harness.py

Needs a JDK 17 or newer (JAVA_HOME or javac on PATH). Nothing is installed or downloaded.
"""
import json
import os
import shutil
import subprocess
import sys
import tempfile
import time
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MAC = ROOT / "scripts" / "mac"
HARNESS_TESTS = ROOT / "scripts" / "harness_tests"
STUBS = HARNESS_TESTS / "stubs"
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


def bash():
    # On Windows, "bash" alone can resolve to the WSL launcher. Prefer Git's.
    git = shutil.which("git")
    if os.name == "nt" and git:
        for parent in Path(git).parents:
            if (parent / "bin" / "bash.exe").exists():
                return str(parent / "bin" / "bash.exe")
    return shutil.which("bash")


def sources():
    names = (MAC / "sources.txt").read_text(encoding="utf-8").split()
    return [APP / f"{name}.java" for name in names] + [MAC / "MacHarness.java", MAC / "FakeIpod.java"]


class Compiled(unittest.TestCase):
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

    def expect(self, result, status, text):
        output = result.stdout + result.stderr
        self.assertEqual(status, result.returncode, output)
        self.assertIn(text, output)


class Harness(Compiled):
    def harness(self, *action, ipod="ok", disks=(), bridge=None, usb=None, product="1261"):
        fake = [self.java, "-cp", str(self.out), "org.podbahn.app.FakeIpod"]
        command = [self.java, "-cp", str(self.out), "org.podbahn.app.MacHarness", product,
                   *(bridge or [*fake, ipod]), "--", *(usb or [*fake, "usb"]), "--",
                   *fake, "disks", *disks, "--", *action]
        return subprocess.run(command, capture_output=True, text=True, timeout=60)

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


CLASSIC = {"pid": 0x1261, "bus": 1, "address": 4, "active": 1, "configs": {
    "1": [[8, 6, [[0x81, 2, 512]]]],
    "2": [[1, 2, [[0x81, 1, 192]]], [3, 0, [[0x83, 3, 64]]]],
}}


class RealUsbHelper(Compiled):
    """The real usb_mode.py against a spy backend. Each case counts configuration writes."""

    def setUp(self):
        self.case = tempfile.TemporaryDirectory(dir=self.work.name)
        self.addCleanup(self.case.cleanup)
        self.log = Path(self.case.name) / "writes.log"

    def stub(self, *finds):
        path = Path(self.case.name) / "stub.json"
        path.write_text(json.dumps({"finds": list(finds), "log": str(self.log)}), encoding="utf-8")
        counter = Path(f"{path}.calls")
        if counter.exists():
            counter.unlink()
        return dict(os.environ, PYTHONPATH=str(STUBS), PYTHONDONTWRITEBYTECODE="1", PODBAHN_STUB=str(path))

    def writes(self):
        return self.log.read_text().split() if self.log.exists() else []

    def switch(self, *finds, product="1261", disk="none", ejected=True):
        env = self.stub(*(finds or [[CLASSIC]]))
        fake = [self.java, "-cp", str(self.out), "org.podbahn.app.FakeIpod"]
        command = [self.java, "-cp", str(self.out), "org.podbahn.app.MacHarness", product,
                   *fake, "ok", "--", sys.executable, str(MAC / "usb_mode.py"), product, "--",
                   sys.executable, str(HARNESS_TESTS / "fake_diskutil.py"), disk, "--",
                   "switch", *(["--ejected"] if ejected else [])]
        return subprocess.run(command, capture_output=True, text=True, env=env, timeout=60)

    def refused(self, text, *finds, **options):
        self.expect(self.switch(*finds, **options), 1, text)
        self.assertEqual([], self.writes())

    def test_valid_classic_is_written_once(self):
        self.expect(self.switch(), 0, "Configuration 1 -> 2")
        self.assertEqual(["2"], self.writes())

    def test_other_product_with_the_same_shape_is_written_once(self):
        self.expect(self.switch([dict(CLASSIC, pid=0x9999)], product="9999"), 0, "Configuration 1 -> 2")
        self.assertEqual(["2"], self.writes())

    def test_malformed_product(self):
        for product in ("126", "12611", "zzzz", "0x1261", ""):
            with self.subTest(product=product):
                self.refused("four hex digits", product=product)

    def test_replaced_between_describe_and_set(self):
        self.refused("device changed", [CLASSIC], [dict(CLASSIC, address=5)])

    def test_removed_before_set(self):
        self.refused("0 devices", [CLASSIC], [])

    def test_two_devices(self):
        self.refused("2 devices", [CLASSIC, dict(CLASSIC, address=5)])

    def test_mode_changed_before_set(self):
        self.refused("active configuration changed", [CLASSIC], [dict(CLASSIC, active=2)])

    def test_already_out_of_disk_mode(self):
        self.refused("unexpected source or target", [dict(CLASSIC, active=2)])

    def test_busy_disk(self):
        self.refused("external disk is still attached", disk="busy")

    def test_failed_disk_check(self):
        self.refused("could not list disks", disk="fail")

    def test_missing_confirmation(self):
        self.refused("eject the iPod", ejected=False)

    def direct(self, *args, device=CLASSIC):
        command = [sys.executable, str(MAC / "usb_mode.py"), *args]
        return subprocess.run(command, capture_output=True, text=True, env=self.stub([device]), timeout=30)

    def test_direct_helper_refuses(self):
        for text, args, device in (
                ("set needs", ["1261", "set", "2"], CLASSIC),
                ("four hex digits", ["12610", "set", "2", "1", "4", "1"], CLASSIC),
                ("unexpected source or target", ["1261", "set", "1", "1", "4", "1"], CLASSIC),
                ("unknown action", ["1261", "reset"], CLASSIC)):
            with self.subTest(args=args):
                self.expect(self.direct(*args, device=device), 1, text)
                self.assertEqual([], self.writes())

    def test_other_models_can_still_be_described(self):
        self.expect(self.direct("9999", "describe", device=dict(CLASSIC, pid=0x9999)), 0, "DEVICE 9999 1 4")
        self.assertEqual([], self.writes())

    def test_other_models_can_also_be_set(self):
        other = dict(CLASSIC, pid=0x9999)
        self.expect(self.direct("9999", "set", "2", "1", "4", "1", device=other), 0, "ACTIVE 2")
        self.assertEqual(["2"], self.writes())

    @unittest.skipUnless(bash(), "no bash")
    def test_shell_override_refuses_a_malformed_pid_before_doing_anything(self):
        env = dict(self.stub([CLASSIC]), PODBAHN_PID="12x1", XDG_CACHE_HOME=self.case.name,
                   JAVA_HOME=str(Path(self.case.name) / "no jdk"))
        result = subprocess.run([bash(), "scripts/mac-harness.sh", "switch", "--ejected"],
                                cwd=ROOT, capture_output=True, text=True, env=env, timeout=30)
        self.expect(result, 2, "four hex digits")
        self.assertFalse((Path(self.case.name) / "podbahn").exists())
        self.assertEqual([], self.writes())


def alive(pid):
    if os.name != "nt":
        try:
            os.kill(pid, 0)
            return True
        except OSError:
            return False
    import ctypes  # os.kill would terminate the process on Windows.
    kernel = ctypes.windll.kernel32
    handle = kernel.OpenProcess(0x1000, False, pid)
    if not handle:
        return False
    code = ctypes.c_ulong()
    kernel.GetExitCodeProcess(handle, ctypes.byref(code))
    kernel.CloseHandle(handle)
    return code.value == 259


class Deadlines(Compiled):
    LIMIT = "-Dpodbahn.helper.ms=3000"

    def setUp(self):
        self.case = tempfile.TemporaryDirectory(dir=self.work.name)
        self.addCleanup(self.case.cleanup)
        self.log = Path(self.case.name) / "helper.log"

    def run_harness(self, fault=None, *action, disk="none", usb=None, env=None):
        fake = [self.java, "-cp", str(self.out), "org.podbahn.app.FakeIpod"]
        bridge = [*fake, "ok"]
        if fault:
            bridge = [sys.executable, str(HARNESS_TESTS / "fault_helper.py"), fault, str(self.log),
                      "::", *bridge]
        command = [self.java, self.LIMIT, "-cp", str(self.out), "org.podbahn.app.MacHarness", "1261",
                   *bridge, "--", *(usb or [*fake, "usb"]), "--",
                   sys.executable, str(HARNESS_TESTS / "fake_diskutil.py"), disk, "--",
                   *(action or ["basic"])]
        started = time.monotonic()
        result = subprocess.run(command, capture_output=True, text=True, timeout=60, env=env)
        self.assertLess(time.monotonic() - started, 30, "a wait was not bounded")
        return result

    def lines(self):
        return self.log.read_text(encoding="utf-8").split("\n")

    def assert_reaped(self):
        self.assertFalse(alive(int(self.lines()[0])), "helper left running")

    def assert_fresh_run_works(self):
        self.expect(self.run_harness(), 0, "Simple Remote version")

    def test_version_line_followed_by_failure_is_a_failure(self):
        result = self.run_harness("die-after-version", "basic", "--power")
        self.assertIn("Simple Remote version", result.stdout)
        self.expect(result, 1, "FAILED")
        with self.assertRaises(AssertionError):
            self.expect(result, 0, "Simple Remote version")

    def test_hung_startup(self):
        self.expect(self.run_harness("hang-start"), 1, "did not answer")
        self.assert_reaped()
        self.assert_fresh_run_works()

    def test_hung_write_is_not_repeated(self):
        self.expect(self.run_harness("hang-reply"), 1, "did not answer")
        self.assertEqual(1, sum(line.startswith("W ") for line in self.lines()))
        self.assert_reaped()
        self.assert_fresh_run_works()

    def test_early_end_of_output(self):
        self.expect(self.run_harness("eof"), 1, "helper stopped")
        self.assert_reaped()
        self.assert_fresh_run_works()

    def test_large_stderr_does_not_stall(self):
        result = self.run_harness("stderr-flood")
        self.expect(result, 0, "Simple Remote version")
        self.assertLess(len(result.stderr), 100_000)

    def test_hung_disk_check(self):
        self.expect(self.run_harness(None, "switch", "--ejected", disk="hang"), 1, "did not answer")

    def test_hung_switch_is_written_once(self):
        stub = Path(self.case.name) / "stub.json"
        writes = Path(self.case.name) / "writes.log"
        stub.write_text(json.dumps({"finds": [[dict(CLASSIC, hang_on_set=True)]], "log": str(writes)}),
                        encoding="utf-8")
        env = dict(os.environ, PYTHONPATH=str(STUBS), PYTHONDONTWRITEBYTECODE="1", PODBAHN_STUB=str(stub))
        usb = [sys.executable, str(MAC / "usb_mode.py"), "1261"]
        self.expect(self.run_harness(None, "switch", "--ejected", usb=usb, env=env), 1, "did not answer")
        self.assertEqual(["2"], writes.read_text().split())


if __name__ == "__main__":
    unittest.main()
