# Fail Windows packaging when the Exclusive/ASIO JNI DLL would only load on a build runner
# with MinGW's runtime DLLs available on PATH.
[CmdletBinding()]
param(
    [string]$DllPath = "desktopApp/build/native-audio/windows/bitchord_audio.dll",
    [string]$AppRoot = "desktopApp/build/compose/binaries/main/app/BitChord",
    [switch]$NativeOnly
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

if (-not (Test-Path -LiteralPath $DllPath -PathType Leaf)) {
    throw "Exclusive/ASIO audio DLL was not built: $DllPath"
}
$dll = (Resolve-Path -LiteralPath $DllPath).Path

$objdump = Get-Command objdump.exe -ErrorAction SilentlyContinue | Select-Object -First 1
if ($null -eq $objdump) {
    throw "objdump.exe is required to audit bitchord_audio.dll dependencies (install MinGW binutils)"
}
$dump = @(& $objdump.Source -p $dll)
if ($LASTEXITCODE -ne 0) {
    throw "objdump failed to inspect $dll (exit code $LASTEXITCODE)"
}
$imports = @()
foreach ($line in $dump) {
    if ($line -match '^\s*DLL Name:\s*(\S+)') {
        $imports += $Matches[1]
    }
}
if ($imports.Count -eq 0) {
    throw "Could not read the DLL import table for $dll"
}
Write-Host "Exclusive/ASIO audio imports: $($imports -join ', ')"
$mingwImports = @($imports | Where-Object {
    $_ -match '(?i)^lib(?:stdc\+\+-6|gcc_s_[^.]+|winpthread-1|ssp-0|atomic-1|gomp-1)\.dll$'
})
if ($mingwImports.Count -gt 0) {
    throw "bitchord_audio.dll still requires unbundled MinGW runtime libraries: $($mingwImports -join ', ')"
}

Add-Type -TypeDefinition @"
using System;
using System.Runtime.InteropServices;
public static class BitChordNativeLoaderAudit {
    [DllImport("kernel32.dll", SetLastError = true, CharSet = CharSet.Unicode)]
    public static extern IntPtr LoadLibrary(string lpFileName);
    [DllImport("kernel32.dll", SetLastError = true)]
    public static extern bool FreeLibrary(IntPtr hModule);
}
"@

$handle = [BitChordNativeLoaderAudit]::LoadLibrary($dll)
if ($handle -eq [IntPtr]::Zero) {
    $err = [System.Runtime.InteropServices.Marshal]::GetLastWin32Error()
    throw "bitchord_audio.dll could not be loaded (Win32 error $err)"
}
Write-Host "bitchord_audio.dll loaded successfully on Windows"
[void][BitChordNativeLoaderAudit]::FreeLibrary($handle)

if ($NativeOnly) { return }

$jarDirectory = Join-Path $AppRoot "app"
if (-not (Test-Path -LiteralPath $jarDirectory -PathType Container)) {
    throw "Cannot inspect packaged application jars: $jarDirectory"
}
$jars = @(Get-ChildItem -LiteralPath $jarDirectory -Filter "desktopApp*.jar" -File)
if ($jars.Count -ne 1) {
    throw "Expected exactly one desktopApp jar in $jarDirectory, got $($jars.Count)"
}
$jarCmd = Get-Command jar -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty Source
if (-not $jarCmd -and $env:JAVA_HOME) {
    $candidate = Join-Path $env:JAVA_HOME "bin\jar.exe"
    if (Test-Path -LiteralPath $candidate -PathType Leaf) { $jarCmd = $candidate }
}
if (-not $jarCmd) {
    throw "JDK 'jar' tool is required to inspect packaged desktopApp jar"
}
$resources = @(& $jarCmd tf $jars[0].FullName)
if ($LASTEXITCODE -ne 0) {
    throw "Cannot inspect packaged desktopApp jar (exit code $LASTEXITCODE)"
}
if ($resources -notcontains "native/bitchord_audio.dll") {
    throw "Packaged desktopApp jar is missing native/bitchord_audio.dll"
}

$extracted = Join-Path ([System.IO.Path]::GetTempPath()) ("bitchord-audio-pkg-" + [Guid]::NewGuid())
New-Item -ItemType Directory -Path $extracted | Out-Null
try {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $archive = [System.IO.Compression.ZipFile]::OpenRead($jars[0].FullName)
    try {
        $entry = $archive.GetEntry("native/bitchord_audio.dll")
        $packagedDll = Join-Path $extracted "bitchord_audio.dll"
        [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $packagedDll)
    } finally { $archive.Dispose() }
    if ((Get-FileHash $packagedDll).Hash -ne (Get-FileHash $dll).Hash) {
        throw "Packaged bitchord_audio.dll differs from the dependency-audited build output"
    }
    Write-Host "Exclusive/ASIO Windows package verified: static runtime imports and bundled native/bitchord_audio.dll"
} finally {
    Remove-Item -LiteralPath $extracted -Recurse -Force
}
