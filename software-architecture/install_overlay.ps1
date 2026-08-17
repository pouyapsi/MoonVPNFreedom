$ErrorActionPreference = "Stop"
$script = Join-Path $PSScriptRoot "install_overlay.py"

if (Get-Command py -ErrorAction SilentlyContinue) {
    & py -3 $script
} elseif (Get-Command python -ErrorAction SilentlyContinue) {
    & python $script
} else {
    throw "Python 3 was not found. Install Python 3 or run install_overlay.py with an available interpreter."
}

if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}

Write-Host "Now run: .\gradlew.bat assembleDebug"
