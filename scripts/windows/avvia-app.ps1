<#
.SYNOPSIS
  Fase 9: avvia retail-analytics in background per il ciclo serale.

.DESCRIPTION
  - Se la porta 8081 e' gia' occupata non fa nulla (applicazione gia' avviata).
  - Attende che MySQL risponda davvero sulla porta 3310 (non basta la porta aperta) e per tre volte di fila:
    all'accesso a Windows Docker Desktop impiega qualche minuto e la connessione puo' cadere durante l'avvio.
  - Se java si chiude ritenta, fino a 4 volte, entro 18 minuti (l'operazione pianificata si ferma a 20).
  - Copia il JAR da target\ a ..\esecuzione\: cosi' "mvnw verify" puo' riscrivere target\ anche con l'applicazione
    avviata (su Windows un file in uso non si sostituisce).
  - Avvia java dalla radice del progetto: config\local-secrets.properties e ..\dati\csv si trovano come in sviluppo.
  - Scrive due log in ..\esecuzione\logs: avvio.log (questo script) e retail-analytics.log (l'applicazione).
  Compatibile con Windows PowerShell 5.1, che e' quello usato dall'operazione pianificata.
#>
param(
    [int] $AttesaMySqlMinuti = 10,
    [int] $AttesaTotaleMinuti = 18,
    [string] $ContainerMySql = 'mysql_9',
    [int] $PortaApp = 8081,
    [int] $PortaMySql = 3310
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'avvio-funzioni.ps1')
$progetto = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)      # scripts\windows -> radice del progetto
$esecuzione = Join-Path (Split-Path -Parent $progetto) 'esecuzione'    # accanto al progetto, fuori da Git
$cartellaLog = Join-Path $esecuzione 'logs'
New-Item -ItemType Directory -Force -Path $cartellaLog | Out-Null
$logAvvio = Join-Path $cartellaLog 'avvio.log'

function Scrivi([string] $messaggio) {
    $riga = "$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss') $messaggio"
    Add-Content -Path $logAvvio -Value $riga -Encoding UTF8
    Write-Host $riga
}

function PortaAperta([int] $porta) {
    $client = New-Object Net.Sockets.TcpClient
    try {
        $client.Connect('127.0.0.1', $porta)
        return $true
    } catch {
        return $false
    } finally {
        $client.Dispose()
    }
}

if (PortaAperta $PortaApp) {
    Scrivi "Porta $PortaApp gia' in uso: applicazione gia' avviata, nessuna azione."
    exit 0
}

# 1. JAR: l'ultimo costruito in target\, copiato in esecuzione\
$jar = Join-Path $esecuzione 'retail-analytics.jar'
$cartellaTarget = Join-Path $progetto 'target'
$costruito = $null
if (Test-Path $cartellaTarget) {
    $costruito = Get-ChildItem $cartellaTarget -File |
        Where-Object { $_.Extension -eq '.jar' -and $_.Name -like 'retail-analytics-*' } |
        Sort-Object LastWriteTime -Descending |
        Select-Object -First 1
}
if ($costruito) {
    Copy-Item $costruito.FullName $jar -Force
    Scrivi "JAR copiato: $($costruito.Name) del $($costruito.LastWriteTime.ToString('yyyy-MM-dd HH:mm'))"
} elseif (-not (Test-Path $jar)) {
    Scrivi "Nessun JAR in target\ ne' in esecuzione\: esegui prima .\mvnw.cmd -DskipTests package"
    exit 1
}

# 2. Java: JAVA_HOME se impostata, altrimenti quello nel PATH
$java = $null
if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) {
    $java = Join-Path $env:JAVA_HOME 'bin\java.exe'
} else {
    $comando = Get-Command java -ErrorAction SilentlyContinue
    if ($comando) { $java = $comando.Source }
}
if (-not $java) {
    Scrivi "Java non trovato: imposta JAVA_HOME o aggiungi java al PATH"
    exit 1
}

# 3. Avvio: stesse impostazioni del README (sezione "JAR unico"), con attesa di MySQL e nuovi tentativi
$env:PAYMENT_RETURN_URL = "http://localhost:$PortaApp/app/shop/esito"
$logApp = Join-Path $cartellaLog 'retail-analytics.log'
$argomenti = @('-jar', "`"$jar`"", "--logging.file.name=`"$logApp`"")
$termine = (Get-Date).AddMinutes($AttesaTotaleMinuti)

$esito = Invoke-AvvioConTentativi -Scadenza $termine `
    -AttendiDb {
        $limite = (Get-Date).AddMinutes($AttesaMySqlMinuti)
        if ($limite -gt $termine) { $limite = $termine }
        Wait-Stabile -Scadenza $limite -Controllo { Test-RispostaMySql -Porta $PortaMySql }
    } `
    -Avvia { Start-Process -FilePath $java -ArgumentList $argomenti -WorkingDirectory $progetto -WindowStyle Hidden -PassThru } `
    -Pronta {
        try {
            (Invoke-RestMethod "http://localhost:$PortaApp/actuator/health" -TimeoutSec 5).status -eq 'UP'
        } catch {
            $false
        }
    } `
    -Annota { param($messaggio) Scrivi $messaggio } `
    -Diagnosi { Get-StatoContainer $ContainerMySql }

switch ($esito) {
    'pronta' {
        Scrivi "Applicazione pronta su http://localhost:$PortaApp"
        exit 0
    }
    'mysql' {
        Scrivi "MySQL non risponde sulla porta ${PortaMySql}: avvio annullato. Docker Desktop e' avviato?"
        Scrivi (Get-StatoContainer $ContainerMySql)
    }
    'lenta' {
        Scrivi "L'applicazione non ha risposto entro $AttesaTotaleMinuti minuti: il processo resta attivo, dettagli in $logApp"
    }
    default {
        Scrivi "Avvio non riuscito dopo i tentativi previsti: dettagli in $logApp"
    }
}
exit 1
