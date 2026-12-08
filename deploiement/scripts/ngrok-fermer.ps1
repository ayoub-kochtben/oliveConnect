<#
.SYNOPSIS
    Ferme l'accès public à OliveConnect : arrête le service ngrok et l'empêche de redémarrer avec Windows.

.DESCRIPTION
    PowerShell administrateur. Le site reste disponible sur le réseau local (https://oliveconnect.local).
    Rouvrir avec ngrok-ouvrir.ps1.
#>
$ErrorActionPreference = 'Stop'
Stop-Service ngrok
Set-Service ngrok -StartupType Manual
Write-Host 'Accès public fermé (service ngrok arrêté, démarrage manuel).' -ForegroundColor Yellow
Get-Service ngrok | Format-Table Name, Status, StartType -AutoSize
