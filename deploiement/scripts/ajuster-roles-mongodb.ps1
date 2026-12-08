<#
.SYNOPSIS
    Donne aux comptes oliveconnect et developpement la lecture des séries temporelles, nécessaire à mongodump.

.DESCRIPTION
    Les collections de séries temporelles (releves_meteo, releves_maturite) sont stockées dans des collections
    cachées « system.buckets.* ». Le rôle readWrite ne permet pas de les lire : mongodump échoue alors avec
    « not authorized ... count system.buckets.releves_meteo », et la sauvegarde de la nuit n'est jamais faite.

    Ce script crée (ou met à jour) deux rôles limités à « find » et « listIndexes » sur ces collections cachées :
        lectureSeriesProduction    base oliveconnect_production          → compte oliveconnect
        lectureSeriesDeveloppement bases oliveconnect, oliveconnect_test → compte developpement
    Il se connecte avec le compte administrateur lu dans C:\oliveconnect\secrets\mongodb.env (jamais affiché).
    Sans droits administrateur Windows ; peut être relancé sans risque. Appelé à la fin de proteger-mongodb.ps1.
#>
param(
    [string]$Racine = 'C:\oliveconnect',
    [string]$BaseProduction = 'oliveconnect_production'
)
$ErrorActionPreference = 'Stop'

$fichierSecrets = Join-Path $Racine 'secrets\mongodb.env'
if (-not (Test-Path $fichierSecrets)) { throw "$fichierSecrets absent : lancer d'abord proteger-mongodb.ps1." }
$ligne = Get-Content $fichierSecrets | Where-Object { $_ -like 'MONGO_URI_ADMINISTRATEUR=*' } | Select-Object -First 1
if (-not $ligne) { throw "MONGO_URI_ADMINISTRATEUR manque dans $fichierSecrets." }
$adresseAdministrateur = $ligne.Substring('MONGO_URI_ADMINISTRATEUR='.Length)

$env:BASE_PRODUCTION = $BaseProduction
$script = @'
const admin = db.getSiblingDB('admin');
function definirRole(nom, bases) {
  const privileges = bases.map(base => ({ resource: { db: base, system_buckets: '' }, actions: ['find', 'listIndexes'] }));
  if (admin.getRole(nom)) { admin.updateRole(nom, { privileges: privileges, roles: [] }); }
  else { admin.createRole({ role: nom, privileges: privileges, roles: [] }); }
}
definirRole('lectureSeriesProduction', [process.env.BASE_PRODUCTION]);
definirRole('lectureSeriesDeveloppement', ['oliveconnect', 'oliveconnect_test']);
admin.grantRolesToUser('oliveconnect', [{ role: 'lectureSeriesProduction', db: 'admin' }]);
admin.grantRolesToUser('developpement', [{ role: 'lectureSeriesDeveloppement', db: 'admin' }]);
print('roles=ok');
'@
$fichierScript = Join-Path $env:TEMP 'oliveconnect-roles.js'
Set-Content -Path $fichierScript -Value $script -Encoding utf8
try { $resultat = mongosh $adresseAdministrateur --quiet --file $fichierScript 2>&1 } finally { Remove-Item $fichierScript -Force }
if (($resultat -join ' ') -notmatch 'roles=ok') {
    throw ("Ajout des rôles en échec : " + (($resultat -join ' ') -replace 'mongodb://[^@]*@', 'mongodb://***@'))
}
Write-Host 'Rôles de lecture des séries temporelles accordés à oliveconnect et developpement.'
