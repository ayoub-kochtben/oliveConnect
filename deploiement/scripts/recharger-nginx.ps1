<#
.SYNOPSIS
    Recharge Nginx à chaud après une modification de configuration, seulement si elle est valide.

.DESCRIPTION
    1. Copie deploiement\nginx\*.conf dans la configuration de Nginx (sauf -SansCopie, pour une modification faite
       directement dans C:\oliveconnect\outils\nginx\conf).
    2. nginx -t : en cas d'erreur, l'ancienne configuration est remise et Nginx n'est pas touché.
    3. nginx -s reload : le processus maître relit la configuration et remplace ses workers ; les sockets d'écoute
       restent ouverts et les requêtes en cours se terminent (TP 5, partie 1.4).
    PowerShell en administrateur quand Nginx tourne en service (le signal vise un processus de SYSTEM).
#>
param(
    [string]$Racine = 'C:\oliveconnect',
    [switch]$SansCopie
)
$ErrorActionPreference = 'Stop'
$depot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$nginx = Join-Path $Racine 'outils\nginx'
$conf = Join-Path $nginx 'conf'
$executable = Join-Path $nginx 'nginx.exe'

$sauvegarde = Join-Path $env:TEMP ("nginx-conf-" + (Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Force $sauvegarde | Out-Null
Copy-Item (Join-Path $conf '*.conf') $sauvegarde
if (-not $SansCopie) {
    Copy-Item (Join-Path $depot 'deploiement\nginx\*.conf') $conf -Force
    Copy-Item (Join-Path $depot 'deploiement\nginx\erreurs\*.html') (Join-Path $Racine 'erreurs') -Force
}

$test = & $executable -p "$nginx/" -t 2>&1
if ($LASTEXITCODE -ne 0) {
    if (-not $SansCopie) { Copy-Item (Join-Path $sauvegarde '*.conf') $conf -Force }
    Write-Host ($test -join "`n") -ForegroundColor Red
    throw 'Configuration invalide : Nginx continue avec l''ancienne configuration.'
}
& $executable -p "$nginx/" -s reload
if ($LASTEXITCODE -ne 0) { throw 'nginx -s reload a échoué (PowerShell administrateur ?).' }
Write-Host 'Configuration valide, Nginx rechargé à chaud.' -ForegroundColor Green
