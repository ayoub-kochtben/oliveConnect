<#
.SYNOPSIS
    Construit l'API et l'interface, puis les copie dans C:\oliveconnect (étape 2.2 du plan de déploiement).

.DESCRIPTION
    - API : mvnw clean package (tests compris, sauf -SansTests) → C:\oliveconnect\api\oliveconnect.jar
    - Interface : npm ci + ng build → contenu de dist\oliveconnect-frontend\browser recopié dans C:\oliveconnect\web
      (robocopy /MIR : les fichiers d'une ancienne version sont retirés)
    Si le service de l'API tourne, il est arrêté pendant la copie du jar puis redémarré.
    Pas besoin d'être administrateur, sauf pour arrêter / redémarrer le service.
#>
param(
    [string]$Racine = 'C:\oliveconnect',
    [switch]$SansTests
)
$ErrorActionPreference = 'Stop'
$depot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path

Write-Host '== API ==' -ForegroundColor Cyan
Push-Location (Join-Path $depot 'backend')
try {
    $options = @('-q', 'clean', 'package')
    if ($SansTests) { $options += '-DskipTests' }
    & .\mvnw.cmd @options
    if ($LASTEXITCODE -ne 0) { throw 'La construction de l''API a échoué.' }
    $jar = Get-ChildItem target\oliveconnect-*.jar | Where-Object Name -notmatch 'plain' | Select-Object -First 1
} finally { Pop-Location }

Write-Host '== Interface ==' -ForegroundColor Cyan
Push-Location (Join-Path $depot 'frontend')
try {
    npm ci --no-audit --no-fund
    if ($LASTEXITCODE -ne 0) { throw 'npm ci a échoué.' }
    npx ng build
    if ($LASTEXITCODE -ne 0) { throw 'ng build a échoué.' }
} finally { Pop-Location }

Write-Host '== Copie ==' -ForegroundColor Cyan
$service = Get-Service oliveconnect-api -ErrorAction SilentlyContinue
$relancer = $service -and $service.Status -eq 'Running'
if ($relancer) { Stop-Service oliveconnect-api }
Copy-Item $jar.FullName (Join-Path $Racine 'api\oliveconnect.jar') -Force
if ($relancer) { Start-Service oliveconnect-api }

robocopy (Join-Path $depot 'frontend\dist\oliveconnect-frontend\browser') (Join-Path $Racine 'web') /MIR /NFL /NDL /NJH /NP | Out-Null
if ($LASTEXITCODE -ge 8) { throw "robocopy a échoué (code $LASTEXITCODE)." }

Write-Host ("API : {0:N1} Mo ; interface : {1} fichiers" -f ((Get-Item (Join-Path $Racine 'api\oliveconnect.jar')).Length / 1MB),
    (Get-ChildItem (Join-Path $Racine 'web') -Recurse -File).Count) -ForegroundColor Green
