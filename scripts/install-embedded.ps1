param(
    [string]$BundleDir = "",
    [string]$Sdk = "$env:LOCALAPPDATA\Android\Sdk"
)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
if ([string]::IsNullOrWhiteSpace($BundleDir)) {
    $BundleDir = Join-Path $root 'build/embedded-connected-debug'
}
$adb = Join-Path $Sdk 'platform-tools/adb.exe'
if (-not (Test-Path $adb)) { throw "adb.exe not found at $adb" }

$apks = @(
    (Join-Path $BundleDir 'base.apk'),
    (Join-Path $BundleDir 'medgemma_00.apk'),
    (Join-Path $BundleDir 'medgemma_01.apk'),
    (Join-Path $BundleDir 'medgemma_02.apk'),
    (Join-Path $BundleDir 'medgemma_03.apk'),
    (Join-Path $BundleDir 'medgemma_04.apk')
)
foreach ($apk in $apks) {
    if (-not (Test-Path $apk)) { throw "Missing split APK: $apk" }
}

& $adb devices
& $adb install-multiple -r @apks
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
Write-Output "Installed OpenSanum with embedded MedGemma 2 E4B weights."
