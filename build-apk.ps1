<#
.SYNOPSIS
  Builds the "YT Lite" APK, to install by hand on the glasses (no adb needed).

.DESCRIPTION
  The app does everything on its own on the glasses: it reads YouTube with NewPipeExtractor
  and starts a small server for the phone. The APK holds no keys and no personal data.

  When YouTube changes something and videos stop playing: put the new NewPipeExtractor
  version (https://github.com/TeamNewPipe/NewPipeExtractor/releases) in
  app\build.gradle.kts (the "val newpipe" line) and run this script again.

.EXAMPLE
  .\build-apk.bat
  Builds apk\YTLite.apk.

.EXAMPLE
  .\build-apk.bat -Emulator
  Debug version (bigger, with logs) for the PC emulator.
#>
[CmdletBinding()]
param(
    [switch]$Emulator
)

$ErrorActionPreference = 'Stop'
$Here = Split-Path -Parent $MyInvocation.MyCommand.Path

function Write-Step([string]$msg) { Write-Host "`n==> $msg" -ForegroundColor Green }
function Stop-WithError([string]$msg) { Write-Host "`nERROR: $msg" -ForegroundColor Red; exit 1 }

Write-Step "Building the APK"
if (-not $env:JAVA_HOME) {
    $jbr = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr'
    if (Test-Path $jbr) { $env:JAVA_HOME = $jbr } else { Stop-WithError "JDK not found: install Android Studio or set JAVA_HOME." }
}
$localProps = Join-Path $Here 'local.properties'
if (-not (Test-Path $localProps)) {
    $sdk = @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT, (Join-Path $env:LOCALAPPDATA 'Android\Sdk')) |
        Where-Object { $_ -and (Test-Path (Join-Path $_ 'platform-tools')) } | Select-Object -First 1
    if (-not $sdk) { Stop-WithError "Android SDK not found: install Android Studio or set ANDROID_HOME." }
    "sdk.dir=" + ($sdk -replace '\\', '/' -replace ':', '\:') | Set-Content -Encoding ASCII $localProps
}
$variant = if ($Emulator) { 'debug' } else { 'release' }
$task = if ($Emulator) { ':app:assembleDebug' } else { ':app:assembleRelease' }
Push-Location $Here
try {
    & (Join-Path $Here 'gradlew.bat') --console=plain $task
    if ($LASTEXITCODE -ne 0) { Stop-WithError "Build failed (see the messages above)." }
} finally { Pop-Location }

$built = Join-Path $Here "app\build\outputs\apk\$variant\app-$variant.apk"
if (-not (Test-Path $built)) { Stop-WithError "APK not found: $built" }
$outDir = Join-Path $Here 'apk'
New-Item -ItemType Directory -Force $outDir | Out-Null
$out = Join-Path $outDir $(if ($Emulator) { 'YTLite-emulator.apk' } else { 'YTLite.apk' })
Copy-Item $built $out -Force

Write-Step "Checking that the APK runs on Android 12 (the glasses)"
# local.properties: "sdk.dir=C\:/Users/..." (the colon is written as \:).
$sdkDir = ((Get-Content $localProps | Where-Object { $_ -match '^sdk.dir=' }) -replace '^sdk.dir=', '') -replace '\\:', ':'
$python = Get-Command python -ErrorAction SilentlyContinue
if ($python) {
    & $python.Source -I (Join-Path $Here 'tools\check_api.py') $out $sdkDir 31
    if ($LASTEXITCODE -ne 0) {
        Write-Host "  The APK was built, but some features would not work on the glasses (see above)." -ForegroundColor Yellow
    }
} else {
    Write-Host "  (Python not found: check skipped)"
}

Write-Step "Done"
Write-Host "  APK: $out ($('{0:N1}' -f ((Get-Item $out).Length / 1MB)) MB)"
Write-Host ""
Write-Host "  1. Copy the APK to the glasses and install it the way you usually do."
Write-Host "  2. Glasses and phone on the same Wi-Fi network (or the glasses on the phone's hotspot)."
Write-Host "  3. Open 'YT Lite': at the top is the address to open in the phone's browser, with the code."
Write-Host "  4. From the phone paste a YouTube link (or search) and control the video."
