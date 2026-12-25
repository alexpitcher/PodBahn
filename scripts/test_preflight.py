import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

import preflight

READY = {
    "python": "Python 3.12.1\n",
    "java": 'openjdk version "17.0.9" 2023-10-17\n',
    "sdk": "  system-images;android-34;google_apis;arm64-v8a | 14 | Google APIs\n",
    "emulator_help": "  -usb-passthrough <vendor> pass a host device through\n",
    "avds": "Pixel_8\npodbahn-usb\n",
    "usb": "Apple USB 05ac:1261, configurations=2\n",
}


class Decisions(unittest.TestCase):
    def check(self, stage, result, **change):
        found = preflight.assess({**READY, **change})
        self.assertEqual((stage, result), (found["stage"], found["result"]), found)
        self.assertTrue(found["next"])
        self.assertNotIn("\n", found["next"])

    def test_missing_tools(self):
        for key, stage in (("python", "python"), ("java", "java"), ("sdk", "sdk"),
                           ("emulator_help", "emulator"), ("usb", "usb")):
            with self.subTest(key=key):
                self.check(stage, "missing tool", **{key: None})
        self.check("avd", "not created", avds=None)

    def test_wrong_versions_and_targets(self):
        self.check("python", "wrong version", python="Python 2.7.18")
        self.check("java", "wrong version", java='java version "1.8.0_392"')
        self.check("sdk", "wrong target", sdk="system-images;android-34;google_apis_playstore;arm64-v8a")
        self.check("sdk", "wrong target", sdk="system-images;android-26;google_apis;x86_64")
        self.check("emulator", "no passthrough option", emulator_help="-avd <name>")
        self.check("avd", "not created", avds="podbahn-usb-old\n")

    def test_usb(self):
        self.check("usb", "probe failed", usb="Could not inspect USB (NoBackendError).")
        self.check("usb", "no device", usb="No new Apple USB device detected.")
        self.check("usb", "ambiguous", usb=READY["usb"] * 2)

    def test_ready_never_claims_passthrough_works(self):
        found = preflight.assess(READY)
        self.assertEqual("ready", found["stage"])
        self.assertIn("untested", found["result"])
        self.assertIn("start 1261", found["next"])
        other = preflight.assess({**READY, "usb": "Apple USB 05ac:1209, configurations=2"})
        self.assertIn("not a Classic", other["next"])


class Redaction(unittest.TestCase):
    def test_private_values_are_removed(self):
        text = "\n".join([
            r"C:\Users\Jane Doe\AppData\Local\Android\Sdk",
            "/Users/jane.doe/Library/Android/sdk",
            "/home/jdoe/.cache/podbahn",
            "Serial Number: 000A27001B8C9D2E",
            "iSerial 3 8K9ABCDEFGH",
            "udid 000a27001b8c9d2e000a27001b8c9d2e",
            "Now playing #3: Secret Song / Secret Artist / Secret Album  1/200s playing",
            "Albums: [Secret Album]",
            "Title: Secret Song",
        ])
        cleaned = preflight.report({**READY, "usb": text})
        for secret in ("Jane", "jane.doe", "jdoe", "000A27001B8C9D2E", "8K9ABCDEFGH",
                       "000a27001b8c9d2e", "Secret"):
            self.assertNotIn(secret, cleaned)
        self.assertIn(r"C:\Users\<user>\AppData", cleaned)
        self.assertIn("05ac", preflight.redact("Apple USB 05ac:1261"))


class CommandLine(unittest.TestCase):
    def test_parsing_runs_no_process(self):
        with mock.patch("subprocess.Popen", side_effect=AssertionError("probe")), \
                mock.patch("os.system", side_effect=AssertionError("probe")):
            self.assertIn("Stage: ready", preflight.report(READY))

    def test_exit_status(self):
        script = str(Path(preflight.__file__))
        with tempfile.TemporaryDirectory(prefix="pre flight ") as work:
            path = Path(work) / "captured.json"
            for content, status in ((json.dumps(READY), 0), (json.dumps({}), 1), ("[1]", 2), ("{", 2)):
                with self.subTest(content=content[:10]):
                    path.write_text(content, encoding="utf-8")
                    done = subprocess.run([sys.executable, "-B", script, str(path)],
                                          capture_output=True, text=True, timeout=30)
                    self.assertEqual(status, done.returncode, done.stdout + done.stderr)


if __name__ == "__main__":
    unittest.main()
