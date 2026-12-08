<#
.SYNOPSIS
    Pare-feu Windows du serveur OliveConnect (étape 8 du plan de déploiement).

.DESCRIPTION
    À lancer dans PowerShell 7 ouvert « en tant qu'administrateur ».

    Constat sur le serveur (2026-12-08) : le pare-feu était DÉSACTIVÉ pour les profils « Privé » et « Domaine », et un
    programme sans rapport (écouteur Oracle TNSLSNR.EXE) écoute sur toutes les adresses au port 8081, celui de l'API.
    Sur un réseau déclaré privé, tout port ouvert d'un programme du PC était donc joignable par le réseau.

    1. Active le pare-feu sur les trois profils ; connexions entrantes bloquées par défaut, sortantes permises
       (ngrok, mises à jour, tuiles de carte).
    2. -ReseauPrive : déclare le Wi-Fi actuel « Privé » (réseau de confiance de la démonstration).
    3. Règles OliveConnect, recréées à chaque lancement (groupe « OliveConnect ») :
       - AUTORISER TCP 80 et 443 en entrée, profil Privé seulement, pour nginx.exe uniquement : les PC et
         téléphones du réseau local ouvrent https://<adresse du serveur>. Sur un réseau public (café, gare), rien.
       - BLOQUER en entrée, tous profils, TCP 8081 (API), 8088 (entrée du tunnel), 27017 (MongoDB), 4040 (ngrok),
         9090 (Prometheus), 3000 (Grafana), 9115 (sondes), 9182 (mesures Windows). Ces services écoutent déjà sur 127.0.0.1 ;
         la règle de blocage l'emporte sur toute règle d'autorisation, et protège aussi d'un programme qui
         écouterait sur ces ports par erreur (cas d'Oracle sur 8081).
       Aucune règle pour ngrok : son tunnel est une connexion sortante.
    4. Affiche l'état final.

    Contrôle depuis un AUTRE PC du réseau (le PC lui-même ne passe pas par son pare-feu) :
      Test-NetConnection <adresse> -Port 443   → TcpTestSucceeded True
      Test-NetConnection <adresse> -Port 8081  → False   (idem 8088, 27017, 4040)
#>
param(
    [switch]$ReseauPrive
)
$ErrorActionPreference = 'Stop'
if ($PSVersionTable.PSVersion.Major -lt 7) { throw "Lancer ce script avec PowerShell 7 (pwsh)." }
$identite = [Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()
if (-not $identite.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    throw "Lancer ce script dans un PowerShell ouvert en tant qu'administrateur."
}

# 1. Pare-feu actif partout
Set-NetFirewallProfile -Profile Domain, Private, Public -Enabled True -DefaultInboundAction Block -DefaultOutboundAction Allow

# 2. Réseau de confiance
if ($ReseauPrive) {
    Get-NetConnectionProfile | Where-Object IPv4Connectivity -eq 'Internet' | ForEach-Object {
        Set-NetConnectionProfile -InterfaceIndex $_.InterfaceIndex -NetworkCategory Private
        Write-Host "Réseau « $($_.Name) » déclaré Privé."
    }
}

# 3. Règles OliveConnect
Get-NetFirewallRule -Group 'OliveConnect' -ErrorAction SilentlyContinue | Remove-NetFirewallRule
$nginx = 'C:\oliveconnect\outils\nginx\nginx.exe'
New-NetFirewallRule -Group 'OliveConnect' -DisplayName 'OliveConnect - Nginx HTTP et HTTPS (réseau privé)' `
    -Direction Inbound -Protocol TCP -LocalPort 80, 443 -Program $nginx -Action Allow -Profile Private | Out-Null
New-NetFirewallRule -Group 'OliveConnect' -DisplayName 'OliveConnect - ports internes bloqués' `
    -Direction Inbound -Protocol TCP -LocalPort 8081, 8088, 27017, 4040, 9090, 3000, 9115, 9182 -Action Block -Profile Any | Out-Null

# 4. État
Get-NetFirewallProfile | Format-Table Name, Enabled, DefaultInboundAction, DefaultOutboundAction -AutoSize
Get-NetConnectionProfile | Format-Table Name, InterfaceAlias, NetworkCategory -AutoSize
Get-NetFirewallRule -Group 'OliveConnect' | ForEach-Object {
    $p = $_ | Get-NetFirewallPortFilter
    [pscustomobject]@{ Règle = $_.DisplayName; Action = $_.Action; Profil = $_.Profile; Ports = ($p.LocalPort -join ',') }
} | Format-Table -AutoSize
$autres = Get-NetFirewallRule -Direction Inbound -Enabled True -Action Allow |
    Where-Object { $_.Group -ne 'OliveConnect' -and $_.DisplayName -match 'nginx|java|mongo|Oracle|TNS|ngrok' }
if ($autres) {
    Write-Host 'Autres règles d''autorisation trouvées pour ces programmes (créées par Windows au premier lancement) :' -ForegroundColor Yellow
    $autres | Format-Table DisplayName, Profile, Action -AutoSize
    Write-Host 'Les ports internes restent bloqués par la règle de blocage ; les supprimer si elles ne servent pas :'
    Write-Host '  $autres | Remove-NetFirewallRule'
}
if ((Get-NetConnectionProfile | Where-Object IPv4Connectivity -eq 'Internet').NetworkCategory -contains 'Public') {
    Write-Host 'Le réseau actuel est « Public » : le site n''est pas joignable depuis le réseau local. Relancer avec -ReseauPrive sur le réseau de la démonstration.' -ForegroundColor Yellow
}
