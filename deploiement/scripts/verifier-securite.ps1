<#
.SYNOPSIS
    Rejoue les preuves des mesures de sécurité du serveur web (étape 5 du plan, S1 à S7) et les enregistre.

.DESCRIPTION
    À lancer sur le serveur, sans droits administrateur, Nginx et l'API démarrés. Chaque ligne donne la mesure, ce
    qui est attendu, ce qui est obtenu et OK / ÉCHEC. Le résultat est écrit dans docs\preuves\securite.txt.

    « Adresse non locale » : une requête du serveur vers sa propre adresse réseau (https://<adresse IP>) arrive à
    Nginx avec cette adresse comme source, et non 127.0.0.1 ; elle sert donc d'essai « depuis une autre machine »
    pour la zone /actuator/ (S5). Un essai depuis un autre PC du réseau reste à faire pour le rapport.

    Attention : l'essai S2 déclenche la limitation de débit de la connexion pour 127.0.0.1 pendant environ une minute.
#>
param(
    [string]$AdresseIp,
    [string]$Nom = 'oliveconnect.local',
    [string]$Sortie
)
$ErrorActionPreference = 'Stop'
$depot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
if (-not $Sortie) { $Sortie = Join-Path $depot 'docs\preuves\securite.txt' }
if (-not $AdresseIp) { $AdresseIp = (Get-NetIPConfiguration | Where-Object IPv4DefaultGateway | Select-Object -First 1).IPv4Address.IPAddress }

$o = @('--ssl-no-revoke', '--max-time', '10')        # curl de Windows : la révocation d'une racine locale est invérifiable
$site = "https://$Nom"
$lignes = [System.Collections.Generic.List[string]]::new()
$echecs = 0
function Ecrire([string]$texte) { $lignes.Add($texte); Write-Host $texte }
function Verifier([string]$mesure, [string]$essai, [string]$attendu, [string]$obtenu, [bool]$reussi) {
    if (-not $reussi) { $script:echecs++ }
    Ecrire ("{0,-4} {1,-58} attendu : {2,-28} obtenu : {3}  [{4}]" -f $mesure, $essai, $attendu, $obtenu, $(if ($reussi) { 'OK' } else { 'ÉCHEC' }))
}
function Code([string]$url, [string[]]$options = @()) { curl.exe -s -o NUL -w '%{http_code}' @o @options $url }
function Entete([string]$url, [string]$nom) {
    ((curl.exe -sI @o $url) | Where-Object { $_ -match "^${nom}:" } | Select-Object -First 1) -replace "^${nom}:\s*", '' -replace '\s+$', ''
}

Ecrire "# Preuves de sécurité du serveur web OliveConnect — $(Get-Date -Format 'yyyy-MM-dd HH:mm')"
Ecrire "# Serveur : $Nom / $AdresseIp — Nginx $((& C:\oliveconnect\outils\nginx\nginx.exe -v 2>&1) -replace '.*/', '')"
Ecrire ''

# S1 — TLS et redirection
$redirection = curl.exe -s -o NUL -w '%{http_code} %{redirect_url}' @o "http://$Nom/carte"
Verifier 'S1' "http://$Nom/carte" '301 vers https://' $redirection ($redirection -eq "301 https://$Nom/carte")
$redirectionIp = curl.exe -s -o NUL -w '%{http_code} %{redirect_url}' @o "http://$AdresseIp/"
Verifier 'S1' "http://$AdresseIp/" '301 vers https://' $redirectionIp ($redirectionIp -eq "301 https://$AdresseIp/")
$tls = curl.exe -s -o NUL -w '%{http_code} certificat=%{ssl_verify_result}' @o "$site/"
Verifier 'S1' "$site/ (certificat vérifié, sans -k)" '200 certificat=0' $tls ($tls -eq '200 certificat=0')
# Versions de TLS : OpenSSL (fourni avec Git), car le curl de Windows 10 ne parle ni TLS 1.3 ni toujours TLS 1.1 :
# son échec ne prouverait rien sur le serveur.
$openssl = @('C:\Program Files\Git\usr\bin\openssl.exe', 'C:\Program Files\Git\mingw64\bin\openssl.exe') |
    Where-Object { Test-Path $_ } | Select-Object -First 1
if ($openssl) {
    foreach ($version in @(@('-tls1', 'TLS 1.0', $false), @('-tls1_1', 'TLS 1.1', $false), @('-tls1_2', 'TLS 1.2', $true), @('-tls1_3', 'TLS 1.3', $true))) {
        $arguments = @('s_client', '-connect', '127.0.0.1:443', '-servername', $Nom, $version[0])
        if (-not $version[2]) { $arguments += @('-cipher', 'DEFAULT:@SECLEVEL=0') }   # sinon OpenSSL refuse lui-même
        $reponse = ('' | & $openssl @arguments 2>&1) -join "`n"
        $accepte = $reponse -match 'New, TLSv1\.[0-3]' -and $reponse -notmatch 'Cipher is \(NONE\)'
        Verifier 'S1' "$($version[1]) (openssl s_client)" $(if ($version[2]) { 'accepté' } else { 'refusé' }) $(if ($accepte) { 'accepté' } else { 'refusé' }) ($accepte -eq $version[2])
    }
} else {
    Ecrire 'S1   versions de TLS : OpenSSL introuvable (installer Git pour Windows), vérification non faite'
}
$hsts = Entete "$site/" 'Strict-Transport-Security'
Verifier 'S1' 'en-tête Strict-Transport-Security' 'max-age=31536000' $hsts ($hsts -eq 'max-age=31536000')

# S2 — limitation de débit
$codes = 1..10 | ForEach-Object {
    curl.exe -s -o NUL -w '%{http_code}' @o -X POST "$site/api/connexion" -H 'Content-Type: application/json' --data '{}'
}
$acceptees = ($codes | Where-Object { $_ -ne '429' }).Count
$refusees = ($codes | Where-Object { $_ -eq '429' }).Count
Verifier 'S2' '10 POST /api/connexion en rafale (10/min, burst 5)' '6 passent puis 429' "$($codes -join ' ')" ($acceptees -eq 6 -and $refusees -eq 4)
$page429 = (curl.exe -s @o -X POST "$site/api/connexion" -H 'Content-Type: application/json' --data '{}' | Select-String '<h1>').Line
Verifier 'S2' 'page renvoyée au-delà' 'Trop de requêtes' ($page429 -replace '<[^>]+>', '' -replace '^\s+|\s+$', '') ($page429 -match 'Trop de requ')
$trace = Get-Content C:\oliveconnect\logs\nginx\local-error.log -Tail 20 | Where-Object { $_ -match 'limiting requests.*zone "connexion"' } | Select-Object -Last 1
Verifier 'S2' 'trace dans local-error.log' 'limiting requests' $(if ($trace) { 'présente' } else { 'absente' }) ([bool]$trace)

# S3 — signature masquée
$serveur = Entete "$site/" 'Server'
Verifier 'S3' 'en-tête Server' 'nginx (sans version)' $serveur ($serveur -eq 'nginx')
$serveur404 = Entete "$site/inexistant.js" 'Server'
Verifier 'S3' 'en-tête Server sur une erreur 404' 'nginx (sans version)' $serveur404 ($serveur404 -eq 'nginx')
$version = ((& C:\oliveconnect\outils\nginx\nginx.exe -v 2>&1) -replace '.*/', '').Trim()
$fuite = (curl.exe -s @o "$site/inexistant.js") -match [regex]::Escape($version)
Verifier 'S3' 'numéro de version absent des pages d''erreur' "pas de « $version »" $(if ($fuite) { 'présent' } else { 'absent' }) (-not $fuite)

# S4 — fichiers cachés et sensibles
foreach ($chemin in '/.env', '/.git/config', '/.htaccess', '/oliveconnect.log', '/application.yml', '/sauvegarde.bak', '/main.js.map', '/rootCA-key.pem') {
    $c = Code "$site$chemin"
    Verifier 'S4' $chemin '403' $c ($c -eq '403')
}

# S5 — zone technique /actuator/
$local = Code "https://localhost/actuator/health"
Verifier 'S5' '/actuator/health depuis 127.0.0.1' '200' $local ($local -eq '200')
$distant = Code "https://$AdresseIp/actuator/health"
Verifier 'S5' "/actuator/health depuis $AdresseIp (adresse non locale)" '403' $distant ($distant -eq '403')
$prometheus = Code "https://$AdresseIp/actuator/prometheus"
Verifier 'S5' "/actuator/prometheus depuis $AdresseIp" '403' $prometheus ($prometheus -eq '403')
$ngrok = curl.exe -s -o NUL -w '%{http_code}' -H 'Host: essai.ngrok-free.app' -H 'X-Forwarded-For: 203.0.113.5' 'http://127.0.0.1:8088/actuator/health'
Verifier 'S5' '/actuator/health par l''entrée ngrok' '403' $ngrok ($ngrok -eq '403')

# S6 — hôte par défaut
$inconnuHttp = curl.exe -s -o NUL -w '%{http_code}' @o -H 'Host: inconnu.test' "http://$AdresseIp/"
Verifier 'S6' 'HTTP, Host: inconnu.test' '000 (connexion fermée)' $inconnuHttp ($inconnuHttp -eq '000')
$inconnuHttps = curl.exe -s -o NUL -w '%{http_code}' @o -H 'Host: inconnu.test' "https://$AdresseIp/"
Verifier 'S6' 'HTTPS, Host: inconnu.test' '000 (connexion fermée)' $inconnuHttps ($inconnuHttps -eq '000')
$ipDirecte = Code "https://$AdresseIp/"
Verifier 'S6' "https://$AdresseIp/ (adresse déclarée, sans SNI)" '200' $ipDirecte ($ipDirecte -eq '200')

# S7 — en-têtes de sécurité, taille et contrôle d'accès de l'API
$attendus = [ordered]@{
    'X-Content-Type-Options' = 'nosniff'; 'X-Frame-Options' = 'DENY'; 'Referrer-Policy' = 'no-referrer'
    'Permissions-Policy' = 'geolocation=(self), camera=(self), microphone=()'
}
foreach ($nom in $attendus.Keys) {
    $valeur = Entete "$site/" $nom
    Verifier 'S7' "en-tête $nom" $attendus[$nom] $valeur ($valeur -eq $attendus[$nom])
}
$csp = Entete "$site/" 'Content-Security-Policy'
Verifier 'S7' 'Content-Security-Policy : scripts du site seulement' "script-src 'self'" $(if ($csp -match "script-src 'self';") { "script-src 'self'" } else { $csp }) ($csp -match "script-src 'self';" -and $csp -match "frame-ancestors 'none'")
$cspJs = Entete "$site/$((Get-ChildItem C:\oliveconnect\web -Filter 'main-*.js').Name)" 'Content-Security-Policy'
Verifier 'S7' 'en-têtes aussi sur les fichiers mis en cache (héritage)' 'CSP présente' $(if ($cspJs) { 'CSP présente' } else { 'absente' }) ([bool]$cspJs)
$fichier = Join-Path $env:TEMP 'oliveconnect-7mo.bin'
[IO.File]::WriteAllBytes($fichier, [byte[]]::new(7MB))
$gros = curl.exe -s -o NUL -w '%{http_code}' @o -X POST "$site/api/signalements" -H 'Content-Type: application/octet-stream' --data-binary "@$fichier"
Remove-Item $fichier -Force
Verifier 'S7' 'envoi de 7 Mo (client_max_body_size 6m)' '413' $gros ($gros -eq '413')
$profil = Code "$site/api/profil"
Verifier 'S7' '/api/profil sans jeton (contrôle par l''API)' '401' $profil ($profil -eq '401')

Ecrire ''
Ecrire $(if ($echecs -eq 0) { 'Résultat : toutes les vérifications sont OK.' } else { "Résultat : $echecs vérification(s) en ÉCHEC." })
New-Item -ItemType Directory -Force (Split-Path $Sortie) | Out-Null
$lignes | Set-Content $Sortie -Encoding utf8NoBOM
Write-Host "Preuves enregistrées dans $Sortie"
if ($echecs -gt 0) { exit 1 }
