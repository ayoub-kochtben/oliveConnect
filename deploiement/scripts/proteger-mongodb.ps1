<#
.SYNOPSIS
    Étape 2.1 du plan de déploiement : protège MongoDB par des comptes et l'authentification obligatoire.

.DESCRIPTION
    À lancer UNE fois, dans un PowerShell ouvert « en tant qu'administrateur » (mongod.cfg est dans Program Files
    et le service MongoDB doit redémarrer).

    1. Crée quatre comptes, avec des mots de passe aléatoires de 32 caractères :
         administrateur  root (base admin)                         administration de MongoDB
         oliveconnect    readWrite sur oliveconnect_production      l'API en production (et ses sauvegardes)
         sauvegarde      backup + restore                           restaurations, copies manuelles
         developpement   readWrite + dbAdmin sur oliveconnect et     le développement et les tests sur ce PC
                         oliveconnect_test
    2. Écrit les mots de passe dans C:\oliveconnect\secrets\mongodb.env, lisible seulement par les administrateurs,
       SYSTEM et l'utilisateur courant. Ils ne sont jamais affichés.
    3. Enregistre MONGO_URI et MONGO_URI_TESTS (compte developpement) dans les variables de l'utilisateur, pour que
       « mvnw spring-boot:run » et « mvnw test » continuent de fonctionner (rouvrir les terminaux et l'éditeur).
    4. Garde une copie de mongod.cfg, active « security.authorization: enabled », vérifie « bindIp: 127.0.0.1 »,
       redémarre le service, puis contrôle : sans compte, lecture refusée ; avec le compte oliveconnect, acceptée.

    La production utilise une base à part, oliveconnect_production : aucune donnée ni aucun compte de démonstration
    à mot de passe connu (application-dev.yml) n'y arrive.
#>
param(
    [string]$Racine = 'C:\oliveconnect',
    [string]$ConfigurationMongo = 'C:\Program Files\MongoDB\Server\7.0\bin\mongod.cfg',
    [string]$BaseProduction = 'oliveconnect_production'
)
$ErrorActionPreference = 'Stop'
if ($PSVersionTable.PSVersion.Major -lt 7) { throw "Lancer ce script avec PowerShell 7 (pwsh), pas Windows PowerShell 5.1." }

$identite = [Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()
if (-not $identite.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    throw "Lancer ce script dans un PowerShell ouvert en tant qu'administrateur."
}
if (-not (Get-Command mongosh -ErrorAction SilentlyContinue)) { throw "mongosh est introuvable dans le PATH." }

$dossierSecrets = Join-Path $Racine 'secrets'
$fichierSecrets = Join-Path $dossierSecrets 'mongodb.env'
if (Test-Path $fichierSecrets) { throw "$fichierSecrets existe déjà : MongoDB semble déjà protégé. Rien n'est modifié." }

$comptesExistants = mongosh --quiet --eval "db.getSiblingDB('admin').getUsers().users.length"
if ($LASTEXITCODE -ne 0 -or $comptesExistants.Trim() -ne '0') {
    throw "Des comptes MongoDB existent déjà ou la lecture a échoué ($comptesExistants). Rien n'est modifié."
}

function Nouveau-MotDePasse {
    $alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789'
    $octets = [byte[]]::new(32)
    [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($octets)
    -join ($octets | ForEach-Object { $alphabet[$_ % $alphabet.Length] })
}

# Mots de passe transmis à mongosh par l'environnement du processus : jamais sur la ligne de commande
$env:MDP_ADMINISTRATEUR  = Nouveau-MotDePasse
$env:MDP_OLIVECONNECT    = Nouveau-MotDePasse
$env:MDP_SAUVEGARDE      = Nouveau-MotDePasse
$env:MDP_DEVELOPPEMENT   = Nouveau-MotDePasse
$env:BASE_PRODUCTION     = $BaseProduction

$creation = @'
const admin = db.getSiblingDB('admin');
admin.createUser({ user: 'administrateur', pwd: process.env.MDP_ADMINISTRATEUR, roles: [{ role: 'root', db: 'admin' }] });
admin.createUser({ user: 'oliveconnect', pwd: process.env.MDP_OLIVECONNECT,
                   roles: [{ role: 'readWrite', db: process.env.BASE_PRODUCTION }] });
admin.createUser({ user: 'sauvegarde', pwd: process.env.MDP_SAUVEGARDE,
                   roles: [{ role: 'backup', db: 'admin' }, { role: 'restore', db: 'admin' }] });
admin.createUser({ user: 'developpement', pwd: process.env.MDP_DEVELOPPEMENT,
                   roles: [{ role: 'readWrite', db: 'oliveconnect' }, { role: 'dbAdmin', db: 'oliveconnect' },
                           { role: 'readWrite', db: 'oliveconnect_test' }, { role: 'dbAdmin', db: 'oliveconnect_test' }] });
print('comptes=' + admin.getUsers().users.length);
'@
$scriptCreation = Join-Path $env:TEMP 'oliveconnect-comptes.js'
Set-Content -Path $scriptCreation -Value $creation -Encoding utf8
try { $resultat = mongosh --quiet --file $scriptCreation } finally { Remove-Item $scriptCreation -Force }
if ($LASTEXITCODE -ne 0 -or $resultat -notmatch 'comptes=4') { throw "Création des comptes en échec : $resultat" }
Write-Host "4 comptes MongoDB créés."

# Fichier des secrets, lisible seulement par les administrateurs, SYSTEM et l'utilisateur courant
New-Item -ItemType Directory -Force $dossierSecrets | Out-Null
$adresse = { param($compte, $mdp, $base) "mongodb://${compte}:$mdp@127.0.0.1:27017/${base}?authSource=admin" }
@(
    "# Comptes MongoDB d'OliveConnect — NE JAMAIS COPIER DANS GIT NI DANS UNE DISCUSSION"
    "MDP_ADMINISTRATEUR=$env:MDP_ADMINISTRATEUR"
    "MDP_OLIVECONNECT=$env:MDP_OLIVECONNECT"
    "MDP_SAUVEGARDE=$env:MDP_SAUVEGARDE"
    "MDP_DEVELOPPEMENT=$env:MDP_DEVELOPPEMENT"
    "MONGO_URI_PRODUCTION=" + (& $adresse 'oliveconnect' $env:MDP_OLIVECONNECT $BaseProduction)
    "MONGO_URI_SAUVEGARDE=" + (& $adresse 'sauvegarde' $env:MDP_SAUVEGARDE '')
    "MONGO_URI_ADMINISTRATEUR=" + (& $adresse 'administrateur' $env:MDP_ADMINISTRATEUR '')
) | Set-Content -Path $fichierSecrets -Encoding utf8
icacls $dossierSecrets /inheritance:r /grant:r "*S-1-5-32-544:(OI)(CI)F" "*S-1-5-18:(OI)(CI)F" "${env:USERNAME}:(OI)(CI)F" | Out-Null
icacls $fichierSecrets /inheritance:r /grant:r "*S-1-5-32-544:F" "*S-1-5-18:F" "${env:USERNAME}:F" | Out-Null
Write-Host "Mots de passe enregistrés dans $fichierSecrets (accès restreint)."

# Développement et tests sur ce PC : compte developpement
[Environment]::SetEnvironmentVariable('MONGO_URI', (& $adresse 'developpement' $env:MDP_DEVELOPPEMENT 'oliveconnect'), 'User')
[Environment]::SetEnvironmentVariable('MONGO_URI_TESTS', (& $adresse 'developpement' $env:MDP_DEVELOPPEMENT 'oliveconnect_test'), 'User')
Write-Host "MONGO_URI et MONGO_URI_TESTS enregistrées pour l'utilisateur (rouvrir terminaux et éditeur)."

# mongod.cfg : copie, puis authentification obligatoire et écoute locale
Copy-Item $ConfigurationMongo "$ConfigurationMongo.avant-securite" -Force
$texte = Get-Content $ConfigurationMongo -Raw
if ($texte -notmatch '(?m)^\s*bindIp:\s*127\.0\.0\.1\s*$') { throw "bindIp n'est pas 127.0.0.1 dans $ConfigurationMongo : à corriger à la main." }
if ($texte -match '(?m)^security:') { throw "Une section security existe déjà dans $ConfigurationMongo : à vérifier à la main." }
$texte = $texte -replace '(?m)^#security:\s*$', "security:`r`n  authorization: enabled"
if ($texte -notmatch '(?m)^security:') { $texte += "`r`nsecurity:`r`n  authorization: enabled`r`n" }
Set-Content -Path $ConfigurationMongo -Value $texte -Encoding ascii -NoNewline
Restart-Service MongoDB
Start-Sleep -Seconds 3

# Contrôles
$sansCompte = mongosh --quiet --eval "db.getSiblingDB('oliveconnect').getCollectionNames().length" 2>&1
$avecCompte = mongosh (& $adresse 'oliveconnect' $env:MDP_OLIVECONNECT $BaseProduction) --quiet --eval "db.runCommand({ping:1}).ok" 2>&1
$refuse = ($sansCompte -join ' ') -match 'requires authentication|Unauthorized'
Write-Host ("Sans compte : " + $(if ($refuse) { 'refusé (attendu)' } else { "ACCEPTÉ — anormal : $sansCompte" }))
Write-Host ("Compte oliveconnect : " + $(if (($avecCompte -join '') -match '1') { 'accepté (attendu)' } else { "REFUSÉ — anormal : $avecCompte" }))

Remove-Item Env:MDP_ADMINISTRATEUR, Env:MDP_OLIVECONNECT, Env:MDP_SAUVEGARDE, Env:MDP_DEVELOPPEMENT

# Lecture des séries temporelles (system.buckets.*), sans laquelle mongodump échoue
& (Join-Path $PSScriptRoot 'ajuster-roles-mongodb.ps1') -Racine $Racine -BaseProduction $BaseProduction
