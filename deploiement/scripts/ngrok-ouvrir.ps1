<#
.SYNOPSIS
    Ouvre l'accès public à OliveConnect : démarre le service ngrok (le site reste servi en local dans tous les cas).

.DESCRIPTION
    PowerShell administrateur. Le service est installé par installer-ngrok.ps1. Fermer l'accès après une
    démonstration (ngrok-fermer.ps1) réduit la surface exposée sur Internet au strict temps nécessaire.
#>
$ErrorActionPreference = 'Stop'
Set-Service ngrok -StartupType Automatic
Start-Service ngrok
$domaine = (Select-String -Path 'C:\oliveconnect\secrets\ngrok.yml' -Pattern 'url:\s*(https://\S+)' | Select-Object -First 1).Matches.Groups[1].Value
Write-Host "Accès public ouvert : $domaine" -ForegroundColor Green
Get-Service ngrok | Format-Table Name, Status, StartType -AutoSize
