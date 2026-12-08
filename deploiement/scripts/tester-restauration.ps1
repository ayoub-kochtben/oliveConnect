<#
.SYNOPSIS
    Prouve qu'une sauvegarde de la base est restaurable (étape 9 du plan de déploiement).

.DESCRIPTION
    À lancer sur le serveur, sans droits administrateur (le compte Windows doit pouvoir lire
    C:\oliveconnect\secrets\mongodb.env). Aucun mot de passe n'est affiché.

    1. Prend la sauvegarde la plus récente de C:\oliveconnect\sauvegardes (oliveconnect-*.archive.gz), ou en crée une
       avec -NouvelleSauvegarde : même outil, même format et même nom que la sauvegarde de la nuit faite par l'API,
       mais avec le compte « sauvegarde » (rôle backup).
    2. La restaure dans une base à part, oliveconnect_restauration, avec le compte « sauvegarde » (rôle restore) :
       la base de production n'est jamais touchée.
    3. Compare, collection par collection, le nombre de documents de la production et de la base restaurée.
    4. Supprime la base de restauration (compte administrateur) et écrit le compte rendu dans docs\preuves\sauvegarde.txt.
    Si des documents ont été ajoutés en production entre la sauvegarde et la comparaison, l'écart est signalé (normal
    pour une vieille sauvegarde) : prendre -NouvelleSauvegarde pour une comparaison exacte.
#>
param(
    [string]$Racine = 'C:\oliveconnect',
    [switch]$NouvelleSauvegarde,
    [string]$Sortie
)
$ErrorActionPreference = 'Stop'
$depot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
if (-not $Sortie) { $Sortie = Join-Path $depot 'docs\preuves\sauvegarde.txt' }
$outils = Join-Path $Racine 'outils\mongodb-database-tools\bin'
$dossier = Join-Path $Racine 'sauvegardes'
$mongosh = (Get-Command mongosh -ErrorAction SilentlyContinue).Source
if (-not $mongosh) { throw 'mongosh introuvable (installé avec MongoDB Shell).' }

# Secrets : lus dans le fichier protégé, jamais affichés
$secrets = @{}
Get-Content (Join-Path $Racine 'secrets\mongodb.env') | Where-Object { $_ -match '^[A-Z_]+=' } |
    ForEach-Object { $cle, $valeur = $_ -split '=', 2; $secrets[$cle] = $valeur }
$uriSauvegarde = $secrets['MONGO_URI_SAUVEGARDE']
$uriAdministrateur = $secrets['MONGO_URI_ADMINISTRATEUR']
$baseProduction = ([uri]$secrets['MONGO_URI_PRODUCTION']).AbsolutePath.Trim('/')
$baseRestauration = 'oliveconnect_restauration'
function Masquer([string]$texte) { $texte -replace '://[^@/]+@', '://***@' }

$lignes = [System.Collections.Generic.List[string]]::new()
function Ecrire([string]$texte) { $lignes.Add($texte); Write-Host $texte }
Ecrire "# Test de sauvegarde et de restauration de la base OliveConnect — $(Get-Date -Format 'yyyy-MM-dd HH:mm')"
Ecrire ''

# 1. Sauvegarde
New-Item -ItemType Directory -Force $dossier | Out-Null
if ($NouvelleSauvegarde) {
    $nom = 'oliveconnect-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '.archive.gz'
    $debut = Get-Date
    $sortieDump = & (Join-Path $outils 'mongodump.exe') "--uri=$uriSauvegarde" "--db=$baseProduction" "--archive=$(Join-Path $dossier $nom)" --gzip --quiet 2>&1
    if ($LASTEXITCODE -ne 0) { throw "mongodump a échoué : $(Masquer ($sortieDump -join ' '))" }
    Ecrire ("1. Sauvegarde créée par mongodump (compte « sauvegarde », rôle backup) en {0:N1} s" -f ((Get-Date) - $debut).TotalSeconds)
}
$archive = Get-ChildItem $dossier -Filter 'oliveconnect-*.archive.gz' | Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $archive) { throw "Aucune sauvegarde dans $dossier : relancer avec -NouvelleSauvegarde." }
Ecrire ("   fichier : {0} — {1:N0} octets — {2:yyyy-MM-dd HH:mm}" -f $archive.FullName, $archive.Length, $archive.LastWriteTime)
$photos = Join-Path $dossier ($archive.Name -replace '\.archive\.gz$', '.photos.zip')
Ecrire "   photos des signalements : $(if (Test-Path $photos) { '{0:N0} octets' -f (Get-Item $photos).Length } else { 'pas d''archive à côté (sauvegarde faite hors de l''API, ou aucune photo)' })"
Ecrire ''

