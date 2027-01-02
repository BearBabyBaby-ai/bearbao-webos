# Installer helper: close every background process that runs from the WebOS install folder (the app and all its helper processes).
# Folders come from environment variables (or -Dirs, base64) so that any path is safe. Exit 0 = all closed, 3 = something is still running.
param([string]$Exe, [switch]$Ui, [string]$Dirs)
if (-not $Exe) { $Exe = $env:WEBOS_EXE }
if (-not $Exe) { $Exe = $env:WEBOS_EXE }
if ($Dirs) { $raw = [Text.Encoding]::Unicode.GetString([Convert]::FromBase64String($Dirs)) -split '\|' } else { $raw = @($env:WEBOS_DIR1, $env:WEBOS_DIR2, $env:WEBOS_DIR3) }
$list = @($raw | Where-Object { $_ -and $_.Length -gt 3 } | ForEach-Object { $_.TrimEnd('\') + '\' } | Select-Object -Unique)
function Find-WebOS {
  Get-CimInstance Win32_Process -ErrorAction Stop | Where-Object {
    $p = $_.ExecutablePath
    $p -and $_.ProcessId -ne $PID -and $_.Name -notlike 'Uninstall*' -and @($list | Where-Object { $p.StartsWith($_, [StringComparison]::OrdinalIgnoreCase) }).Count -gt 0
  }
}
# started "as administrator": its path cannot be read from a normal installer
function Find-Hidden { Get-CimInstance Win32_Process -Filter "Name='$Exe'" -ErrorAction Stop | Where-Object { -not $_.ExecutablePath } }
function Stop-All {
  for ($i = 0; $i -lt 12; $i++) {
    $left = @(Find-WebOS)
    if (-not $left.Count) { return }
    $left | ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
    Start-Sleep -Milliseconds 500
  }
}
try {
  $found = @(Find-WebOS)
  # ask the window to close first, so the app can finish by itself
  $asked = $false
  foreach ($x in @($found | Where-Object { $_.Name -eq $Exe })) { $q = Get-Process -Id $x.ProcessId -ErrorAction SilentlyContinue; if ($q -and $q.MainWindowHandle -ne 0) { [void]$q.CloseMainWindow(); $asked = $true } }
  if ($asked) { for ($i = 0; $i -lt 10 -and @(Find-WebOS | Where-Object { $_.Name -eq $Exe }).Count; $i++) { Start-Sleep -Milliseconds 500 } }
  if ($found.Count) { Stop-All; Start-Sleep -Milliseconds 500 }
  if ($Ui -and @(Find-Hidden).Count) {
    # Windows asks for permission once, then the same script runs as administrator
    $b = [Convert]::ToBase64String([Text.Encoding]::Unicode.GetBytes(($list -join '|')))
    $a = '-NoProfile -NonInteractive -ExecutionPolicy Bypass -File "' + $PSCommandPath + '" -Exe "' + $Exe + '" -Dirs ' + $b
    try { Start-Process powershell.exe -ArgumentList $a -Verb RunAs -WindowStyle Hidden -Wait } catch { }
  }
  if (@(Find-WebOS).Count) { exit 3 }
  if (@(Find-Hidden | Where-Object { $_.Name -eq $Exe }).Count) { exit 3 }
  exit 0
} catch { exit 1 }
