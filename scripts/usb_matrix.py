"""Compare the Python probe and the Java guard on the synthetic layouts.

    python scripts/usb_matrix.py [summary.md]

Needs a JDK 17 or newer (JAVA_HOME or javac on PATH). Touches no USB device.
"""
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path
from types import SimpleNamespace

from ipod_probe import describe

ROOT = Path(__file__).resolve().parent.parent
FIXTURES = ROOT / "app/src/test/resources/usb/matrix.txt"
JAVA = [ROOT / "app/src/main/java/org/podbahn/app" / f"{name}.java" for name in ("CarUsbProfile", "ClassicSwitch")]
JAVA.append(ROOT / "app/src/test/java/org/podbahn/app/UsbMatrix.java")


class Config(list):
    pass


class Interface(list):
    pass


def parse(text):
    cases = []
    for line in (raw.strip() for raw in text.splitlines()):
        if not line or line.startswith("#"):
            continue
        key, *f = line.split()
        if key == "case":
            cases.append({"name": line[5:], "configs": [], "expected": {}})
        elif key == "config":
            config = Config()
            config.bConfigurationValue = int(f[0])
            cases[-1]["configs"].append(config)
        elif key == "interface":
            face = Interface()
            face.bInterfaceNumber, face.bAlternateSetting, face.bInterfaceClass, face.bInterfaceSubClass = map(int, f)
            cases[-1]["configs"][-1].append(face)
        elif key == "endpoint":
            cases[-1]["configs"][-1][-1].append(SimpleNamespace(
                bEndpointAddress=int(f[0], 16), bmAttributes=int(f[1], 16), wMaxPacketSize=int(f[2])))
        elif key == "expect":
            name = "switch" if f[0] == "switch" else f"config {f[1]}"
            cases[-1]["expected"][name] = " ".join(f[1:] if f[0] == "switch" else f[2:])
    return cases


def probe(config):
    """The probe's one-line summary as the matrix's tags."""
    text = describe(config)
    tags = [tag for tag, mark in (("storage", " storage"), ("hid-in", " HID-IN("),
                                  ("audio-in", " AudioStreaming-IN("), ("candidate", "candidate")) if mark in text]
    return " ".join(tags) or "-"


def python_decisions(cases):
    return {(case["name"], f"config {c.bConfigurationValue}"): probe(c) for case in cases for c in case["configs"]}


def java_decisions():
    home = os.environ.get("JAVA_HOME")
    tools = {name: shutil.which(name, path=str(Path(home) / "bin") if home else None) for name in ("javac", "java")}
    if not all(tools.values()):
        raise SystemExit("No JDK found. Install JDK 17 or newer and set JAVA_HOME.")
    with tempfile.TemporaryDirectory(prefix="podbahn matrix ") as work:
        subprocess.run([tools["javac"], "--release", "17", "-encoding", "UTF-8", "-d", work, *map(str, JAVA)],
                       check=True, timeout=120)
        out = subprocess.run([tools["java"], "-cp", work, "org.podbahn.app.UsbMatrix", str(FIXTURES)],
                             check=True, capture_output=True, text=True, encoding="utf-8", timeout=60).stdout
    return {(name, key): value for name, key, value in (line.split("\t") for line in out.splitlines())}


def summary(cases, python, java):
    lines = ["# USB layout decisions", "",
             "Synthetic, hypothetical layouts. Nothing here says what any real device advertises or supports.",
             "The Python probe reports candidates only; it never decides whether to switch.", "",
             "| Layout | Decision | Expected | Python | Java | Result |", "|---|---|---|---|---|---|"]
    failed = 0
    for case in cases:
        keys = [f"config {c.bConfigurationValue}" for c in case["configs"]] + ["switch"]
        for key in keys:
            expected = case["expected"].get(key)
            mine, theirs = python.get((case["name"], key), "n/a"), java.get((case["name"], key), "missing")
            bad = theirs != mine and mine != "n/a" or expected is not None and theirs != expected
            failed += bad
            lines.append(f"| {case['name']} | {key} | {expected or ''} | {mine} | {theirs} | "
                         f"{'**differs**' if bad else 'ok'} |")
    return "\n".join(lines) + "\n", failed


def main(argv):
    cases = parse(FIXTURES.read_text(encoding="utf-8"))
    text, failed = summary(cases, python_decisions(cases), java_decisions())
    target = Path(argv[0]) if argv else ROOT / "build" / "usb-matrix.md"
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(text, encoding="utf-8")
    print(f"{len(cases)} layouts, {failed} disagreements. Summary: {target}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
