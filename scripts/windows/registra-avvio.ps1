<#
.SYNOPSIS
  Fase 9: registra l'operazione pianificata che avvia l'applicazione all'accesso a Windows.

.DESCRIPTION
  Da eseguire una volta, in PowerShell aperto come amministratore. L'operazione:
  - parte un minuto dopo l'accesso dell'utente corrente, con i suoi permessi (non da amministratore);
  - esegue avvia-app.ps1 in una finestra nascosta con Windows PowerShell 5.1;
  - se il PC era spento all'ora prevista, parte appena possibile.
  Per rimuoverla: Unregister-ScheduledTask -TaskName 'RetailAnalytics - avvio applicazione'
#>
$ErrorActionPreference = 'Stop'
$nome = 'RetailAnalytics - avvio applicazione'
$script = Join-Path $PSScriptRoot 'avvia-app.ps1'
$utente = "$env:USERDOMAIN\$env:USERNAME"

$azione = New-ScheduledTaskAction -Execute 'powershell.exe' `
    -Argument "-NoProfile -WindowStyle Hidden -ExecutionPolicy Bypass -File `"$script`""
$trigger = New-ScheduledTaskTrigger -AtLogOn -User $utente
$trigger.Delay = 'PT1M'
$principale = New-ScheduledTaskPrincipal -UserId $utente -LogonType Interactive -RunLevel Limited
$impostazioni = New-ScheduledTaskSettingsSet -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries -StartWhenAvailable `
    -ExecutionTimeLimit (New-TimeSpan -Minutes 20)

Register-ScheduledTask -TaskName $nome -Action $azione -Trigger $trigger -Principal $principale `
    -Settings $impostazioni -Description 'Avvia retail-analytics (JAR) per il ciclo serale delle 19:00' -Force | Out-Null
Write-Host "Operazione pianificata registrata: $nome"
Write-Host "Per provarla subito: Start-ScheduledTask -TaskName '$nome'"
