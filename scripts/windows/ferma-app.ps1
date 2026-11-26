<#
.SYNOPSIS
  Fase 9: ferma l'applicazione avviata in background (prima di sviluppare con spring-boot:run).

.DESCRIPTION
  Cerca il processo in ascolto sulla porta 8081 e lo chiude solo se e' un processo Java: non tocca altri programmi.
#>
param([int] $PortaApp = 8081)

$connessioni = Get-NetTCPConnection -LocalPort $PortaApp -State Listen -ErrorAction SilentlyContinue
if (-not $connessioni) {
    Write-Host "Nessun programma in ascolto sulla porta $PortaApp."
    exit 0
}
foreach ($id in ($connessioni.OwningProcess | Sort-Object -Unique)) {
    $processo = Get-Process -Id $id -ErrorAction SilentlyContinue
    if ($processo -and $processo.ProcessName -match '^javaw?$') {
        Stop-Process -Id $id
        Write-Host "Applicazione fermata (PID $id)."
    } elseif ($processo) {
        Write-Host "Sulla porta $PortaApp c'e' $($processo.ProcessName) (PID $id), non Java: non lo chiudo."
    }
}
