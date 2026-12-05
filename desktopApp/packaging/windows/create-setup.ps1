param(
    [Parameter(Mandatory=$true)][string]$Msi,
    [Parameter(Mandatory=$true)][string]$Output,
    [string]$Icon = "$PSScriptRoot/../icons/AppIcon.ico"
)
$ErrorActionPreference = 'Stop'

function Resolve-WixTool([string]$Name) {
    $cmd = Get-Command $Name -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    if ($env:WIX) {
        $candidate = Join-Path $env:WIX "bin\$Name"
        if (Test-Path -LiteralPath $candidate -PathType Leaf) { return $candidate }
    }
    throw "Required WiX Toolset binary not found on PATH or WIX: $Name"
}

function Get-MsiProperty([string]$Path, [string]$PropertyName) {
    $installer = New-Object -ComObject WindowsInstaller.Installer
    $database = $null
    $view = $null
    $record = $null
    try {
        $database = $installer.OpenDatabase($Path, 0)
        $view = $database.OpenView("SELECT Value FROM Property WHERE Property='$PropertyName'")
        $null = $view.Execute()
        $record = $view.Fetch()
        if ($null -eq $record) { throw "MSI is missing required property '$PropertyName'." }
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

$msiFile = (Resolve-Path -LiteralPath $Msi).Path
$msiSize = (Get-Item -LiteralPath $msiFile).Length
if ($msiSize -lt 100 -or $msiSize -gt 4GB) { throw 'Invalid MSI size.' }

$iconFile = (Resolve-Path -LiteralPath $Icon).Path
$bundleSource = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot 'BitChordBundle.wxs')).Path
$candle = Resolve-WixTool 'candle.exe'
$light = Resolve-WixTool 'light.exe'

$productVersion = Get-MsiProperty -Path $msiFile -PropertyName 'ProductVersion'
if ($productVersion -notmatch '^\d+\.\d+\.\d+(\.\d+)?$') {
    throw "Unsupported MSI ProductVersion for WiX Burn bundle: '$productVersion'"
}

$destination = [IO.Path]::GetFullPath($Output)
New-Item -ItemType Directory -Force ([IO.Path]::GetDirectoryName($destination)) | Out-Null

$tempRoot = if ($env:RUNNER_TEMP) { $env:RUNNER_TEMP } else { [IO.Path]::GetTempPath() }
$work = Join-Path $tempRoot "bitchord-burn-$([guid]::NewGuid().ToString('N'))"
New-Item -ItemType Directory -Force $work | Out-Null
try {
    $wixobj = Join-Path $work 'BitChordBundle.wixobj'
    & $candle -nologo -ext WixBalExtension `
        "-dMsiPath=$msiFile" `
        "-dIconPath=$iconFile" `
        "-dProductVersion=$productVersion" `
        -out $wixobj $bundleSource
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $wixobj)) {
        throw "WiX candle.exe failed to compile BitChordBundle.wxs (exit $LASTEXITCODE)."
    }

    & $light -nologo -spdb -ext WixBalExtension `
        -out $destination $wixobj
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $destination)) {
        throw "WiX light.exe failed to link BitChord Burn setup.exe (exit $LASTEXITCODE)."
    }

    $digest = (Get-FileHash -LiteralPath $msiFile -Algorithm SHA256).Hash.ToLowerInvariant()
    Write-Output "BitChord WiX Burn setup: wrapped exact MSI ($productVersion), $msiSize bytes, SHA256=$digest"
} finally {
    Remove-Item -LiteralPath $work -Recurse -Force -ErrorAction SilentlyContinue
}