# 2. Restauration dans une base à part
& $mongosh $uriAdministrateur --quiet --eval "db.getSiblingDB('$baseRestauration').dropDatabase()" | Out-Null
$debut = Get-Date
$sortieRestauration = & (Join-Path $outils 'mongorestore.exe') "--uri=$uriSauvegarde" --gzip "--archive=$($archive.FullName)" `
    "--nsFrom=$baseProduction.*" "--nsTo=$baseRestauration.*" 2>&1
if ($LASTEXITCODE -ne 0) { throw "mongorestore a échoué : $(Masquer ($sortieRestauration -join ' '))" }
$bilan = ($sortieRestauration | Where-Object { "$_" -match 'document\(s\) restored' }) -join ''
Ecrire ("2. Restauration dans la base « {0} » (compte « sauvegarde », rôle restore) en {1:N1} s : {2}" -f $baseRestauration, ((Get-Date) - $debut).TotalSeconds, ($bilan -replace '^\S+\s+', ''))
Ecrire ''

# 3. Comparaison des nombres de documents
$script = @"
const p = db.getSiblingDB('$baseProduction'), r = db.getSiblingDB('$baseRestauration');
const noms = p.getCollectionInfos({ name: { `$not: /^system\./ } }).map(c => c.name + (c.type === 'timeseries' ? ' (série temporelle)' : ''));
print(JSON.stringify(noms.map(n => { const c = n.split(' ')[0]; return [n, p.getCollection(c).countDocuments({}), r.getCollection(c).countDocuments({}), r.getCollection(c).getIndexes().length, p.getCollection(c).getIndexes().length]; })));
"@
$resultats = (& $mongosh $uriAdministrateur --quiet --eval $script) -join '' | ConvertFrom-Json
Ecrire '3. Nombre de documents, production → base restaurée (index production → restaurés)'
$ecarts = 0
foreach ($ligne in $resultats | Sort-Object { $_[0] }) {
    $egal = $ligne[1] -eq $ligne[2] -and $ligne[3] -eq $ligne[4]
    if (-not $egal) { $ecarts++ }
    Ecrire ("   {0,-40} {1,8} → {2,-8} index {3,2} → {4,-2} [{5}]" -f $ligne[0], $ligne[1], $ligne[2], $ligne[4], $ligne[3], $(if ($egal) { 'identique' } else { 'ÉCART' }))
}
Ecrire ''

# 4. Nettoyage
& $mongosh $uriAdministrateur --quiet --eval "db.getSiblingDB('$baseRestauration').dropDatabase()" | Out-Null
Ecrire "4. Base « $baseRestauration » supprimée ; la production n'a pas été modifiée."
Ecrire ''
Ecrire $(if ($ecarts -eq 0) { "Résultat : restauration complète, $(@($resultats).Count) collections identiques." }
         else { "Résultat : $ecarts collection(s) différente(s) — données ajoutées depuis la sauvegarde ? Relancer avec -NouvelleSauvegarde." })

New-Item -ItemType Directory -Force (Split-Path $Sortie) | Out-Null
$lignes | Set-Content $Sortie -Encoding utf8NoBOM
Write-Host "Compte rendu enregistré dans $Sortie"
if ($ecarts -gt 0) { exit 1 }
