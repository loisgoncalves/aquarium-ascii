# Compile l'aquarium Android TV et, avec -TvHost, l'installe sur la clé et le lance.
# Usage (PowerShell 7, depuis ce dossier) :
#   .\build.ps1                         compile seulement (app\build\outputs\apk\release\app-release.apk)
#   .\build.ps1 -TvHost 192.168.1.XX    compile, installe et lance sur la clé (son adresse IP)
# Outils : JDK 21 (C:\Program Files\Java\jdk-21) et SDK Android dans %LOCALAPPDATA%\Android\Sdk.
# Pour installer, la clé doit avoir le débogage USB (ADB) activé.
param([string]$TvHost = '', [switch]$Tests)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21'
$env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
# adb : dans le PATH, sinon dans le SDK, sinon dans le dossier Téléchargements
$adb = (Get-Command adb -ErrorAction SilentlyContinue).Source
if (-not $adb) {
    $adb = @((Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'),
             (Join-Path $env:USERPROFILE 'Downloads\platform-tools-latest-windows\platform-tools\adb.exe')) |
        Where-Object { Test-Path $_ } | Select-Object -First 1
}

$tasks = @('assembleRelease')
if ($Tests) { $tasks = @('testReleaseUnitTest') + $tasks }
& .\gradlew.bat --no-daemon -q @tasks
if ($LASTEXITCODE -ne 0) { throw 'La compilation a échoué.' }
$apk = 'app\build\outputs\apk\release\app-release.apk'
Write-Host ("OK : {0} ({1:N0} Ko)" -f $apk, ((Get-Item $apk).Length / 1KB))

if ($TvHost) {
    if (-not $adb) { throw 'adb introuvable : installez les platform-tools Android.' }
    # Toujours cette clé-ci et pas une autre TV du réseau : adb -s <ip>:5555.
    $s = "${TvHost}:5555"
    & $adb connect $s | Out-Null
    & $adb -s $s install -r $apk
    if ($LASTEXITCODE -ne 0) { throw "L'installation a échoué." }
    & $adb -s $s shell 'am start -n fr.aquarium.tv/.MainActivity'
}
