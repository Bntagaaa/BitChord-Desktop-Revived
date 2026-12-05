param(
    [Parameter(Mandatory=$true)][string]$PreviousExe,
    [Parameter(Mandatory=$true)][string]$PreviousVersion,
    [Parameter(Mandatory=$true)][string]$CurrentExe,
    [Parameter(Mandatory=$true)][string]$CurrentMsi,
    [Parameter(Mandatory=$true)][string]$ExpectedAppVersion,
    [Parameter(Mandatory=$true)][string]$ExpectedNativeVersion
)
$ErrorActionPreference = 'Stop'

function Get-MsiProperty([string]$file, [string]$name) {
    $installer = New-Object -ComObject WindowsInstaller.Installer
    $database = $null
    $view = $null
    $record = $null
    try {
        $database = $installer.OpenDatabase([IO.Path]::GetFullPath($file), 0)
        $view = $database.OpenView("SELECT Value FROM Property WHERE Property='$name'")
        $null = $view.Execute()
        $record = $view.Fetch()
        if (-not $record) { throw "MSI property $name is missing" }
        return ([string]$record.StringData(1)).Trim()
    } finally {
        if ($record) { [void][Runtime.InteropServices.Marshal]::FinalReleaseComObject($record) }
        if ($view) {
            [void]$view.Close()
            [void][Runtime.InteropServices.Marshal]::FinalReleaseComObject($view)
        }
        if ($database) { [void][Runtime.InteropServices.Marshal]::FinalReleaseComObject($database) }
        if ($installer) { [void][Runtime.InteropServices.Marshal]::FinalReleaseComObject($installer) }
        [GC]::Collect()
        [GC]::WaitForPendingFinalizers()
    }
}

Add-Type -TypeDefinition @'
using System;
using System.Runtime.InteropServices;
public static class BitChordInstallStateTest {
    [DllImport("msi.dll", CharSet=CharSet.Unicode, EntryPoint="MsiQueryProductStateW")]
    public static extern int Get(string product);
}
'@

$native = Get-MsiProperty $CurrentMsi 'ProductVersion'
$newCode = Get-MsiProperty $CurrentMsi 'ProductCode'
if ($native -ne $ExpectedNativeVersion) { throw "Expected native version $ExpectedNativeVersion; found $native" }

