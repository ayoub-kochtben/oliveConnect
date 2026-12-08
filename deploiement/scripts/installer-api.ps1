<#
.SYNOPSIS
    Installe l'API OliveConnect comme service Windows avec WinSW (étape 2.3 et 2.4 du plan de déploiement).

.DESCRIPTION
    À lancer dans PowerShell 7 ouvert « en tant qu'administrateur », APRÈS proteger-mongodb.ps1 et construire.ps1.

    - Lit l'adresse MongoDB du compte oliveconnect dans C:\oliveconnect\secrets\mongodb.env.
    - Crée une fois pour toutes le secret des jetons (48 caractères) dans C:\oliveconnect\secrets\api.env, et le
      réutilise ensuite (une réinstallation ne déconnecte personne).
    - Demande l'adresse électronique, le téléphone et le mot de passe du premier administrateur de l'application
      (saisis par vous, jamais affichés ; enregistrés dans api.env pour les réinstallations).
    - Remplit le modèle deploiement\services\oliveconnect-api.xml → C:\oliveconnect\api\oliveconnect-api.xml,
      lisible seulement par les administrateurs et SYSTEM.
    - Installe et démarre le service « oliveconnect-api », puis attend que /actuator/health réponde UP.

.PARAMETER AdresseIp
    Adresse fixe du serveur sur le réseau local (par défaut : l'adresse IPv4 actuelle de la carte qui a une passerelle).

.PARAMETER DomaineNgrok
    Domaine statique ngrok (étape 7), par exemple exemple.ngrok-free.app. Facultatif : relancer avec -Reinstaller
    quand il est connu.
#>
param(
    [string]$Racine = 'C:\oliveconnect',
    [string]$AdresseIp,
    [string]$DomaineNgrok,
    [switch]$Reinstaller
)
$ErrorActionPreference = 'Stop'
if ($PSVersionTable.PSVersion.Major -lt 7) { throw "Lancer ce script avec PowerShell 7 (pwsh)." }
$identite = [Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()
if (-not $identite.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    throw "Lancer ce script dans un PowerShell ouvert en tant qu'administrateur."
}

$depot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$dossierApi = Join-Path $Racine 'api'
$dossierSecrets = Join-Path $Racine 'secrets'
$secretsMongo = Join-Path $dossierSecrets 'mongodb.env'
$secretsApi = Join-Path $dossierSecrets 'api.env'

function Lire-Fichier-Env([string]$chemin) {
    $valeurs = @{}
    if (Test-Path $chemin) {
        foreach ($ligne in Get-Content $chemin) {
            if ($ligne -match '^\s*([A-Z_]+)=(.*)$') { $valeurs[$Matches[1]] = $Matches[2] }
        }
    }
    $valeurs
}
function Nouveau-Secret([int]$longueur) {
    $alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789'
    $octets = [byte[]]::new($longueur)
    [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($octets)
    -join ($octets | ForEach-Object { $alphabet[$_ % $alphabet.Length] })
}
function En-Clair([Security.SecureString]$valeur) { [Net.NetworkCredential]::new('', $valeur).Password }

# 1. Prérequis
if (-not (Test-Path $secretsMongo)) { throw "$secretsMongo absent : lancer d'abord proteger-mongodb.ps1." }
if (-not (Test-Path (Join-Path $dossierApi 'oliveconnect.jar'))) { throw "oliveconnect.jar absent : lancer d'abord construire.ps1." }
$mongo = Lire-Fichier-Env $secretsMongo
if (-not $mongo['MONGO_URI_PRODUCTION']) { throw "MONGO_URI_PRODUCTION manque dans $secretsMongo." }

$service = Get-Service oliveconnect-api -ErrorAction SilentlyContinue
$executable = Join-Path $dossierApi 'oliveconnect-api.exe'
if ($service -and -not $Reinstaller) { throw "Le service oliveconnect-api existe déjà : relancer avec -Reinstaller." }
if ($service) {
    if ($service.Status -ne 'Stopped') { & $executable stop | Out-Null }
    & $executable uninstall | Out-Null
    Start-Sleep -Seconds 2
}

# 2. Java réellement installé (le service ne passe pas par le raccourci javapath d'Oracle)
$javaHome = (& java -XshowSettings:properties -version 2>&1 | Select-String '^\s*java\.home\s*=\s*(.+)$').Matches[0].Groups[1].Value.Trim()
$java = Join-Path $javaHome 'bin\java.exe'
if (-not (Test-Path $java)) { throw "java.exe introuvable ($java)." }

# 3. Secrets de l'application, créés une seule fois
$api = Lire-Fichier-Env $secretsApi
if (-not $api['SECRET_JETON']) { $api['SECRET_JETON'] = Nouveau-Secret 48 }
if (-not $api['ADMINISTRATEUR_EMAIL']) {
    Write-Host "Premier administrateur de l'application (créé au premier démarrage s'il n'existe pas) :" -ForegroundColor Cyan
    $api['ADMINISTRATEUR_EMAIL'] = Read-Host '  Adresse électronique'
    $api['ADMINISTRATEUR_TELEPHONE'] = Read-Host '  Téléphone (format +216XXXXXXXX)'
    do {
        $premier = En-Clair (Read-Host '  Mot de passe (12 caractères au moins)' -AsSecureString)
        $second = En-Clair (Read-Host '  Mot de passe, à nouveau' -AsSecureString)
        $valide = $premier -eq $second -and $premier.Length -ge 12
        if (-not $valide) { Write-Host '  Mots de passe différents ou trop courts, recommencer.' -ForegroundColor Yellow }
    } until ($valide)
    $api['ADMINISTRATEUR_MOT_DE_PASSE'] = $premier
}
@(
    "# Secrets de l'API OliveConnect — NE JAMAIS COPIER DANS GIT NI DANS UNE DISCUSSION"
    foreach ($cle in 'SECRET_JETON', 'ADMINISTRATEUR_EMAIL', 'ADMINISTRATEUR_TELEPHONE', 'ADMINISTRATEUR_MOT_DE_PASSE') { "$cle=$($api[$cle])" }
) | Set-Content -Path $secretsApi -Encoding utf8
icacls $secretsApi /inheritance:r /grant:r "*S-1-5-32-544:F" "*S-1-5-18:F" "${env:USERNAME}:F" | Out-Null

# 4. Adresses autorisées pour le temps réel (WebSocket)
if (-not $AdresseIp) {
    $AdresseIp = (Get-NetIPConfiguration | Where-Object IPv4DefaultGateway | Select-Object -First 1).IPv4Address.IPAddress
}
$origines = @("https://$AdresseIp", 'https://oliveconnect.local', 'https://localhost')
if ($DomaineNgrok) { $origines += "https://$DomaineNgrok" }

# 5. Fichier du service, rempli à partir du modèle
$echapper = { param($v) [Security.SecurityElement]::Escape([string]$v) }
$xml = Get-Content (Join-Path $depot 'deploiement\services\oliveconnect-api.xml') -Raw
$remplacements = @{
    '{{JAVA}}' = $java; '{{RACINE}}' = $Racine; '{{MONGO_URI}}' = $mongo['MONGO_URI_PRODUCTION']
    '{{SECRET_JETON}}' = $api['SECRET_JETON']; '{{ADMINISTRATEUR_EMAIL}}' = $api['ADMINISTRATEUR_EMAIL']
    '{{ADMINISTRATEUR_TELEPHONE}}' = $api['ADMINISTRATEUR_TELEPHONE']
    '{{ADMINISTRATEUR_MOT_DE_PASSE}}' = $api['ADMINISTRATEUR_MOT_DE_PASSE']
    '{{ORIGINES_AUTORISEES}}' = ($origines -join ',')
}
foreach ($cle in $remplacements.Keys) { $xml = $xml.Replace($cle, (& $echapper $remplacements[$cle])) }
if ($xml -match '\{\{[A-Z_]+\}\}') { throw 'Une valeur du modèle n''a pas été remplacée.' }

New-Item -ItemType Directory -Force (Join-Path $Racine 'logs\api\service'), (Join-Path $Racine 'uploads\signalements') | Out-Null
Copy-Item (Join-Path $Racine 'outils\winsw\WinSW-x64.exe') $executable -Force
$fichierService = Join-Path $dossierApi 'oliveconnect-api.xml'
Set-Content -Path $fichierService -Value $xml -Encoding utf8
icacls $fichierService /inheritance:r /grant:r "*S-1-5-32-544:F" "*S-1-5-18:F" | Out-Null

# 6. Installation, démarrage, contrôle
& $executable install
& $executable start
Write-Host 'Attente du démarrage de l''API…'
$etat = $null
for ($i = 0; $i -lt 45 -and $etat -ne 'UP'; $i++) {
    Start-Sleep -Seconds 2
    try { $etat = (Invoke-RestMethod http://127.0.0.1:8081/actuator/health -TimeoutSec 2).status } catch { }
}
if ($etat -eq 'UP') {
    Write-Host "API démarrée : santé UP. Origines autorisées : $($origines -join ', ')" -ForegroundColor Green
} else {
    Write-Host "L'API ne répond pas. Voir $Racine\logs\api\oliveconnect.log et $Racine\logs\api\service\." -ForegroundColor Red
}
Get-Service oliveconnect-api | Format-Table Name, Status, StartType -AutoSize
