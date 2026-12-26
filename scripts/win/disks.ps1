# Windows equivalent of "diskutil list external physical": print one line per external USB
# disk currently present, nothing if there is none. MacHarness refuses the switch if this
# prints anything at all, so eject the iPod (and unplug other USB disks) before running it.
# Never unmounts or ejects anything itself.
Get-CimInstance Win32_DiskDrive -ErrorAction SilentlyContinue |
    Where-Object { $_.InterfaceType -eq 'USB' } |
    ForEach-Object { "$($_.DeviceID) $($_.Model)" }
