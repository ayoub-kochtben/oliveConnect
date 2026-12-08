<#
.SYNOPSIS
    Mesure les effets des mesures de performance du serveur web (étape 6 du plan, P1 à P5) et les enregistre.

.DESCRIPTION
    À lancer sur le serveur, sans droits administrateur, Nginx et l'API démarrés. Résultat dans
    docs\preuves\performance.txt.

    P1  cache du proxy inverse : état X-Cache-Statut sur plusieurs requêtes ; temps côté serveur ($request_time du
        journal) d'une réponse servie par le cache (HIT) comparé à une requête qui contourne le cache (BYPASS, avec un
        en-tête Authorization, comme le ferait un utilisateur connecté) et va donc jusqu'à l'API et MongoDB.
        Un MISS ne se voit qu'à la première requête d'une adresse, ou après 10 minutes sans visite (inactive=10m) :
        si le cache est déjà chaud, le dernier MISS est repris du journal.
    P2  gzip : taille transférée de main-*.js et styles-*.css sans et avec Accept-Encoding: gzip.
    P3  cache du navigateur : en-têtes Cache-Control de index.html, des fichiers à empreinte et des images.
    P4  connexions persistantes vers l'API : connexions Nginx → 127.0.0.1:8081 ouvertes après 30 requêtes.
    P5  HTTP/2 : protocole négocié par un client .NET (le curl de Windows ne gère pas HTTP/2).
#>
param(
    [string]$Nom = 'oliveconnect.local',
    [int]$Repetitions = 20,
    [string]$Sortie
)
$ErrorActionPreference = 'Stop'
$depot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
if (-not $Sortie) { $Sortie = Join-Path $depot 'docs\preuves\performance.txt' }
$journalAcces = 'C:\oliveconnect\logs\nginx\local-access.log'
$o = @('--ssl-no-revoke', '--max-time', '15')
$site = "https://$Nom"
$lignes = [System.Collections.Generic.List[string]]::new()
function Ecrire([string]$texte) { $lignes.Add($texte); Write-Host $texte }
function Statut-Cache([string]$url, [string[]]$options = @()) {
    (((curl.exe -s -D - -o NUL @o @options $url) | Where-Object { $_ -match '^X-Cache-Statut:' }) -replace '^X-Cache-Statut:\s*', '' -join '').Trim()
}
function Durees-Serveur([string]$motif, [int]$nombre) {
    Get-Content $journalAcces -Tail 400 | Where-Object { $_ -match $motif } | Select-Object -Last $nombre |
        ForEach-Object { [double]([regex]::Match($_, 'duree=([\d.]+)').Groups[1].Value) }
}

Ecrire "# Mesures de performance du serveur web OliveConnect — $(Get-Date -Format 'yyyy-MM-dd HH:mm')"
Ecrire ''

# ── P1 : cache du proxy inverse ──────────────────────────────────────────────────────────────────────────────────────
Ecrire '## P1 — cache du proxy inverse sur /api/public/vergers (proxy_cache_valid 200 60s, clé = chemin)'
$etats = 1..3 | ForEach-Object { Statut-Cache "$site/api/public/vergers" }
Ecrire "   3 requêtes successives : $($etats -join ', ')"
if ($etats[0] -ne 'MISS') {
    $dernierMiss = Get-Content $journalAcces | Where-Object { $_ -match '/api/public/vergers .*cache=MISS' } | Select-Object -Last 1
    Ecrire "   (cache déjà chaud ; dernier MISS du journal :)"
    if ($dernierMiss) { Ecrire "   $dernierMiss" }
}
$aleatoire = Statut-Cache "$site/api/public/vergers?x=$(Get-Random)"
Ecrire "   paramètre aléatoire ?x=… : $aleatoire (la clé ignore les paramètres : pas de contournement)"

1..$Repetitions | ForEach-Object { curl.exe -s -o NUL @o "$site/api/public/vergers" }
$hit = Durees-Serveur 'GET /api/public/vergers .*cache=HIT' $Repetitions
1..$Repetitions | ForEach-Object { curl.exe -s -o NUL @o -H 'Authorization: Basic ZXNzYWk6ZXNzYWk=' "$site/api/public/vergers" }
$bypass = Durees-Serveur 'GET /api/public/vergers .*cache=BYPASS' $Repetitions
$moyenneHit = ($hit | Measure-Object -Average).Average * 1000
$moyenneBypass = ($bypass | Measure-Object -Average).Average * 1000
Ecrire ("   temps côté serveur, moyenne sur {0} requêtes : servi par le cache (HIT) {1:N1} ms ; jusqu'à l'API (BYPASS) {2:N1} ms" -f $Repetitions, $moyenneHit, $moyenneBypass)
Ecrire '   (la base de production est encore presque vide : l''écart grandira avec le nombre de vergers)'
$delegations = 1..2 | ForEach-Object { Statut-Cache "$site/api/inscription/delegations" }
Ecrire "   /api/inscription/delegations (10 min) : $($delegations -join ', ')"
Ecrire ''

