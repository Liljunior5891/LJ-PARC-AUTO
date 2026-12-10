# Relance locale de Nova sans fenetre : API 8085, simulateur PayGate 8099, front 4300.
# Journaux : %LOCALAPPDATA%\Nova\logs (api.log, paygate.log, front.log).
# API : le jar le plus recent de backend\target nomme parcauto-api-v*.jar.
#   powershell -ExecutionPolicy Bypass -File D:\NOVA\scripts\serveurs-local.ps1          (tout)
#   powershell -ExecutionPolicy Bypass -File D:\NOVA\scripts\serveurs-local.ps1 api      (un seul : api, paygate ou front)
param([string]$quoi = 'tout')

$racine = Split-Path $PSScriptRoot -Parent
$logs = Join-Path $env:LOCALAPPDATA 'Nova\logs'
New-Item -ItemType Directory -Force $logs | Out-Null

function Stop-Port([int]$port) {
    Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue |
        ForEach-Object { taskkill /PID $_.OwningProcess /T /F 2>$null | Out-Null }
}

function Start-Cache([string]$dossier, [string]$commande, [string]$journal) {
    Start-Process cmd.exe -ArgumentList '/c', "$commande > `"$logs\$journal`" 2>&1" `
        -WorkingDirectory $dossier -WindowStyle Hidden
}

if ($quoi -in 'tout', 'paygate') {
    Stop-Port 8099
    Start-Cache $racine 'python scripts\paygate-simulateur.py' 'paygate.log'
}

if ($quoi -in 'tout', 'api') {
    Stop-Port 8085
    $jar = Get-ChildItem "$racine\backend\target\parcauto-api-v*.jar" | Sort-Object LastWriteTime -Descending | Select-Object -First 1
    $env:PARCAUTO_DEV = 'true'; $env:SWAGGER_ACTIF = 'true'
    $env:DB_HOST = '127.0.0.1'; $env:DB_PORT = '5434'; $env:DB_NAME = 'parcauto_saas'
    $env:DB_USER = 'parcauto'; $env:DB_PASSWORD = 'parcauto'; $env:SERVER_PORT = '8085'
    $env:PAIEMENT_FOURNISSEUR = 'simulation'; $env:PAYGATE_URL = 'http://127.0.0.1:8099'
    $env:PAYGATE_AUTH_TOKEN = 'simulation-locale'
    $env:CORS_ORIGINS = 'http://localhost:4300,http://127.0.0.1:4300,http://192.168.1.76:4300'
    Start-Cache "$racine\backend" "java -jar `"$($jar.FullName)`"" 'api.log'
    "API : $($jar.Name)"
}

if ($quoi -in 'tout', 'front') {
    Stop-Port 4300
    Start-Cache "$racine\frontend" 'npx ng serve --port 4300 --host 0.0.0.0' 'front.log'
}

"Journaux : $logs"
