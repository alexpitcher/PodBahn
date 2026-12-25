"""Run transcript fixtures without Gradle or Android, using the harness's JDK lookup.

    python scripts/replay.py                 every fixture
    python scripts/replay.py detach-during-skip
"""
import subprocess
import sys
import tempfile
from pathlib import Path

from test_harness import APP, MAC, ROOT, tool

FIXTURES = ROOT / "app" / "src" / "test" / "resources" / "replay"


def main(names):
    files = [FIXTURES / f"{name}.replay" for name in names] or sorted(FIXTURES.glob("*.replay"))
    missing = [f.name for f in files if not f.is_file()]
    if missing:
        print("No such fixture: " + ", ".join(missing))
        return 2
    sources = [APP / f"{name}.java" for name in (MAC / "sources.txt").read_text().split()]
    with tempfile.TemporaryDirectory(prefix="podbahn replay ") as work:
        subprocess.run([tool("javac"), "--release", "17", "-encoding", "UTF-8", "-d", work,
                        *map(str, sources), str(ROOT / "app/src/test/java/org/podbahn/app/Replay.java")],
                       check=True, timeout=120)
        return subprocess.run([tool("java"), "-cp", work, "org.podbahn.app.Replay", *map(str, files)],
                              timeout=60).returncode


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
