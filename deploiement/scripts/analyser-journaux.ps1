<#
.SYNOPSIS
    Résume les journaux d'accès de Nginx (format « oliveconnect » de l'étape 3) : étape 10 du plan de déploiement.

.DESCRIPTION
    Sans droits administrateur. Lit les journaux d'accès du jour (et les journaux datés de -Jours derniers jours,
    compressés compris) et donne, par entrée (local / ngrok) : nombre de requêtes, répartition des statuts,
    429 (limitation de débit), erreurs 5xx, taux de réussite du cache de l'API, temps de réponse moyen et 95e centile,
    adresses les plus actives et chemins refusés (403/404). Résultat dans docs\preuves\journaux.txt.
#>
param(
    [string]$Dossier = 'C:\oliveconnect\logs\nginx',
    [int]$Jours = 1,
    [string]$Sortie
)
$ErrorActionPreference = 'Stop'
$depot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
if (-not $Sortie) { $Sortie = Join-Path $depot 'docs\preuves\journaux.txt' }
$motif = '^(?<ip>\S+) \[(?<date>[^\]]+)\] "(?<methode>\S+) (?<chemin>\S+) [^"]*" statut=(?<statut>\d{3}) taille=(?<taille>\d+) duree=(?<duree>[\d.]+) amont=(?<amont>\S+) cache=(?<cache>\S+)'
$limite = (Get-Date).AddDays(-$Jours)

function Lire-Lignes([string]$entree) {
    $fichiers = Get-ChildItem $Dossier -File | Where-Object { $_.Name -like "$entree-access*" -and $_.LastWriteTime -ge $limite }
    foreach ($f in $fichiers) {
        if ($f.Extension -eq '.zip') {
            $zip = [IO.Compression.ZipFile]::OpenRead($f.FullName)
            try { foreach ($e in $zip.Entries) { $l = [IO.StreamReader]::new($e.Open()); while ($null -ne ($x = $l.ReadLine())) { $x }; $l.Dispose() } }
            finally { $zip.Dispose() }
        } else {
            # FileShare.ReadWrite : Nginx garde le journal du jour ouvert
            $flux = [IO.FileStream]::new($f.FullName, 'Open', 'Read', 'ReadWrite, Delete')
            $l = [IO.StreamReader]::new($flux); while ($null -ne ($x = $l.ReadLine())) { $x }; $l.Dispose()
        }
    }
}

$lignes = [System.Collections.Generic.List[string]]::new()
function Ecrire([string]$texte) { $lignes.Add($texte); Write-Host $texte }
Ecrire "# Analyse des journaux d'accès de Nginx — $(Get-Date -Format 'yyyy-MM-dd HH:mm') — $Jours jour(s), dossier $Dossier"

foreach ($entree in 'local', 'ngrok', 'defaut') {
    $requetes = foreach ($ligne in Lire-Lignes $entree) { $m = [regex]::Match($ligne, $motif); if ($m.Success) { $m } }
    Ecrire ''
    Ecrire "## Entrée « $entree » : $(@($requetes).Count) requête(s)"
    if (-not $requetes) { continue }
    $statuts = $requetes | Group-Object { $_.Groups['statut'].Value } | Sort-Object Name
    Ecrire ('   statuts : ' + (($statuts | ForEach-Object { "$($_.Name)×$($_.Count)" }) -join '  '))
    $e5 = @($requetes | Where-Object { $_.Groups['statut'].Value -like '5*' }).Count
    $e429 = @($requetes | Where-Object { $_.Groups['statut'].Value -eq '429' }).Count
    Ecrire "   erreurs serveur 5xx : $e5 ; refus par limitation de débit (429) : $e429"
    $cache = $requetes | Where-Object { $_.Groups['cache'].Value -ne '-' } | Group-Object { $_.Groups['cache'].Value }
    if ($cache) {
        $hit = ($cache | Where-Object Name -eq 'HIT').Count; $total = ($cache | Measure-Object Count -Sum).Sum
        Ecrire ("   cache de l'API : {0} ; taux de réussite {1:N0} %" -f (($cache | ForEach-Object { "$($_.Name)×$($_.Count)" }) -join '  '), (100 * $hit / [math]::Max($total, 1)))
    }
    $durees = $requetes | ForEach-Object { [double]$_.Groups['duree'].Value } | Sort-Object
    $p95 = $durees[[math]::Min($durees.Count - 1, [math]::Ceiling(0.95 * $durees.Count) - 1)]
    Ecrire ("   temps de réponse : moyen {0:N1} ms, 95e centile {1:N1} ms, maximum {2:N1} ms" -f (($durees | Measure-Object -Average).Average * 1000), ($p95 * 1000), ($durees[-1] * 1000))
    Ecrire ('   adresses les plus actives : ' + (($requetes | Group-Object { $_.Groups['ip'].Value } | Sort-Object Count -Descending | Select-Object -First 5 | ForEach-Object { "$($_.Name) ($($_.Count))" }) -join ', '))
    $refus = $requetes | Where-Object { $_.Groups['statut'].Value -in '403', '404', '444' } | Group-Object { $_.Groups['chemin'].Value } | Sort-Object Count -Descending | Select-Object -First 8
    if ($refus) { Ecrire ('   chemins refusés (403/404) : ' + (($refus | ForEach-Object { "$($_.Name) ($($_.Count))" }) -join ', ')) }
}

New-Item -ItemType Directory -Force (Split-Path $Sortie) | Out-Null
$lignes | Set-Content $Sortie -Encoding utf8NoBOM
Write-Host "`nAnalyse enregistrée dans $Sortie"
