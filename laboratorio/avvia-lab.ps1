<#
.SYNOPSIS
  Fase 13, giorno 3: avvia l'applicazione di LABORATORIO (database retail_analytics_lab, porta 8082).

.DESCRIPTION
  - Rifiuta di partire se l'applicazione normale e' attiva sulla porta 8081 (8 GB di RAM non bastano per due JVM):
    fermala prima con scripts\windows\ferma-app.ps1. Con -Forza si parte comunque.
  - Usa lo stesso JAR di esecuzione\, dal progetto come cartella di lavoro: config\local-secrets.properties e
    ml\modelli si trovano come per l'applicazione normale.
  - Al primo avvio il generatore crea lo storico fino a -FineStorico (con la scala indicata) nel database di
    laboratorio; ai successivi non rigenera nulla (retail.generator.force resta false).
  - I file dei negozi del laboratorio stanno in ..\dati\lab\csv, mai in ..\dati\csv.
  - Il calcolo automatico dopo l'import e il meteo di Open-Meteo sono spenti: le previsioni si calcolano solo a
    richiesta, da scenari.py.
  - Le impostazioni passano come argomenti del comando java: nessuna variabile d'ambiente del terminale viene
    modificata, quindi un successivo avvia-app.ps1 nello stesso terminale parte sul database normale.
  Compatibile con Windows PowerShell 5.1.
#>
param(
    [string] $FineStorico = '2026-11-08',
    [double] $Scala = 0.3,
    [int] $Porta = 8082,
    [int] $PortaApp = 8081,
    [int] $AttesaMinuti = 40,
    [switch] $Forza
)

$ErrorActionPreference = 'Stop'
$progetto = Split-Path -Parent $PSScriptRoot                           # retail-analytics\laboratorio -> retail-analytics
$esecuzione = Join-Path (Split-Path -Parent $progetto) 'esecuzione'
$jar = Join-Path $esecuzione 'retail-analytics.jar'
$log = Join-Path $esecuzione 'logs\lab.log'
New-Item -ItemType Directory -Force -Path (Join-Path $esecuzione 'logs') | Out-Null
New-Item -ItemType Directory -Force -Path (Join-Path (Split-Path -Parent $progetto) 'dati\lab\csv') | Out-Null

function PortaAperta([int] $porta) {
    $client = New-Object Net.Sockets.TcpClient
    try { $client.Connect('127.0.0.1', $porta); return $true } catch { return $false } finally { $client.Dispose() }
}

if (-not (Test-Path $jar)) { throw "JAR non trovato: $jar (avvia prima l'applicazione normale almeno una volta)" }
if ((PortaAperta $PortaApp) -and -not $Forza) {
    throw "L'applicazione normale e' attiva sulla porta $PortaApp. Fermala (scripts\windows\ferma-app.ps1) e riprova."
}
if (PortaAperta $Porta) { throw "La porta $Porta e' gia' in uso: l'applicazione di laboratorio e' gia' avviata?" }
if (-not (PortaAperta 3310)) { throw "MySQL non raggiungibile sulla porta 3310: Docker Desktop e mysql_9 sono avviati?" }

$java = $null
if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) { $java = Join-Path $env:JAVA_HOME 'bin\java.exe' }
else { $c = Get-Command java -ErrorAction SilentlyContinue; if ($c) { $java = $c.Source } }
if (-not $java) { throw 'Java non trovato: imposta JAVA_HOME o aggiungi java al PATH' }

$scalaTesto = $Scala.ToString([System.Globalization.CultureInfo]::InvariantCulture)
$argomenti = @('-jar', "`"$jar`"",
    "--server.port=$Porta",
    '--spring.datasource.url=jdbc:mysql://localhost:3310/retail_analytics_lab?rewriteBatchedStatements=true',
    '--retail.import.dir=../dati/lab/csv',
    '--retail.generator.enabled=true',
    "--retail.generator.end-date=$FineStorico",
    "--retail.generator.scale=$scalaTesto",
    '--retail.forecast.dopo-import=false',
    '--retail.forecast.meteo-attivo=false',
    "--logging.file.name=`"$log`"")

Write-Host "Avvio del laboratorio: database retail_analytics_lab, porta $Porta, storico fino al $FineStorico, scala $scalaTesto"
Write-Host "Al primo avvio il generatore crea lo storico: puo' richiedere diversi minuti. Log: $log"
$processo = Start-Process -FilePath $java -ArgumentList $argomenti -WorkingDirectory $progetto -WindowStyle Hidden -PassThru
Write-Host "PID $($processo.Id)"

$scadenza = (Get-Date).AddMinutes($AttesaMinuti)
$ultimoMessaggio = Get-Date
while ((Get-Date) -lt $scadenza) {
    Start-Sleep -Seconds 10
    if ($processo.HasExited) { throw "Il processo java si e' chiuso con codice $($processo.ExitCode): vedi $log" }
    try {
        $salute = Invoke-RestMethod "http://localhost:$Porta/actuator/health" -TimeoutSec 5
        if ($salute.status -eq 'UP') {
            Write-Host "Laboratorio pronto su http://localhost:$Porta"
            return
        }
    } catch { }
    if (((Get-Date) - $ultimoMessaggio).TotalSeconds -ge 60) {
        $ultimoMessaggio = Get-Date
        $riga = if (Test-Path $log) { (Get-Content $log -Tail 1) } else { '' }
        Write-Host ("  ancora in avvio ({0:HH:mm:ss}): {1}" -f (Get-Date), $riga.Substring(0, [Math]::Min(110, $riga.Length)))
    }
}
Write-Host "Non pronto entro $AttesaMinuti minuti: l'applicazione resta in esecuzione, controlla $log (non riavviare mentre genera)."