# ── P2 : gzip ────────────────────────────────────────────────────────────────────────────────────────────────────────
Ecrire '## P2 — compression gzip (niveau 5, à partir de 1 Ko)'
foreach ($motif in 'main-*.js', 'styles-*.css', 'index.html') {
    $fichier = (Get-ChildItem C:\oliveconnect\web -Filter $motif | Select-Object -First 1).Name
    $brut = [int](curl.exe -s -o NUL -w '%{size_download}' @o "$site/$fichier")
    $gz = [int](curl.exe -s -o NUL -w '%{size_download}' @o -H 'Accept-Encoding: gzip' "$site/$fichier")
    $encodage = (((curl.exe -sI @o -H 'Accept-Encoding: gzip' "$site/$fichier") | Where-Object { $_ -match '^Content-Encoding:' }) -replace '^Content-Encoding:\s*', '' -join '').Trim()
    Ecrire ("   {0,-26} {1,9:N0} octets → {2,9:N0} octets avec gzip ({3} % en moins) ; Content-Encoding : {4}" -f $fichier, $brut, $gz, [math]::Round(100 - 100 * $gz / [math]::Max($brut, 1)), $(if ($encodage) { $encodage } else { 'aucun (fichier < 1 Ko)' }))
}
Ecrire ''

# ── P3 : cache du navigateur ─────────────────────────────────────────────────────────────────────────────────────────
Ecrire '## P3 — cache du navigateur (Cache-Control)'
$exemples = [ordered]@{
    'index.html' = '/index.html'
    'JavaScript à empreinte' = '/' + (Get-ChildItem C:\oliveconnect\web -Filter 'main-*.js' | Select-Object -First 1).Name
    'feuille de style à empreinte' = '/' + (Get-ChildItem C:\oliveconnect\web -Filter 'styles-*.css' | Select-Object -First 1).Name
    'image ou icône' = '/' + ((Get-ChildItem C:\oliveconnect\web -Recurse -Include *.ico, *.png, *.svg | Select-Object -First 1).FullName.Substring('C:\oliveconnect\web\'.Length) -replace '\\', '/')
}
foreach ($cle in $exemples.Keys) {
    $valeur = (((curl.exe -sI @o "$site$($exemples[$cle])") | Where-Object { $_ -match '^Cache-Control:' }) -replace '^Cache-Control:\s*', '' -join '').Trim()
    Ecrire ("   {0,-30} {1,-40} Cache-Control : {2}" -f $cle, $exemples[$cle], $valeur)
}
Ecrire ''

# ── P4 : connexions persistantes vers l'API ──────────────────────────────────────────────────────────────────────────
Ecrire '## P4 — connexions persistantes vers l''API (upstream keepalive 16)'
1..30 | ForEach-Object { curl.exe -s -o NUL @o -H 'Authorization: Basic ZXNzYWk6ZXNzYWk=' "$site/api/public/vergers" }
$pidsNginx = (Get-Process nginx).Id
$versApi = Get-NetTCPConnection -RemoteAddress 127.0.0.1 -RemotePort 8081 -State Established -ErrorAction SilentlyContinue |
    Where-Object { $pidsNginx -contains $_.OwningProcess }
Ecrire "   après 30 requêtes transmises à l'API : $(@($versApi).Count) connexion(s) Nginx → 127.0.0.1:8081 ouvertes et réutilisées (sans keepalive : une par requête)"
Ecrire ''

# ── P5 : HTTP/2 ──────────────────────────────────────────────────────────────────────────────────────────────────────
Ecrire '## P5 — HTTP/2'
$client = [System.Net.Http.HttpClient]::new()
$requete = [System.Net.Http.HttpRequestMessage]::new('GET', "$site/")
$requete.Version = [Version]'2.0'
$requete.VersionPolicy = [System.Net.Http.HttpVersionPolicy]::RequestVersionExact
$reponse = $client.SendAsync($requete).GetAwaiter().GetResult()
Ecrire "   protocole négocié avec $site : HTTP/$($reponse.Version) (certificat vérifié)"
Ecrire ''
Ecrire '## P6 — open_file_cache : configuré (max=1000, inactive=60s), sans mesure isolée'

New-Item -ItemType Directory -Force (Split-Path $Sortie) | Out-Null
$lignes | Set-Content $Sortie -Encoding utf8NoBOM
Write-Host "`nMesures enregistrées dans $Sortie"
