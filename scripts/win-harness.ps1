# Drive a USB iPod from Windows with PodBahn's own protocol code. Windows counterpart of
# scripts/mac-harness.sh — see docs/mac-testing.md for the shared protocol-level detail.
#
#   powershell -File scripts/win-harness.ps1 switch -Ejected   leave disk mode, then basic check
#   powershell -File scripts/win-harness.ps1 basic [-Power] [-Next]
#   powershell -File scripts/win-harness.ps1 read [-Albums]
#   powershell -File scripts/win-harness.ps1 self-test          no iPod needed
#
# "switch" works for any Apple product ID whose descriptors have the storage/HID/audio shape
# ClassicSwitch checks for, not only the Classic. Set $env:PODBAHN_PID to a different four-hex-
# digit product ID to target another model. Never run this elevated unless Windows requires it
# for the specific USB operation that fails without it.
#
# Unlike on a Mac, actually completing "switch" against real hardware on Windows may fail with a
# driver/permission error: the iPod's storage interface is normally bound to Windows' built-in
# USB Mass Storage driver, and libusb typically cannot issue SetConfiguration against a device
# that a Microsoft class driver already owns. That would need a WinUSB/libusbK driver swap (e.g.
# via Zadig) bound to the device, which is a system driver change this script does not make on
# its own. "describe"-only reads ("read", "basic" once already in HID mode) do not need that.

param(
    [Parameter(Position = 0)]
    [ValidateSet("self-test", "switch", "basic", "read")]
    [string]$Action = "self-test",

    [switch]$Ejected,
    [switch]$Power,
    [switch]$Next,
    [switch]$Albums
)

$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

function Resolve-Jdk {
    if ($env:JAVA_HOME) { return $env:JAVA_HOME }
    $candidates = @(
        "C:\Program Files\Android\Android Studio\jbr",
        "$env:LOCALAPPDATA\Android Studio\jbr",
        "$env:LOCALAPPDATA\Programs\Android Studio\jbr"
    )
    foreach ($candidate in $candidates) { if (Test-Path $candidate) { return $candidate } }
    return $null
}

if ($Action -eq "self-test") {
    # The offline checks are portable Python; see scripts/test_harness.py. Already Windows-safe.
    & python -B scripts\test_harness.py
    exit $LASTEXITCODE
}

$productId = if ($env:PODBAHN_PID) { $env:PODBAHN_PID } else { "1261" }
if ($productId -notmatch '^[0-9a-fA-F]{4}$') {
    Write-Error "PODBAHN_PID must be four hex digits"
    exit 2
}

$jdk = Resolve-Jdk
$javac = if ($jdk) { Join-Path $jdk "bin\javac.exe" } else { "javac" }
$java = if ($jdk) { Join-Path $jdk "bin\java.exe" } else { "java" }
$out = Join-Path $root "build\win-harness"
$app = Join-Path $root "app\src\main\java\org\podbahn\app"

if (Test-Path $out) { Remove-Item -Recurse -Force $out }
New-Item -ItemType Directory -Force -Path $out | Out-Null

$names = Get-Content (Join-Path $root "scripts\mac\sources.txt") | Where-Object { $_.Trim() -ne "" }
$files = $names | ForEach-Object { Join-Path $app "$($_.Trim()).java" }
$files += Join-Path $root "scripts\mac\MacHarness.java"
$files += Join-Path $root "scripts\mac\FakeIpod.java"

& $javac -d $out @files
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$venv = Join-Path $env:LOCALAPPDATA "podbahn\probe-1"
if (-not (Test-Path $venv)) {
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $venv) | Out-Null
    & python -m venv $venv
}
$venvPython = Join-Path $venv "Scripts\python.exe"
& $venvPython -c "import usb, libusb_package, hid" *> $null
if ($LASTEXITCODE -ne 0) {
    & $venvPython -m pip install --disable-pip-version-check pyusb==1.3.1 libusb-package==1.0.30.1 hidapi==0.16.0
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}

$flags = @($Action)
if ($Ejected) { $flags += "--ejected" }
if ($Power) { $flags += "--power" }
if ($Next) { $flags += "--next" }
if ($Albums) { $flags += "--albums" }

$disksCmd = @("powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", (Join-Path $root "scripts\win\disks.ps1"))

$harnessArgs = @(
    "-cp", $out, "org.podbahn.app.MacHarness", $productId,
    $venvPython, "-B", "scripts\mac\hid_bridge.py", $productId, "--",
    $venvPython, "-B", "scripts\mac\usb_mode.py", $productId, "--"
) + $disksCmd + @("--") + $flags

& $java @harnessArgs
exit $LASTEXITCODE
