param(
    [Parameter(Mandatory)][string]$BaseApk,
    [Parameter(Mandatory)][string]$Sdk,
    [string]$DebugKeystore = "$env:USERPROFILE\.android\debug.keystore",
    [string]$OutputDir = ""
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem

$root = Split-Path $PSScriptRoot -Parent
$tools = Join-Path $Sdk 'build-tools/36.0.0'
$base = (Resolve-Path $BaseApk).Path
$weights = Join-Path $root 'medgemma-2-e4b-it.litertlm'
if ((Get-FileHash $weights).Hash -ne '559F7104CF562B26D201019879AB3F122B5566817915BDB3B86099C3E6F4D793') {
    throw 'Unexpected MedGemma checkpoint'
}
function Invoke-Checked($exe, $arguments) {
    $result = & $exe @arguments
    if ($LASTEXITCODE -ne 0) { throw "$exe failed ($LASTEXITCODE)" }
    $result
}
$aapt = Join-Path $tools 'aapt2.exe'
$signer = Join-Path $tools 'apksigner.bat'
$androidJar = Join-Path $Sdk 'platforms/android-36/android.jar'
$package = (Invoke-Checked $aapt @('dump', 'badging', $base) | Select-Object -First 1)
if ($package -notmatch "^package: name='(org\.opensanum\.app(?:\.connected)?)' versionCode='([0-9]+)'") {
    throw 'Expected an OpenSanum debug APK'
}
$appId = $Matches[1]
$versionCode = $Matches[2]

if ([string]::IsNullOrWhiteSpace($OutputDir)) {
    $folder = Join-Path $root 'build/embedded-connected-debug'
} else {
    $folder = $OutputDir
}
if (Test-Path $folder) {
    Remove-Item -LiteralPath $folder -Recurse -Force
}
New-Item -ItemType Directory -Force $folder | Out-Null

$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$input = [IO.File]::OpenRead($weights)
try {
    $buffer = [byte[]]::new(1MB)
    for ($index = 0; $index -lt 5; $index++) {
        $split = 'medgemma_{0:00}' -f $index
        $work = Join-Path $folder $split
        $asset = Join-Path $work 'assets'
        New-Item -ItemType Directory -Force $asset | Out-Null
        $output = [IO.File]::Create((Join-Path $asset "medgemma-part-$index.bin"))
        try {
            $remaining = [Math]::Min([long]1GB, $input.Length - $input.Position)
            while ($remaining -gt 0) {
                $read = $input.Read($buffer, 0, [int][Math]::Min($buffer.Length, $remaining))
                if ($read -eq 0) { throw 'Unexpected end of checkpoint' }
                $output.Write($buffer, 0, $read)
                $remaining -= $read
            }
        } finally { $output.Dispose() }
        $manifest = Join-Path $work 'AndroidManifest.xml'
        $manifestXml = @"
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="$appId" split="$split" android:versionCode="$versionCode">
    <application android:hasCode="false" />
</manifest>
"@
        [IO.File]::WriteAllText($manifest, $manifestXml, $utf8NoBom)
        $unsigned = Join-Path $work 'unsigned.apk'
        $aligned = Join-Path $work 'aligned.apk'
        $signed = Join-Path $folder "$split.apk"
        Invoke-Checked $aapt @('link','--manifest',$manifest,'-I',$androidJar,'-A',(Join-Path $work 'assets'),'-0','bin','-o',$unsigned)
        Invoke-Checked (Join-Path $tools 'zipalign.exe') @('-f','4',$unsigned,$aligned)
        Invoke-Checked $signer @('sign','--ks',$DebugKeystore,'--ks-key-alias','androiddebugkey','--ks-pass','pass:android','--key-pass','pass:android','--out',$signed,$aligned)
        $baseCertificate = Invoke-Checked $signer @('verify','--print-certs',$base) | Select-String 'certificate SHA-256 digest:'
        $splitCertificate = Invoke-Checked $signer @('verify','--print-certs',$signed) | Select-String 'certificate SHA-256 digest:'
        if ($baseCertificate.Line -cne $splitCertificate.Line) { throw 'Base and split signing certificates differ' }
        Remove-Item -LiteralPath $work -Recurse -Force
    }
    if ($input.Position -ne $input.Length) { throw 'Checkpoint was not fully packaged' }
    $digest = [Security.Cryptography.IncrementalHash]::CreateHash(
        [Security.Cryptography.HashAlgorithmName]::SHA256
    )
    try {
        for ($index = 0; $index -lt 5; $index++) {
            $apk = Join-Path $folder ('medgemma_{0:00}.apk' -f $index)
            $archive = [IO.Compression.ZipFile]::OpenRead($apk)
            try {
                $entry = $archive.GetEntry("assets/medgemma-part-$index.bin")
                if ($null -eq $entry) { throw "Missing model asset in $apk" }
                $part = $entry.Open()
                try {
                    while (($read = $part.Read($buffer, 0, $buffer.Length)) -gt 0) {
                        $digest.AppendData($buffer, 0, $read)
                    }
                } finally { $part.Dispose() }
            } finally { $archive.Dispose() }
        }
        $actualHash = ([BitConverter]::ToString($digest.GetHashAndReset()) -replace '-', '')
        if ($actualHash -ne (Get-FileHash $weights).Hash) {
            throw 'Packaged model does not match the input checkpoint'
        }
    } finally { $digest.Dispose() }
    Copy-Item -LiteralPath $base -Destination (Join-Path $folder 'base.apk')
    $folder
} finally { $input.Dispose() }
