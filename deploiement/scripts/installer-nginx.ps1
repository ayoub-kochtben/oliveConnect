<#
.SYNOPSIS
    Installe la configuration de Nginx et le service Windows « nginx » (étape 3 du plan de déploiement).

.DESCRIPTION
    À lancer dans PowerShell 7 ouvert « en tant qu'administrateur » (fichier hosts et installation du service).
    Peut être relancé : il remplace la configuration et réinstalle le service.

    1. Copie deploiement\nginx\*.conf dans C:\oliveconnect\outils\nginx\conf\ (l'ancienne configuration est gardée
       dans conf\sauvegarde-AAAAMMJJ-HHMMSS\) et les pages d'erreur dans C:\oliveconnect\erreurs\.
    2. Remplace l'adresse IP du réseau local dans nginx.conf si -AdresseIp est donnée.
    3. Valide la configuration (nginx -t) : en cas d'erreur, rien d'autre n'est changé.
    4. Ajoute « 127.0.0.1 oliveconnect.local » au fichier hosts de Windows s'il n'y est pas.
    5. Arrête un Nginx lancé à la main, installe le service WinSW (démarrage automatique, arrêt gracieux) et le démarre.
    6. Contrôle : http://localhost redirige vers https, https://localhost répond.
#>
param(
    [string]$Racine = 'C:\oliveconnect',
    [string]$AdresseIp
)
$ErrorActionPreference = 'Stop'
if ($PSVersionTable.PSVersion.Major -lt 7) { throw "Lancer ce script avec PowerShell 7 (pwsh)." }
$identite = [Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()
if (-not $identite.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    throw "Lancer ce script dans un PowerShell ouvert en tant qu'administrateur."
}

$depot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$nginx = Join-Path $Racine 'outils\nginx'
$conf = Join-Path $nginx 'conf'
if (-not (Test-Path (Join-Path $Racine 'certificats\oliveconnect.pem'))) { throw "Certificat absent : voir l'étape 4 (mkcert)." }

# 1. Configuration et pages d'erreur
$sauvegarde = Join-Path $conf ("sauvegarde-" + (Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Force $sauvegarde | Out-Null
Copy-Item (Join-Path $conf '*.conf') $sauvegarde
Copy-Item (Join-Path $depot 'deploiement\nginx\*.conf') $conf -Force
New-Item -ItemType Directory -Force (Join-Path $Racine 'erreurs'), (Join-Path $Racine 'logs\nginx\service'), (Join-Path $Racine 'cache\nginx') | Out-Null
Copy-Item (Join-Path $depot 'deploiement\nginx\erreurs\*.html') (Join-Path $Racine 'erreurs') -Force

# 2. Adresse IP du réseau local
if ($AdresseIp) {
    $fichier = Join-Path $conf 'nginx.conf'
    (Get-Content $fichier -Raw).Replace('192.168.1.52', $AdresseIp) | Set-Content $fichier -NoNewline -Encoding utf8NoBOM
    Write-Host "Adresse du réseau local dans nginx.conf : $AdresseIp (vérifier qu'elle figure dans le certificat)."
}

# 3. Validation
$test = & (Join-Path $nginx 'nginx.exe') -p "$nginx/" -t 2>&1
if ($LASTEXITCODE -ne 0) {
    Copy-Item (Join-Path $sauvegarde '*.conf') $conf -Force
    throw "Configuration refusée par nginx -t, ancienne configuration remise :`n$($test -join "`n")"
}
Write-Host 'nginx -t : configuration valide.'

# 4. Nom local dans le fichier hosts
$hosts = Join-Path $env:SystemRoot 'System32\drivers\etc\hosts'
if (-not (Select-String -Path $hosts -Pattern '^\s*127\.0\.0\.1\s+oliveconnect\.local\b' -Quiet)) {
    Add-Content -Path $hosts -Value "`r`n127.0.0.1 oliveconnect.local   # OliveConnect (deploiement/scripts/installer-nginx.ps1)" -Encoding ascii
    Write-Host 'hosts : 127.0.0.1 oliveconnect.local ajouté.'
}

# 5. Service WinSW
$executable = Join-Path $nginx 'nginx-service.exe'
$service = Get-Service nginx -ErrorAction SilentlyContinue
if ($service) {
    if ($service.Status -ne 'Stopped') { & $executable stop | Out-Null }
    & $executable uninstall | Out-Null
    Start-Sleep -Seconds 2
}
if (Get-Process nginx -ErrorAction SilentlyContinue) {            # Nginx lancé à la main
    & (Join-Path $nginx 'nginx.exe') -p "$nginx/" -s quit 2>$null
    Start-Sleep -Seconds 3
    Get-Process nginx -ErrorAction SilentlyContinue | Stop-Process -Force
}
Copy-Item (Join-Path $Racine 'outils\winsw\WinSW-x64.exe') $executable -Force
Copy-Item (Join-Path $depot 'deploiement\services\nginx.xml') (Join-Path $nginx 'nginx-service.xml') -Force
& $executable install
& $executable start
Start-Sleep -Seconds 3

# 6. Contrôle
$redirection = curl.exe -s -o NUL -w '%{http_code} %{redirect_url}' http://localhost/
$https = curl.exe -sk -o NUL -w '%{http_code}' https://localhost/
Write-Host "http://localhost → $redirection ; https://localhost → $https" -ForegroundColor $(if ($https -eq '200') { 'Green' } else { 'Red' })
Get-Service nginx | Format-Table Name, Status, StartType -AutoSize
