<#
.SYNOPSIS
    État de tout le déploiement d'OliveConnect en une commande (à lancer au début d'une journée ou d'une démonstration).

.DESCRIPTION
    Sans droits administrateur. Affiche, en vert ou en rouge :
      - les services Windows (MongoDB, API, Nginx, ngrok, supervision) ;
      - le site par le réseau local, l'API, MongoDB, l'adresse publique ngrok ;
      - Prometheus (cibles « up ») et Grafana ;
      - l'espace libre sur C: et D:.
    Ne change rien.
#>
param([string]$DomaineNgrok = 'brentley-vasoinhibitory-together.ngrok-free.dev')
$ok = 0; $ko = 0
function Ligne([string]$quoi, [bool]$bon, [string]$detail) {
    if ($bon) { $script:ok++ } else { $script:ko++ }
    Write-Host ("  {0,-44} {1,-6} {2}" -f $quoi, $(if ($bon) { 'OK' } else { 'KO' }), $detail) -ForegroundColor $(if ($bon) { 'Green' } else { 'Red' })
}
function Code([string]$url, [string[]]$plus = @()) { curl.exe -s -o NUL -w '%{http_code}' --ssl-no-revoke --max-time 10 @plus $url }

Write-Host "`nServices Windows" -ForegroundColor Cyan
foreach ($nom in 'MongoDB', 'oliveconnect-api', 'nginx', 'ngrok', 'windows_exporter', 'blackbox_exporter', 'prometheus', 'grafana') {
    $s = Get-Service $nom -ErrorAction SilentlyContinue
    if ($s) { Ligne $nom ($s.Status -eq 'Running') "$($s.Status), démarrage $($s.StartType)" }
    else {
        $p = Get-Process ($nom -replace 'oliveconnect-api', 'java' -replace 'MongoDB', 'mongod') -ErrorAction SilentlyContinue
        Ligne $nom ([bool]$p) $(if ($p) { 'pas encore en service : lancé à la main' } else { 'ni service ni processus' })
    }
}

Write-Host "`nApplication" -ForegroundColor Cyan
$c = Code 'https://oliveconnect.local/'; Ligne 'https://oliveconnect.local/' ($c -eq '200') $c
$c = Code 'https://oliveconnect.local/api/public/vergers'; Ligne 'API par Nginx (/api/public/vergers)' ($c -eq '200') $c
$sante = curl.exe -s --max-time 5 http://127.0.0.1:8081/actuator/health
Ligne 'santé de l''API (127.0.0.1:8081)' ($sante -match '"UP"') $sante
$mongo = Test-NetConnection 127.0.0.1 -Port 27017 -InformationLevel Quiet -WarningAction SilentlyContinue
Ligne 'MongoDB (127.0.0.1:27017)' $mongo ''
$c = Code "https://$DomaineNgrok/" @('-H', 'ngrok-skip-browser-warning: 1'); Ligne "accès public https://$DomaineNgrok" ($c -eq '200') $(if ($c -eq '200') { $c } else { "$c (tunnel fermé ?)" })

Write-Host "`nSupervision" -ForegroundColor Cyan
try {
    $cibles = (Invoke-RestMethod http://127.0.0.1:9090/api/v1/targets -TimeoutSec 5).data.activeTargets
    $bas = @($cibles | Where-Object health -ne 'up')
    Ligne 'Prometheus (127.0.0.1:9090)' ($bas.Count -eq 0) ("{0}/{1} cibles up {2}" -f ($cibles.Count - $bas.Count), $cibles.Count, (($bas | ForEach-Object { $_.labels.instance }) -join ', '))
    $alertes = (Invoke-RestMethod http://127.0.0.1:9090/api/v1/alerts -TimeoutSec 5).data.alerts | Where-Object state -eq 'firing'
    Ligne 'alertes en cours' (-not $alertes) $(if ($alertes) { ($alertes.labels.alertname | Sort-Object -Unique) -join ', ' } else { 'aucune' })
} catch { Ligne 'Prometheus (127.0.0.1:9090)' $false 'injoignable' }
try { $g = Invoke-RestMethod http://127.0.0.1:3000/api/health -TimeoutSec 5; Ligne 'Grafana (127.0.0.1:3000)' ($g.database -eq 'ok') "version $($g.version)" }
catch { Ligne 'Grafana (127.0.0.1:3000)' $false 'injoignable' }

Write-Host "`nDisques" -ForegroundColor Cyan
foreach ($v in Get-Volume -DriveLetter C, D -ErrorAction SilentlyContinue) {
    $pc = 100 * $v.SizeRemaining / $v.Size
    Ligne "espace libre sur $($v.DriveLetter):" ($pc -ge 10) ("{0:N1} Go ({1:N0} %)" -f ($v.SizeRemaining / 1GB), $pc)
}
Write-Host ("`n{0} OK, {1} KO`n" -f $ok, $ko) -ForegroundColor $(if ($ko -eq 0) { 'Green' } else { 'Yellow' })
