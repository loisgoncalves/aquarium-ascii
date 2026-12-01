# Construit dist\Aquarium.exe (un seul fichier, sans console)
# et dist\Aquarium.scr (le même programme, utilisable comme écran de veille Windows)
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

if (-not (Test-Path .venv)) { python -m venv .venv }
.\.venv\Scripts\python -m pip install -q -r requirements.txt
.\.venv\Scripts\pyinstaller --noconfirm --onefile --windowed --name Aquarium run_aquarium.py
Copy-Item dist\Aquarium.exe dist\Aquarium.scr -Force

Write-Host "OK : $PSScriptRoot\dist\Aquarium.exe et Aquarium.scr"
