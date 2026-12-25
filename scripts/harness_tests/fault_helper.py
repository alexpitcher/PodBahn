"""Sits between MacHarness and a helper and misbehaves on purpose.

    fault_helper.py MODE LOG :: COMMAND...

MODE: hang-start, hang-reply, eof, stderr-flood or die-after-version.
LOG receives this process's ID, then every line MacHarness sends.
"""
import os
import subprocess
import sys
import time


def main():
    mode, log = sys.argv[1], sys.argv[2]
    command = sys.argv[sys.argv.index("::") + 1:]

    def note(text):
        with open(log, "a", encoding="utf-8") as handle:
            handle.write(text + "\n")

    note(str(os.getpid()))
    if mode == "hang-start":
        time.sleep(60)
    if mode == "stderr-flood":
        sys.stderr.write(("x" * 99 + "\n") * 20000)  # 2 MB, far past any pipe buffer
        sys.stderr.flush()
    child = subprocess.Popen(command, stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True)
    print(child.stdout.readline(), end="", flush=True)  # DESC
    replies = 0  # the second reply is the version
    for line in sys.stdin:
        note(line.strip())
        if mode == "eof" or (mode == "die-after-version" and replies >= 2 and line.startswith("W ")):
            break
        if mode == "hang-reply":
            time.sleep(60)
        child.stdin.write(line)
        child.stdin.flush()
        answer = child.stdout.readline()
        replies += answer.startswith("R ")
        print(answer, end="", flush=True)
    child.kill()
    child.wait()
    return 3


if __name__ == "__main__":
    sys.exit(main())
