<#
.SYNOPSIS
    Copie les sauvegardes et la configuration d'OliveConnect hors du dossier du serveur (étape 9 du plan).

.DESCRIPTION
    L'API fait chaque nuit à 3 h une sauvegarde de la base (+ les photos) dans C:\oliveconnect\sauvegardes et n'en
    garde que 7. Ce script, lancé à 3 h 30 par une tâche planifiée :
      1. copie les nouvelles sauvegardes vers -Destination\base (robocopy, sans /MIR : la copie garde plus
         longtemps que le serveur), puis y supprime celles de plus de -Jours jours ;
      2. copie la configuration SANS SECRET dans -Destination\configuration\AAAAMMJJ : conf de Nginx, pages
         d'erreur, certificat public, modèles du dépôt. Les secrets (C:\oliveconnect\secrets, clé du certificat,
         fichiers des services remplis) ne sortent jamais du serveur : ils se recréent avec les scripts d'installation.
      3. écrit le résultat dans C:\oliveconnect\logs\sauvegardes\copie-AAAAMMJJ.log.

    -InstallerTache (PowerShell administrateur) : crée la tâche planifiée « OliveConnect - copie des sauvegardes »,
    tous les jours à 3 h 30, compte SYSTEM, même si personne n'est connecté.

.PARAMETER Destination
    Autre disque, disque externe ou dossier synchronisé (OneDrive…). Par défaut D:\oliveconnect-copies : un autre
    volume que C:, mais le même PC ; un disque externe ou un dossier synchronisé protège aussi d'une panne du PC.
#>
param(
    [string]$Destination = 'D:\oliveconnect-copies',
    [string]$Racine = 'C:\oliveconnect',
    [int]$Jours = 30,
    [switch]$InstallerTache
)
$ErrorActionPreference = 'Stop'

if ($InstallerTache) {
    $identite = [Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()
    if (-not $identite.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
        throw "-InstallerTache : lancer ce script dans un PowerShell ouvert en tant qu'administrateur."
    }
    $pwsh = (Get-Command pwsh).Source
    $action = New-ScheduledTaskAction -Execute $pwsh `
        -Argument "-NoProfile -NonInteractive -File `"$PSCommandPath`" -Destination `"$Destination`" -Racine `"$Racine`" -Jours $Jours"
    $declencheur = New-ScheduledTaskTrigger -Daily -At '03:30'
    $reglages = New-ScheduledTaskSettingsSet -StartWhenAvailable -ExecutionTimeLimit (New-TimeSpan -Hours 1)
    $compte = New-ScheduledTaskPrincipal -UserId 'SYSTEM' -LogonType ServiceAccount -RunLevel Highest
    Register-ScheduledTask -TaskName 'OliveConnect - copie des sauvegardes' -Action $action -Trigger $declencheur `
        -Settings $reglages -Principal $compte -Force | Out-Null
    Write-Host "Tâche planifiée créée : tous les jours à 3 h 30 (après la sauvegarde de 3 h de l'API) → $Destination" -ForegroundColor Green
    Write-Host "Essai immédiat : Start-ScheduledTask 'OliveConnect - copie des sauvegardes'"
    return
}

$journaux = Join-Path $Racine 'logs\sauvegardes'
New-Item -ItemType Directory -Force $journaux, (Join-Path $Destination 'base') | Out-Null
$journal = Join-Path $journaux ("copie-" + (Get-Date -Format 'yyyyMMdd') + '.log')
function Noter([string]$texte) { $ligne = "$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss') $texte"; Add-Content $journal $ligne; Write-Host $ligne }

# 1. Sauvegardes de la base et des photos
robocopy (Join-Path $Racine 'sauvegardes') (Join-Path $Destination 'base') 'oliveconnect-*' /XO /R:2 /W:5 /NP /NDL /NJH /NJS /LOG+:$journal | Out-Null
if ($LASTEXITCODE -ge 8) { Noter "ÉCHEC de la copie des sauvegardes (robocopy $LASTEXITCODE)"; exit 1 }
$anciennes = Get-ChildItem (Join-Path $Destination 'base') -Filter 'oliveconnect-*' | Where-Object LastWriteTime -lt (Get-Date).AddDays(-$Jours)
$anciennes | Remove-Item -Force
$presentes = Get-ChildItem (Join-Path $Destination 'base') -Filter 'oliveconnect-*.archive.gz'
Noter ("base : {0} sauvegarde(s) dans la copie, la plus récente {1} ; {2} fichier(s) de plus de {3} jours supprimé(s)" -f `
    $presentes.Count, ($presentes | Sort-Object LastWriteTime | Select-Object -Last 1).Name, @($anciennes).Count, $Jours)

# 2. Configuration sans secret
$configuration = Join-Path $Destination ('configuration\' + (Get-Date -Format 'yyyyMMdd'))
New-Item -ItemType Directory -Force $configuration | Out-Null
robocopy (Join-Path $Racine 'outils\nginx\conf') (Join-Path $configuration 'nginx-conf') '*.conf' 'mime.types' /R:1 /W:1 /NP /NJH /NJS /NFL /NDL | Out-Null
robocopy (Join-Path $Racine 'erreurs') (Join-Path $configuration 'erreurs') /R:1 /W:1 /NP /NJH /NJS /NFL /NDL | Out-Null
Copy-Item (Join-Path $Racine 'certificats\oliveconnect.pem') $configuration -ErrorAction SilentlyContinue   # partie publique seulement
Copy-Item (Join-Path $Racine 'certificat-racine-oliveconnect.crt') $configuration -ErrorAction SilentlyContinue
Get-ChildItem (Join-Path $Destination 'configuration') -Directory | Where-Object LastWriteTime -lt (Get-Date).AddDays(-$Jours) | Remove-Item -Recurse -Force
$secretCopie = Get-ChildItem $configuration -Recurse -File | Where-Object { $_.Name -match '-key\.pem$|\.env$|ngrok\.yml$|oliveconnect-api\.xml$' }
if ($secretCopie) { $secretCopie | Remove-Item -Force; Noter 'ATTENTION : fichier secret retiré de la copie' }
Noter "configuration : copiée dans $configuration (sans secret)"
