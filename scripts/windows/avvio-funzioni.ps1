<#
.SYNOPSIS
  Fase 16: funzioni di avvio usate da avvia-app.ps1, separate per provarle con prova-avvio.ps1.
  Compatibili con Windows PowerShell 5.1.
#>

# Una porta aperta non basta: all'accesso a Windows la porta di Docker puo' accettare la connessione mentre MySQL
# non risponde ancora. Un server MySQL pronto invia per primo il pacchetto di saluto: 4 byte di intestazione e poi
# la versione del protocollo, 10. Non servono credenziali.
function Test-RispostaMySql {
    param([int] $Porta, [string] $Indirizzo = '127.0.0.1', [int] $TimeoutMs = 3000)
    $client = New-Object Net.Sockets.TcpClient
    try {
        $client.Connect($Indirizzo, $Porta)
        $flusso = $client.GetStream()
        $flusso.ReadTimeout = $TimeoutMs
        $inizio = New-Object byte[] 5
        $letti = 0
        while ($letti -lt 5) {
            $n = $flusso.Read($inizio, $letti, 5 - $letti)
            if ($n -le 0) { return $false }
            $letti += $n
        }
        return ($inizio[4] -eq 10)
    } catch {
        return $false
    } finally {
        $client.Dispose()
    }
}

# Vero quando il controllo riesce per N volte di fila: una sola risposta non dice che MySQL resti su.
function Wait-Stabile {
    param([scriptblock] $Controllo, [datetime] $Scadenza, [int] $Consecutivi = 3, [int] $PausaSecondi = 10)
    $diFila = 0
    while ($true) {
        if (& $Controllo) { $diFila++ } else { $diFila = 0 }
        if ($diFila -ge $Consecutivi) { return $true }
        if ((Get-Date) -ge $Scadenza) { return $false }
        Start-Sleep -Seconds $PausaSecondi
    }
}

# Avvia l'applicazione e ritenta se il processo si chiude. Restituisce:
# 'pronta', 'mysql' (database non disponibile), 'uscito' (tentativi esauriti) o 'lenta' (ancora viva alla scadenza).
function Invoke-AvvioConTentativi {
    param(
        [scriptblock] $AttendiDb,
        [scriptblock] $Avvia,
        [scriptblock] $Pronta,
        [scriptblock] $Annota,
        [scriptblock] $Diagnosi,
        [datetime] $Scadenza,
        [int] $Tentativi = 4,
        [int] $PausaControllo = 5,
        [int] $PausaTentativo = 15
    )
    for ($numero = 1; $numero -le $Tentativi; $numero++) {
        if (-not (& $AttendiDb)) { return 'mysql' }
        $processo = & $Avvia
        & $Annota "Applicazione avviata: PID $($processo.Id) (tentativo $numero di ${Tentativi})"
        while (-not $processo.HasExited) {
            if (& $Pronta) { return 'pronta' }
            if ((Get-Date) -ge $Scadenza) { return 'lenta' }
            Start-Sleep -Seconds $PausaControllo
        }
        & $Annota "Il processo java si e' chiuso con codice $($processo.ExitCode) (tentativo $numero di ${Tentativi})"
        if ($Diagnosi) { & $Annota "$(& $Diagnosi)" }
        if ((Get-Date) -ge $Scadenza) { break }
        if ($numero -lt $Tentativi) { Start-Sleep -Seconds $PausaTentativo }
    }
    return 'uscito'
}

# Stato del container, per capire dal log se MySQL si e' riavviato. Se Docker non risponde non blocca l'avvio.
function Get-StatoContainer {
    param([string] $Nome)
    try {
        $stato = & docker inspect $Nome --format '{{.State.Status}}, avviato {{.State.StartedAt}} UTC, riavvii {{.RestartCount}}' 2>$null
        if ($LASTEXITCODE -eq 0) { return "Container ${Nome}: $stato" }
    } catch {
        # docker assente o non ancora pronto
    }
    return "Stato del container ${Nome} non disponibile"
}
