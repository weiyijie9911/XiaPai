[CmdletBinding()]
param([string]$Serial, [ValidateRange(1,65535)][int]$Port = 8000)
$ErrorActionPreference = 'Stop'
$adbFile = if ($env:ANDROID_HOME) { Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe' }
if (-not $adbFile -or -not (Test-Path -LiteralPath $adbFile)) {
    $adbFile = (Get-Command adb.exe -ErrorAction Stop).Source
}
if (-not $Serial) {
    $connected = @(& $adbFile devices | ForEach-Object {
        if ($_ -match '^(\S+)\s+device\s*$') { $Matches[1] }
    })
    if ($connected.Count -ne 1) { throw 'Connect one authorized Android device or specify -Serial.' }
    $Serial = $connected[0]
}
$python = Join-Path $PSScriptRoot '.venv\Scripts\python.exe'
if (-not (Test-Path -LiteralPath $python)) { $python = (Get-Command python.exe -ErrorAction Stop).Source }
Push-Location $PSScriptRoot
$previousMode = $env:XIAPAI_VISION_MODE
$previousToken = $env:XIAPAI_ACCESS_TOKEN
try {
    $env:XIAPAI_VISION_MODE = 'mock'
    $env:XIAPAI_ACCESS_TOKEN = ''
    & $python -c "import app, uvicorn"
    if ($LASTEXITCODE -ne 0) { throw 'Install backend/requirements.txt using the selected Python.' }
    $existing = Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue
    if ($existing) {
        $description = Invoke-RestMethod -Uri "http://127.0.0.1:$Port/openapi.json" -TimeoutSec 3
        if ($description.info.title -ne 'XiaPai scene guidance' -or -not $description.paths.'/v2/scene/analyze') {
            throw "A different service is using port $Port. Select a free -Port."
        }
    }
    & $adbFile -s $Serial reverse tcp:8000 "tcp:$Port"
    if ($LASTEXITCODE -ne 0) { throw 'ADB reverse failed.' }
    if ($existing) {
        Write-Output "Connected $Serial to the running XiaPai service."
        return
    }
    & $python -B -m uvicorn app:app --host 127.0.0.1 --port $Port --no-proxy-headers
} finally {
    $env:XIAPAI_VISION_MODE = $previousMode
    $env:XIAPAI_ACCESS_TOKEN = $previousToken
    Pop-Location
}
