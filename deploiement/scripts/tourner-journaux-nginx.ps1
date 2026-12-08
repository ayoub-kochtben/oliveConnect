<#
.SYNOPSIS
    Rotation quotidienne des journaux de Nginx (étape 10 du plan de déploiement).

.DESCRIPTION
    Nginx pour Windows n'a pas de logrotate : ce script, lancé chaque nuit à 0 h 05 par une tâche planifiée (compte
    SYSTEM, comme le service nginx) :
      1. renomme chaque *.log de -Dossier en <nom>-AAAAMMJJ.log (date de la veille) ; Nginx garde le fichier ouvert et
         continue d'écrire dans le fichier renommé jusqu'à l'étape 2, sans perte de ligne ;
      2. nginx -s reopen : le processus maître rouvre ses journaux, de nouveaux fichiers vides sont créés ;
      3. compresse en .zip les journaux datés de plus de -JoursAvantCompression jours (gain ~ 90 % sur du texte) ;
      4. supprime les archives de plus de -Jours jours.
    Le journal de la rotation est ajouté à C:\oliveconnect\logs\nginx\rotation.txt.

    -InstallerTache (PowerShell administrateur) : crée la tâche « OliveConnect - rotation des journaux Nginx ».
#>
param(
    [string]$Racine = 'C:\oliveconnect',
    [string]$Dossier,
    [string]$Prefixe,
    [int]$Jours = 30,
    [int]$JoursAvantCompression = 2,
    [switch]$InstallerTache
)
$ErrorActionPreference = 'Stop'
if (-not $Prefixe) { $Prefixe = Join-Path $Racine 'outils\nginx' }
if (-not $Dossier) { $Dossier = Join-Path $Racine 'logs\nginx' }

if ($InstallerTache) {
    $identite = [Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()
    if (-not $identite.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
        throw "-InstallerTache : lancer ce script dans un PowerShell ouvert en tant qu'administrateur."
    }
    $action = New-ScheduledTaskAction -Execute (Get-Command pwsh).Source `
        -Argument "-NoProfile -NonInteractive -File `"$PSCommandPath`" -Racine `"$Racine`" -Jours $Jours"
    Register-ScheduledTask -TaskName 'OliveConnect - rotation des journaux Nginx' -Action $action `
        -Trigger (New-ScheduledTaskTrigger -Daily -At '00:05') `
        -Settings (New-ScheduledTaskSettingsSet -StartWhenAvailable -ExecutionTimeLimit (New-TimeSpan -Minutes 30)) `
        -Principal (New-ScheduledTaskPrincipal -UserId 'SYSTEM' -LogonType ServiceAccount -RunLevel Highest) -Force | Out-Null
    Write-Host 'Tâche planifiée créée : tous les jours à 0 h 05.' -ForegroundColor Green
    return
}

$trace = Join-Path $Dossier 'rotation.txt'
function Noter([string]$texte) { Add-Content $trace "$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss') $texte"; Write-Host $texte }
$date = (Get-Date).AddDays(-1).ToString('yyyyMMdd')

# 1. Renommage des journaux en cours (seulement les noms sans date)
$renommes = 0
foreach ($fichier in Get-ChildItem $Dossier -Filter '*.log' -File | Where-Object { $_.BaseName -notmatch '-\d{8}$' }) {
    $cible = Join-Path $Dossier "$($fichier.BaseName)-$date.log"
    if (Test-Path $cible) { $cible = Join-Path $Dossier "$($fichier.BaseName)-$date-$(Get-Date -Format 'HHmmss').log" }
    # Pas de tri sur la taille : Windows ne met pas à jour la taille d'un fichier tant que Nginx le garde ouvert
    Rename-Item $fichier.FullName $cible
    $renommes++
}

# 2. Réouverture des journaux par Nginx
& (Join-Path $Prefixe 'nginx.exe') -p "$Prefixe/" -s reopen 2>&1 | Out-Null
if ($LASTEXITCODE -ne 0) { Noter "ÉCHEC de nginx -s reopen (code $LASTEXITCODE) : $renommes fichier(s) renommé(s), Nginx écrit encore dedans"; exit 1 }

# 3. Compression des journaux datés anciens
$aCompresser = Get-ChildItem $Dossier -Filter '*-????????*.log' -File | Where-Object LastWriteTime -lt (Get-Date).AddDays(-$JoursAvantCompression)
foreach ($fichier in $aCompresser) {
    Compress-Archive -Path $fichier.FullName -DestinationPath "$($fichier.FullName).zip" -Force
    Remove-Item $fichier.FullName
}

# 4. Suppression au-delà de la durée de conservation
$supprimes = Get-ChildItem $Dossier -File | Where-Object { $_.Name -match '-\d{8}' -and $_.LastWriteTime -lt (Get-Date).AddDays(-$Jours) }
$supprimes | Remove-Item -Force
Noter ("rotation : {0} journal(aux) renommé(s) en *-{1}.log, nginx -s reopen OK, {2} compressé(s), {3} supprimé(s) (> {4} jours)" -f `
    $renommes, $date, @($aCompresser).Count, @($supprimes).Count, $Jours)
