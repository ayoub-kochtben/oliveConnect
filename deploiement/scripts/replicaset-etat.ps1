<#
    Affiche l'état du jeu de réplicas « rs0 » : qui est primaire, qui est secondaire,
    le retard de réplication de chaque nœud et la taille de l'oplog.

    À utiliser avant une démonstration pour vérifier que les trois nœuds répondent.
#>
[CmdletBinding()]
param(
    [string] $Mongosh = "$env:LOCALAPPDATA\Programs\mongosh\mongosh.exe",
    [string] $Adresse = 'mongodb://localhost:27018,localhost:27019,localhost:27020/?replicaSet=rs0'
)

$ErrorActionPreference = 'Stop'
if (-not (Test-Path $Mongosh)) { throw "Introuvable : $Mongosh" }

$script = @'
const s = rs.status();
print("jeu      : " + s.set);
print("membres  : " + s.members.length);
print("");
// Le retard se mesure par rapport a l'optime du primaire, pas par rapport a l'heure courante :
// sans ecriture recente, un ecart avec l'heure courante ne signifie aucun retard de replication.
const primaire = s.members.find(m => m.stateStr === "PRIMARY");
for (const m of s.members) {
  let retard = "-";
  if (primaire && m.optimeDate && primaire.optimeDate) {
    retard = Math.max(0, Math.round((primaire.optimeDate - m.optimeDate) / 1000)) + " s";
  }
  print("  " + m.name.padEnd(18) + m.stateStr.padEnd(12) + "sante=" + m.health + "   retard=" + retard);
}
print("");
const oplog = db.getSiblingDB("local").oplog.rs.stats();
print("oplog    : " + (oplog.maxSize / 1048576).toFixed(0) + " Mo au maximum");
const bd = db.getSiblingDB("oliveconnect");
print("base     : " + bd.getCollectionNames().length + " collections");
'@

$fichier = Join-Path $env:TEMP 'oliveconnect-rs-etat.js'
Set-Content -Path $fichier -Value $script -Encoding utf8
& $Mongosh --quiet $Adresse --file $fichier
Remove-Item $fichier -Force
