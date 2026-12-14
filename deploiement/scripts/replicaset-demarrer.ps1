<#
    Redémarre les trois nœuds du jeu de réplicas, par exemple après un redémarrage du poste.

    Les instances mongod ne sont pas des services Windows : elles ne repartent pas seules.
    Ce script les relance sur leurs dossiers de données existants ; le jeu se reforme et
    élit son primaire en quelques secondes. Il n'y a rien à réinitialiser.
#>
[CmdletBinding()]
param(
    [string] $Mongod = 'C:\Program Files\MongoDB\Server\9.0\bin\mongod.exe',
    [string] $Base = "$env:USERPROFILE\oliveconnect-replicaset",
    [int]    $PremierPort = 27018,
    [int]    $TailleOplogMo = 128
)

$ErrorActionPreference = 'Stop'
if (-not (Test-Path $Mongod)) { throw "Introuvable : $Mongod" }

for ($n = 1; $n -le 3; $n++) {
    $port = $PremierPort + $n - 1
    if (Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue) {
        Write-Host "  nœud $n : déjà en marche sur $port" -ForegroundColor DarkGray
        continue
    }
    $donnees = Join-Path $Base "noeud$n\donnees"
    if (-not (Test-Path $donnees)) { throw "Données absentes : $donnees — lancez replicaset-installer.ps1" }
    Start-Process -FilePath $Mongod -WindowStyle Hidden -ArgumentList @(
        '--replSet', 'rs0', '--port', $port, '--bind_ip', '127.0.0.1',
        '--dbpath', $donnees,
        '--logpath', (Join-Path $Base "noeud$n\journaux\mongod.log"), '--logappend',
        '--oplogSize', $TailleOplogMo, '--wiredTigerCacheSizeGB', '0.25'
    )
    Write-Host "  nœud $n : démarré sur le port $port"
}

Write-Host ''
Write-Host "Attente de l'élection du primaire..." -ForegroundColor Cyan
Start-Sleep -Seconds 12
& (Join-Path $PSScriptRoot 'replicaset-etat.ps1')
