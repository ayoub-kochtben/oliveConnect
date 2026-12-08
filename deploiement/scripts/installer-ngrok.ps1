<#
.SYNOPSIS
    Installe le tunnel ngrok d'OliveConnect en service Windows « ngrok » (étape 7 du plan de déploiement).

.DESCRIPTION
    À lancer dans PowerShell 7 ouvert « en tant qu'administrateur », APRÈS avoir, dans une fenêtre normale :
      1. créé le compte ngrok et réservé le domaine statique gratuit (tableau de bord ngrok, « Domains ») ;
      2. lancé  C:\oliveconnect\outils\ngrok\ngrok.exe config add-authtoken <jeton>
    Le jeton est relu dans la configuration personnelle de ngrok (%LOCALAPPDATA%\ngrok\ngrok.yml) sans être affiché.
    S'il n'y est pas, il est demandé en saisie masquée.

    1. Écrit C:\oliveconnect\secrets\ngrok.yml à partir de deploiement\ngrok\ngrok.exemple.yml (jeton + domaine),
       lisible seulement par SYSTEM et les administrateurs, puis le valide (ngrok config check).
    2. (Ré)installe le service « ngrok » (ngrok service install), qui lance « ngrok start --all » avec ce fichier.
    3. Démarre le service et contrôle depuis Internet : https://<domaine>/ → 200, /actuator/health → 403.

.PARAMETER Domaine
    Domaine statique réservé, par exemple oliveconnect-demo.ngrok-free.app (sans https://).
#>
param(
    [Parameter(Mandatory)]
    [ValidatePattern('^[a-z0-9-]+(\.[a-z0-9-]+)*\.ngrok(-free)?\.(app|dev)$')]
    [string]$Domaine,
    [string]$Racine = 'C:\oliveconnect'
)
$ErrorActionPreference = 'Stop'
if ($PSVersionTable.PSVersion.Major -lt 7) { throw "Lancer ce script avec PowerShell 7 (pwsh)." }
$identite = [Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()
if (-not $identite.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    throw "Lancer ce script dans un PowerShell ouvert en tant qu'administrateur."
}

$depot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$ngrok = Join-Path $Racine 'outils\ngrok\ngrok.exe'
$secrets = Join-Path $Racine 'secrets'
$configuration = Join-Path $secrets 'ngrok.yml'
if (-not (Test-Path $ngrok)) { throw "ngrok.exe absent de $ngrok." }
New-Item -ItemType Directory -Force $secrets, (Join-Path $Racine 'logs\ngrok') | Out-Null

# 1. Jeton : configuration personnelle de ngrok, sinon saisie masquée
$jeton = $null
$personnelle = Join-Path $env:LOCALAPPDATA 'ngrok\ngrok.yml'
if (Test-Path $personnelle) {
    $ligne = Get-Content $personnelle | Where-Object { $_ -match '^\s*authtoken:\s*\S+' } | Select-Object -First 1
    if ($ligne) { $jeton = ($ligne -replace '^\s*authtoken:\s*', '').Trim().Trim('"', "'") }
}
if (-not $jeton) {
    $saisie = Read-Host 'Jeton ngrok (saisie masquée)' -AsSecureString
    $jeton = [Net.NetworkCredential]::new('', $saisie).Password
}
if ($jeton -notmatch '^[A-Za-z0-9_-]{20,}$') { throw 'Le jeton ngrok lu n''a pas la forme attendue.' }

$modele = Get-Content (Join-Path $depot 'deploiement\ngrok\ngrok.exemple.yml') -Raw
$contenu = $modele.Replace('<JETON_NGROK>', $jeton).Replace('<DOMAINE_NGROK>', $Domaine)
if ($contenu -match '<[A-Z_]+>') { throw 'Une valeur du modèle ngrok n''a pas été remplacée.' }
Set-Content -Path $configuration -Value $contenu -Encoding utf8NoBOM -NoNewline
icacls $configuration /inheritance:r /grant:r "*S-1-5-32-544:F" "*S-1-5-18:F" | Out-Null
$jeton = $null
$verification = & $ngrok config check --config $configuration 2>&1
if ($LASTEXITCODE -ne 0) { throw "Configuration ngrok refusée :`n$($verification -join "`n")" }
Write-Host "Configuration ngrok valide : $configuration (accès : SYSTEM et administrateurs)."

# 2. Service Windows
if (Get-Service ngrok -ErrorAction SilentlyContinue) {
    & $ngrok service stop 2>$null | Out-Null
    & $ngrok service uninstall 2>&1 | Out-Null
    Start-Sleep -Seconds 2
}
& $ngrok service install --config=$configuration
if ($LASTEXITCODE -ne 0) { throw 'ngrok service install a échoué.' }
& $ngrok service start
if ($LASTEXITCODE -ne 0) { throw 'ngrok service start a échoué (voir C:\oliveconnect\logs\ngrok\ngrok.log).' }

# 3. Contrôle par Internet (l'en-tête évite la page d'avertissement de l'offre gratuite)
$site = "https://$Domaine"
$accueil = '000'
foreach ($essai in 1..10) {
    Start-Sleep -Seconds 2
    $accueil = curl.exe -s -o NUL -w '%{http_code}' --ssl-no-revoke --max-time 10 -H 'ngrok-skip-browser-warning: 1' "$site/"
    if ($accueil -eq '200') { break }
}
$actuator = curl.exe -s -o NUL -w '%{http_code}' --ssl-no-revoke --max-time 10 -H 'ngrok-skip-browser-warning: 1' "$site/actuator/health"
$api = curl.exe -s -o NUL -w '%{http_code}' --ssl-no-revoke --max-time 10 -H 'ngrok-skip-browser-warning: 1' "$site/api/public/vergers"
Write-Host "$site/ → $accueil ; /api/public/vergers → $api ; /actuator/health → $actuator (attendu 200, 200, 403)" `
    -ForegroundColor $(if ($accueil -eq '200' -and $api -eq '200' -and $actuator -eq '403') { 'Green' } else { 'Red' })
Get-Service ngrok | Format-Table Name, Status, StartType -AutoSize
Write-Host "Penser à : pwsh -NoProfile -File `"$PSScriptRoot\installer-api.ps1`" -Reinstaller -DomaineNgrok $Domaine"
Write-Host '(pour que l''API accepte les WebSocket venant de ce domaine).'