$operation = Join-Path $env:LOCALAPPDATA 'BitChordUpdater\operations\operation-ci-exe-upgrade'
New-Item -ItemType Directory -Force -Path $operation | Out-Null
$cfgPath = Join-Path $env:LOCALAPPDATA 'BitChord\app\BitChord.cfg'
$held = $null
$oldCode = $null
try {
    # Install the actual previous published BitChord setup EXE (1.10.1).
    Write-Output "Installing previous BitChord $PreviousVersion from $PreviousExe ..."
    $old = Start-Process -FilePath $PreviousExe -ArgumentList '--quiet' -PassThru
    if (-not $old.WaitForExit(300000)) {
        try { $old.Kill() } catch {}
        throw "Previous setup EXE ($PreviousVersion) timed out after 5 minutes"
    }
    if ($old.ExitCode -notin @(0, 3010)) { throw "Previous setup EXE failed with $($old.ExitCode)" }

    if (-not (Test-Path -LiteralPath $cfgPath -PathType Leaf)) {
        throw "Previous setup EXE did not create $cfgPath"
    }
    $oldCfg = Get-Content -LiteralPath $cfgPath -Raw
    if (-not $oldCfg.Contains("-Dbitchord.version=$PreviousVersion")) {
        throw "Previous install config did not contain -Dbitchord.version=$PreviousVersion"
    }

    # Locate the installed 1.10.1 ProductCode from its cached MSI.
    $legacyCache = Join-Path $env:LOCALAPPDATA 'BitChordUpdater\PackageCache'
    $oldCachedMsi = Get-ChildItem -LiteralPath $legacyCache -Filter 'main.msi' -Recurse -File -ErrorAction SilentlyContinue |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if (-not $oldCachedMsi) { throw "Previous setup did not populate $legacyCache" }
    $oldCode = Get-MsiProperty $oldCachedMsi.FullName 'ProductCode'
    if ([BitChordInstallStateTest]::Get($oldCode) -ne 5) {
        throw "Previous MSI ProductCode $oldCode is not installed."
    }
    Write-Output "Verified previous installation: version=$PreviousVersion product=$oldCode"

    # Keep the updater log open exactly as the external BitChord updater does.
    $held = [IO.File]::Open((Join-Path $operation 'install.log'),
        [IO.FileMode]::OpenOrCreate, [IO.FileAccess]::Write, [IO.FileShare]::Read)
    $held.WriteByte(65)
    $held.Flush()

    # Run the bundled updater msi-source preflight (as 1.10.1 windows-update.ps1 does).
    $repairScript = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../../src/main/resources/updater/windows-msi-source.ps1'))
    & $repairScript | ForEach-Object { Write-Output "preflight: $_" }

    # Upgrade directly to the new WiX Burn setup EXE.
    $burnLog = Join-Path $env:RUNNER_TEMP 'bitChord-burn-upgrade-msi.log'
    Write-Output "Upgrading to $ExpectedAppVersion ($ExpectedNativeVersion) via WiX Burn setup $CurrentExe ..."
    $next = Start-Process -FilePath $CurrentExe -ArgumentList "/quiet /norestart /log `"$burnLog`"" -PassThru
    if (-not $next.WaitForExit(300000)) {
        try { $next.Kill() } catch {}
        throw "New WiX Burn setup.exe timed out after 5 minutes"
    }
    if ($next.ExitCode -notin @(0, 3010)) { throw "New WiX Burn setup.exe failed with $($next.ExitCode)" }

    if ([BitChordInstallStateTest]::Get($newCode) -ne 5) { throw "New MSI ProductCode $newCode is not installed." }
    if ([BitChordInstallStateTest]::Get($oldCode) -eq 5) { throw "Old MSI ProductCode $oldCode remains installed after upgrade." }

    # Verify the exact version marker checked by 1.10.1 windows-updater-host.ps1 before relaunch.
    if (-not (Test-Path -LiteralPath $cfgPath -PathType Leaf)) { throw "Missing $cfgPath after upgrade" }
    $newCfg = Get-Content -LiteralPath $cfgPath -Raw
    if (-not $newCfg.Contains("-Dbitchord.version=$ExpectedAppVersion")) {
        throw "Upgraded install config did not contain -Dbitchord.version=$ExpectedAppVersion"
    }

    # Verify WiX Burn cached the byte-identical release MSI under per-user Package Cache
    # (outside %LOCALAPPDATA%\BitChord) so future upgrades never lose source.
    $hash = (Get-FileHash -LiteralPath $CurrentMsi -Algorithm SHA256).Hash.ToLowerInvariant()
    $burnCacheRoot = Join-Path $env:LOCALAPPDATA 'Package Cache'
    $cached = $null
    if (Test-Path -LiteralPath $burnCacheRoot -PathType Container) {
        $cached = Get-ChildItem -LiteralPath $burnCacheRoot -Filter 'BitChord.msi' -Recurse -File -ErrorAction SilentlyContinue |
            Where-Object { (Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash -ieq $hash } |
            Select-Object -First 1
    }
    if (-not $cached) {
        throw "New WiX Burn setup.exe did not cache the byte-identical release MSI under $burnCacheRoot."
    }
    Write-Output "Real upgrade $PreviousVersion -> $ExpectedAppVersion (WiX Burn) passed; native=$native cached=$($cached.FullName)"
} finally {
    if ($held) { $held.Dispose() }
    if ([BitChordInstallStateTest]::Get($newCode) -eq 5) {
        $removed = Start-Process -FilePath $CurrentExe -ArgumentList '/uninstall /quiet /norestart' -Wait -PassThru
        Write-Output "New BitChord Burn cleanup exit code: $($removed.ExitCode)"
    }
    if ([BitChordInstallStateTest]::Get($newCode) -eq 5) {
        $removed = Start-Process msiexec.exe -ArgumentList "/x $newCode /qn /norestart" -Wait -PassThru
        Write-Output "New BitChord MSI fallback cleanup exit code: $($removed.ExitCode)"
    }
    if ($oldCode -and [BitChordInstallStateTest]::Get($oldCode) -eq 5) {
        $removed = Start-Process msiexec.exe -ArgumentList "/x $oldCode /qn /norestart" -Wait -PassThru
        Write-Output "Old BitChord cleanup exit code: $($removed.ExitCode)"
    }
}
