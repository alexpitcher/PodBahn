"""Canned "diskutil list external physical". Argument: none, busy, fail or hang."""
import sys
import time

mode = sys.argv[1] if len(sys.argv) > 1 else "none"
if mode == "busy":
    print("/dev/disk9 (external, physical):\n   0:     FDisk_partition_scheme     *160.0 GB   disk9")
elif mode == "hang":
    time.sleep(60)
elif mode == "fail":
    print("Error: diskutil could not list disks")
    sys.exit(1)
