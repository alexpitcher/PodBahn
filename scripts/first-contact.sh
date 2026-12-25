#!/usr/bin/env bash
# Mac/Linux descriptor check. Does not touch a USB configuration or claim a driver.
set -euo pipefail
cd "$(dirname "$0")/.."
root="${XDG_CACHE_HOME:-$HOME/.cache}/podbahn"
env="$root/probe-1"
mkdir -p "$root"
if [[ ! -x "$env/bin/python" ]]; then
  python3 -m venv "$env"
fi
if ! "$env/bin/python" -c 'import usb,libusb_package' 2>/dev/null; then
  "$env/bin/python" -m pip install --disable-pip-version-check pyusb==1.3.1 libusb-package==1.0.30.1
fi
"$env/bin/python" -B -m unittest discover -s scripts -p test_ipod_probe.py
report="$(mktemp "$root/contact.XXXXXXXX")"
echo "Descriptor report: $report"
"$env/bin/python" -B scripts/ipod_probe.py "$@" | tee "$report"
