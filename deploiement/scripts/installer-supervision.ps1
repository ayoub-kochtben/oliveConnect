<#
.SYNOPSIS
    Installe la supervision d'OliveConnect en services Windows (étapes 11 et 12 du plan de déploiement).

.DESCRIPTION
    À lancer dans PowerShell 7 ouvert « en tant qu'administrateur ». Peut être relancé (mise à jour de la configuration).
    Les programmes doivent déjà être en place (zips officiels, sommes SHA-256 vérifiées) :
      C:\oliveconnect\outils\prometheus, \blackbox_exporter, \windows_exporter ; D:\oliveconnect\outils\grafana.

    1. Copie la configuration du dépôt (deploiement\supervision) dans C:\oliveconnect\supervision, et custom.ini dans
       le dossier conf de Grafana ; valide prometheus.yml et les règles (promtool) et blackbox.yml.
    2. Tire au hasard le mot de passe de l'administrateur de Grafana s'il n'existe pas encore :
       C:\oliveconnect\secrets\grafana-admin.txt (SYSTEM, administrateurs et le compte qui installe). Il n'est pas affiché.
    3. Arrête les copies lancées à la main (essais) et (ré)installe quatre services WinSW, démarrage automatique
       différé : windows_exporter (9182), blackbox_exporter (9115), prometheus (9090), grafana (3000), tous sur 127.0.0.1.
    4. Contrôle : cibles de Prometheus et santé de Grafana.
#>
param(
    [string]$Racine = 'C:\oliveconnect',
    [string]$Grafana = 'D:\oliveconnect\outils\grafana'
)
$ErrorActionPreference = 'Stop'
if ($PSVersionTable.PSVersion.Major -lt 7) { throw "Lancer ce script avec PowerShell 7 (pwsh)." }
$identite = [Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()
if (-not $identite.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    throw "Lancer ce script dans un PowerShell ouvert en tant qu'administrateur."
}
$depot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$outils = Join-Path $Racine 'outils'
$configuration = Join-Path $Racine 'supervision'
$programmes = [ordered]@{
    windows_exporter  = Join-Path $outils 'windows_exporter\windows_exporter.exe'
    blackbox_exporter = Join-Path $outils 'blackbox_exporter\blackbox_exporter.exe'
    prometheus        = Join-Path $outils 'prometheus\prometheus.exe'
    grafana           = Join-Path $Grafana 'bin\grafana.exe'
}
foreach ($p in $programmes.Values) { if (-not (Test-Path $p)) { throw "Programme absent : $p" } }

# 1. Configuration
New-Item -ItemType Directory -Force $configuration, (Join-Path $Racine 'logs\supervision\service'), (Join-Path $Racine 'logs\supervision\grafana'),
    'D:\oliveconnect\data\prometheus', 'D:\oliveconnect\data\grafana' | Out-Null
Copy-Item (Join-Path $depot 'deploiement\supervision\*.yml') $configuration -Force
robocopy (Join-Path $depot 'deploiement\supervision\grafana') (Join-Path $configuration 'grafana') /MIR /XF custom.ini /NJH /NJS /NFL /NDL | Out-Null
Copy-Item (Join-Path $depot 'deploiement\supervision\grafana\custom.ini') (Join-Path $Grafana 'conf\custom.ini') -Force
$verification = & (Join-Path $outils 'prometheus\promtool.exe') check config (Join-Path $configuration 'prometheus.yml') 2>&1
if ($LASTEXITCODE -ne 0) { throw "prometheus.yml refusé :`n$($verification -join "`n")" }
$verification = & $programmes.blackbox_exporter --config.file (Join-Path $configuration 'blackbox.yml') --config.check 2>&1
if ($LASTEXITCODE -ne 0) { throw "blackbox.yml refusé :`n$($verification -join "`n")" }
Write-Host 'Configuration copiée et validée (promtool, blackbox --config.check).'

# 2. Mot de passe de l'administrateur de Grafana
$motDePasse = Join-Path $Racine 'secrets\grafana-admin.txt'
if (-not (Test-Path $motDePasse)) {
    $octets = [byte[]]::new(24); [Security.Cryptography.RandomNumberGenerator]::Fill($octets)
    $valeur = [Convert]::ToBase64String($octets).Replace('+', 'A').Replace('/', 'b').TrimEnd('=')
    Set-Content -Path $motDePasse -Value $valeur -NoNewline -Encoding ascii
    $valeur = $null
    Write-Host "Mot de passe de l'administrateur de Grafana tiré au hasard : $motDePasse"
}
icacls $motDePasse /inheritance:r /grant:r "*S-1-5-32-544:R" "*S-1-5-18:R" "${env:USERNAME}:R" | Out-Null

# 3. Services
$winsw = Join-Path $outils 'winsw\WinSW-x64.exe'
foreach ($id in $programmes.Keys) {
    $dossier = Split-Path $programmes[$id]
    if ($id -eq 'grafana') { $dossier = $Grafana }
    $executable = Join-Path $dossier "$id-service.exe"
    if (Get-Service $id -ErrorAction SilentlyContinue) {
        & $executable stop 2>$null | Out-Null
        & $executable uninstall | Out-Null
        Start-Sleep -Seconds 2
    }
    Get-Process ($id -replace '^grafana$', 'grafana*') -ErrorAction SilentlyContinue | Stop-Process -Force   # essais lancés à la main
    Copy-Item $winsw $executable -Force
    Copy-Item (Join-Path $depot "deploiement\services\$id.xml") (Join-Path $dossier "$id-service.xml") -Force
    & $executable install | Out-Null
    & $executable start | Out-Null
    Write-Host "Service $id installé et démarré."
}

# 4. Contrôle
Start-Sleep -Seconds 45
(Invoke-RestMethod http://127.0.0.1:9090/api/v1/targets).data.activeTargets |
    ForEach-Object { [pscustomobject]@{ Tâche = $_.labels.job; Cible = $_.labels.instance; État = $_.health } } | Format-Table -AutoSize
$sante = Invoke-RestMethod http://127.0.0.1:3000/api/health -ErrorAction SilentlyContinue
Write-Host "Grafana : base de données $($sante.database), version $($sante.version) — http://127.0.0.1:3000 (utilisateur admin, mot de passe dans $motDePasse)"
Get-Service windows_exporter, blackbox_exporter, prometheus, grafana | Format-Table Name, Status, StartType -AutoSize
