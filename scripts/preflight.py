"""Turn captured host output into one first-contact result and one next step.

    python scripts/preflight.py captured.json

Pure parsing: nothing is probed, run or changed. The input is a JSON object holding
the text of each command, with null (or no key) where the tool was not found:

    sdk             "sdkmanager --list_installed"
    java            "java -version" (stderr)
    python          "python3 --version"
    emulator_help   "emulator -help"
    avds            "emulator -list-avds"
    usb             "ipod_probe.py --now"
"""
import json
import re
import sys

AVD = "podbahn-usb"
CLASSIC = "1261"


def version(text, pattern):
    match = re.search(pattern, text or "")
    return int(match.group(1)) if match else None


def result(stage, outcome, step):
    return {"stage": stage, "result": outcome, "next": step}


def assess(data):
    """Return the first stage that is not satisfied, in the order a person would fix them."""
    python = version(data.get("python"), r"Python (\d+)\.")
    if python is None:
        return result("python", "missing tool", "Install Python 3, then capture again.")
    if python < 3:
        return result("python", "wrong version", "Use Python 3, then capture again.")
    java = version(data.get("java"), r'version "(\d+)')
    if java is None:
        return result("java", "missing tool", "Install JDK 17 or newer, then capture again.")
    if java < 17:
        return result("java", "wrong version", "Point JAVA_HOME at JDK 17 or newer.")
    sdk = data.get("sdk")
    if sdk is None:
        return result("sdk", "missing tool", "Install the Android SDK command-line tools.")
    if not re.search(r"system-images;android-34;google_apis;(arm64-v8a|x86_64)\b", sdk):
        return result("sdk", "wrong target",
                      "Install the Android 14 Google APIs system image, not Google Play.")
    emulator = data.get("emulator_help")
    if emulator is None:
        return result("emulator", "missing tool", "Install the Android Emulator in SDK Manager.")
    if "-usb-passthrough" not in emulator:
        return result("emulator", "no passthrough option", "Update the Android Emulator.")
    avds = data.get("avds")
    if avds is None or AVD not in avds.split():
        return result("avd", "not created", "Run: bash scripts/mac-emulator.sh setup")
    usb = data.get("usb")
    if usb is None:
        return result("usb", "missing tool", "Run: bash scripts/first-contact.sh")
    if "Could not inspect USB" in usb:
        return result("usb", "probe failed", "Check the USB backend and cable, without sudo.")
    products = re.findall(r"Apple USB 05ac:([0-9a-f]{4})\b", usb)
    if not products:
        return result("usb", "no device", "Connect the iPod with a data cable, then probe again.")
    if len(products) > 1:
        return result("usb", "ambiguous", "Unplug other Apple devices, then probe again.")
    # A listed flag and a visible device say nothing about whether passthrough will work.
    return result("ready", f"ready to try, passthrough untested (05ac:{products[0]})",
                  f"Eject the iPod, then run: bash scripts/mac-emulator.sh start {products[0]}"
                  + ("" if products[0] == CLASSIC else " (not a Classic: read-only checks only)"))


SECRETS = (
    (r"(?i)([A-Z]:[\\/]Users[\\/]|/Users/|/home/)[^\\/\n\"']+", r"\1<user>"),
    (r"(?i)((?:iSerial(?:Number)?|serial(?: ?number)?)\s*[:=]?\s+(?:\d{1,3}\s+)?)[0-9A-Za-z-]{6,}", r"\1<serial>"),
    (r"\b[0-9A-Fa-f]{16,40}\b", "<serial>"),
    (r"(?m)^(Now playing #\d+:|Albums:).*$", r"\1 <titles removed>"),
    (r"(?mi)^(\s*(?:title|artist|album|track)\s*[:=]).*$", r"\1 <removed>"),
)


def redact(text):
    """Remove usernames in home paths, serial numbers and music titles before sharing."""
    for pattern, replacement in SECRETS:
        text = re.sub(pattern, replacement, text)
    return text


def report(data):
    found = assess(data)
    lines = [f"Stage: {found['stage']}", f"Result: {found['result']}", f"Next: {found['next']}"]
    for key in ("python", "java", "sdk", "emulator_help", "avds", "usb"):
        text = data.get(key)
        # emulator -help is long and says nothing beyond the flag.
        if key == "emulator_help" and text is not None:
            text = "-usb-passthrough listed" if "-usb-passthrough" in text else "-usb-passthrough absent"
        lines += [f"--- {key}", "(not found)" if text is None else redact(text).rstrip()]
    return "\n".join(lines) + "\n"


def main(argv):
    if len(argv) != 1:
        print(__doc__)
        return 2
    try:
        with open(argv[0], encoding="utf-8-sig") as handle:
            data = json.load(handle)
        if not isinstance(data, dict) or not all(v is None or isinstance(v, str) for v in data.values()):
            raise ValueError("expected an object of strings")
    except (OSError, ValueError) as exc:
        print(f"Cannot read input ({type(exc).__name__})")
        return 2
    print(report(data), end="")
    return 0 if assess(data)["stage"] == "ready" else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
