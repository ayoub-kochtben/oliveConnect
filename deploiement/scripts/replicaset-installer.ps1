<#
    Installe le jeu de réplicas « rs0 » à trois nœuds sur ce poste.

    Trois instances mongod indépendantes, sur les ports 27018, 27019 et 27020, chacune avec son
    propre dossier de données. Le jeu de réplicas débloque les transactions multi-documents et
    permet de perdre un nœud sans interrompre le service.

    Ne demande aucun droit administrateur : les instances tournent comme processus de l'utilisateur
    et leurs données vivent sous le dossier personnel. Le service MongoDB installé (port 27017)
    n'est pas touché.

    Script idempotent : relancé, il redémarre les nœuds manquants sans réinitialiser le jeu.
#>
[CmdletBinding()]
param(
    [string] $Mongod = 'C:\Program Files\MongoDB\Server\9.0\bin\mongod.exe',
    [string] $Mongosh = "$env:LOCALAPPDATA\Programs\mongosh\mongosh.exe",
    [string] $Base = "$env:USERPROFILE\oliveconnect-replicaset",
    [int]    $PremierPort = 27018,
    [int]    $TailleOplogMo = 128
)

$ErrorActionPreference = 'Stop'

foreach ($outil in @($Mongod, $Mongosh)) {
    if (-not (Test-Path $outil)) { throw "Introuvable : $outil" }
}

Write-Host "Jeu de réplicas rs0 — trois nœuds sous $Base" -ForegroundColor Cyan

# --- 1. dossiers et démarrage des trois nœuds ---------------------------------------------------
$ports = @()
for ($n = 1; $n -le 3; $n++) {
    $port = $PremierPort + $n - 1
    $ports += $port
    $donnees = Join-Path $Base "noeud$n\donnees"
    $journaux = Join-Path $Base "noeud$n\journaux"
    New-Item -ItemType Directory -Force -Path $donnees, $journaux | Out-Null

    $dejaLa = Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue
    if ($dejaLa) {
        Write-Host "  nœud $n : déjà à l'écoute sur $port" -ForegroundColor DarkGray
        continue
    }
    Start-Process -FilePath $Mongod -WindowStyle Hidden -ArgumentList @(
        '--replSet', 'rs0',
        '--port', $port,
        '--bind_ip', '127.0.0.1',
        '--dbpath', $donnees,
        '--logpath', (Join-Path $journaux 'mongod.log'), '--logappend',
        '--oplogSize', $TailleOplogMo,
        '--wiredTigerCacheSizeGB', '0.25'
    )
    Write-Host "  nœud $n : démarré sur le port $port"
}

# --- 2. attente de l'écoute des trois ports ------------------------------------------------------
foreach ($port in $ports) {
    $pret = $false
    for ($i = 0; $i -lt 30 -and -not $pret; $i++) {
        Start-Sleep -Milliseconds 500
        $pret = [bool](Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue)
    }
    if (-not $pret) { throw "Le port $port n'écoute pas : voir $Base\noeud*\journaux\mongod.log" }
}

# --- 3. initialisation du jeu, une seule fois ----------------------------------------------------
# priority 2 sur le premier nœud : après une panne et un retour, il reprend la place de primaire.
$membres = ($ports | ForEach-Object -Begin { $i = 0 } -Process {
    $p = if ($i -eq 0) { 2 } else { 1 }
    "{ _id: $i, host: 'localhost:$_', priority: $p }"
    $i++
}) -join ', '

$script = @"
try {
  rs.status();
  print('jeu déjà initialisé');
} catch (e) {
  rs.initiate({ _id: 'rs0', members: [ $membres ] });
  print('rs.initiate exécuté');
}
"@
$fichier = Join-Path $env:TEMP 'oliveconnect-rs-initier.js'
Set-Content -Path $fichier -Value $script -Encoding utf8
& $Mongosh --quiet "mongodb://localhost:$($ports[0])" --file $fichier
Remove-Item $fichier -Force

Write-Host ''
Write-Host "Terminé. État du jeu :" -ForegroundColor Green
& (Join-Path $PSScriptRoot 'replicaset-etat.ps1')
