<#
    Arrête proprement les trois nœuds du jeu de réplicas.

    L'arrêt passe par la commande shutdown de MongoDB, qui vide les écritures en attente
    avant de rendre la main. Les données restent en place : « replicaset-demarrer.ps1 »
    remonte le jeu tel qu'il était.
#>
[CmdletBinding()]
param(
    [string] $Mongosh = "$env:LOCALAPPDATA\Programs\mongosh\mongosh.exe",
    [int[]]  $Ports = @(27019, 27020, 27018)   # les secondaires d'abord, le primaire en dernier
)

$ErrorActionPreference = 'Continue'

$script = 'try { db.getSiblingDB("admin").shutdownServer({ force: false }); } catch (e) { print("arrêt demandé"); }'
$fichier = Join-Path $env:TEMP 'oliveconnect-rs-arret.js'
Set-Content -Path $fichier -Value $script -Encoding utf8

foreach ($port in $Ports) {
    $ecoute = Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue
    if (-not $ecoute) {
        Write-Host "  port $port : déjà arrêté" -ForegroundColor DarkGray
        continue
    }
    & $Mongosh --quiet "mongodb://localhost:$port/?directConnection=true" --file $fichier 2>$null | Out-Null
    Start-Sleep -Milliseconds 800
    $reste = Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue
    if ($reste) { Write-Host "  port $port : n'a pas répondu à shutdown" -ForegroundColor Yellow }
    else { Write-Host "  port $port : arrêté" -ForegroundColor Green }
}
Remove-Item $fichier -Force
