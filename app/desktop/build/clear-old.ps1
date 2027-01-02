# Installer helper: the old uninstaller could not remove the old version, so move its files out of the way and install over it.
# A file that is in use can normally still be renamed. If one cannot even be renamed or written, everything is put back and
# the names of the programs that hold it are written to -Out (UTF-16). Exit 0 = ready to install, 4 = blocked, 1 = helper failed.
param([string]$Out)
$dir = "$env:WEBOS_OLD".TrimEnd('\')
try {
  if ($dir.Length -lt 6 -or -not (Test-Path -LiteralPath $dir)) { exit 0 }
  # only touch a folder that really is a WebOS installation
  if (-not (Test-Path -LiteralPath "$dir\resources\app.asar") -and -not (Test-Path -LiteralPath "$dir\$env:WEBOS_EXE") -and -not (Test-Path -LiteralPath "$dir\resources\app")) { exit 0 }
  # leftovers of an earlier run
  Get-ChildItem -LiteralPath $dir -Directory -Force -Filter '.webos-old-*' | ForEach-Object { Remove-Item -LiteralPath $_.FullName -Recurse -Force -ErrorAction SilentlyContinue }
  $bak = "$dir\.webos-old-$PID"
  $files = @(Get-ChildItem -LiteralPath $dir -Recurse -File -Force | Where-Object { $_.FullName -notlike "$dir\.webos-old-*" })
  $moved = New-Object Collections.ArrayList
  $stuck = @()
  foreach ($f in $files) {
    $to = $bak + $f.FullName.Substring($dir.Length)
    [void][IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($to))
    $ok = $false
    for ($i = 0; $i -lt 10 -and -not $ok; $i++) {
      try { [IO.File]::Move($f.FullName, $to); [void]$moved.Add(@($f.FullName, $to)); $ok = $true } catch { if ($i -lt 9 -and $stuck.Count -lt 2) { Start-Sleep -Milliseconds 500 } }
    }
    # cannot be renamed, but can be overwritten: leave it in place
    if (-not $ok) { try { $s = [IO.File]::Open($f.FullName, 'Open', 'Write', 'ReadWrite,Delete'); $s.Close(); $ok = $true } catch { } }
    if (-not $ok) { $stuck += $f.FullName; if ($stuck.Count -ge 5) { break } }
  }
  if (-not $stuck.Count) {
    Remove-Item -LiteralPath $bak -Recurse -Force -ErrorAction SilentlyContinue
    exit 0
  }
  foreach ($m in $moved) { try { [IO.File]::Move($m[1], $m[0]) } catch { } }
  Remove-Item -LiteralPath $bak -Recurse -Force -ErrorAction SilentlyContinue
  $names = @()
  try {
    Add-Type @'
using System; using System.Text; using System.Collections.Generic; using System.Runtime.InteropServices;
public static class WebOSRm {
  [StructLayout(LayoutKind.Sequential)] struct UP { public int pid; public System.Runtime.InteropServices.ComTypes.FILETIME t; }
  [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)] struct PI { public UP p; [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 256)] public string app; [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 64)] public string svc; public int type; public uint status; public uint ts; [MarshalAs(UnmanagedType.Bool)] public bool r; }
  [DllImport("rstrtmgr.dll", CharSet = CharSet.Unicode)] static extern int RmStartSession(out uint h, int f, StringBuilder k);
  [DllImport("rstrtmgr.dll")] static extern int RmEndSession(uint h);
  [DllImport("rstrtmgr.dll", CharSet = CharSet.Unicode)] static extern int RmRegisterResources(uint h, uint n, string[] f, uint a, IntPtr x, uint b, IntPtr y);
  [DllImport("rstrtmgr.dll")] static extern int RmGetList(uint h, out uint need, ref uint n, [In, Out] PI[] l, ref uint why);
  public static List<string> Who(string[] f) {
    var o = new List<string>(); uint h; if (RmStartSession(out h, 0, new StringBuilder(64)) != 0) return o;
    try { if (RmRegisterResources(h, (uint)f.Length, f, 0, IntPtr.Zero, 0, IntPtr.Zero) != 0) return o; uint need, n = 32, why = 0; var l = new PI[32];
      if (RmGetList(h, out need, ref n, l, ref why) == 0) for (int i = 0; i < n; i++) o.Add(l[i].app + "|" + l[i].p.pid); } finally { RmEndSession(h); } return o; } }
'@
    foreach ($w in [WebOSRm]::Who([string[]]$stuck)) {
      $a, $id = $w -split '\|'; $q = Get-Process -Id $id -ErrorAction SilentlyContinue
      $names += $(if ($q) { "$a ($($q.ProcessName).exe)" } else { $a })
    }
  } catch { }
  $t = (@($names | Select-Object -Unique) -join "`r`n")
  if ($t) { $t += "`r`n" }
  [IO.File]::WriteAllText($Out, $t + "`r`n" + $stuck[0], [Text.Encoding]::Unicode)
  exit 4
} catch { exit 1 }
