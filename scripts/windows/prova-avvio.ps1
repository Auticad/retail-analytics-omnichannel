<#
.SYNOPSIS
  Fase 16: prova le funzioni di avvio con un server e un processo finti. Non tocca MySQL, Docker o l'applicazione.
#>
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'avvio-funzioni.ps1')

$script:prove = 0
$script:fallite = 0
function Verifica([string] $nome, $atteso, $ottenuto) {
    $script:prove++
    if ("$atteso" -eq "$ottenuto") {
        Write-Host "OK      $nome"
    } else {
        Write-Host "ERRORE  $nome : atteso '$atteso', ottenuto '$ottenuto'"
        $script:fallite++
    }
}

# Server finto: accetta una connessione, invia i byte indicati, aspetta e chiude.
function Test-ConServerFinto([byte[]] $Dati, [int] $ChiudiDopoMs) {
    $ascolto = New-Object Net.Sockets.TcpListener([Net.IPAddress]::Loopback, 0)
    $ascolto.Start()
    $porta = $ascolto.LocalEndpoint.Port
    $server = [powershell]::Create()
    [void] $server.AddScript({
        param($ascolto, $dati, $attesaMs)
        $cliente = $ascolto.AcceptTcpClient()
        if ($dati.Length -gt 0) {
            $flusso = $cliente.GetStream()
            $flusso.Write($dati, 0, $dati.Length)
            $flusso.Flush()
        }
        Start-Sleep -Milliseconds $attesaMs
        $cliente.Close()
    }).AddArgument($ascolto).AddArgument($Dati).AddArgument($ChiudiDopoMs)
    $corsa = $server.BeginInvoke()
    try {
        return Test-RispostaMySql -Porta $porta -TimeoutMs 800
    } finally {
        [void] $server.EndInvoke($corsa)
        $server.Dispose()
        $ascolto.Stop()
    }
}

# --- risposta di MySQL
$libera = New-Object Net.Sockets.TcpListener([Net.IPAddress]::Loopback, 0)
$libera.Start()
$portaChiusa = $libera.LocalEndpoint.Port
$libera.Stop()
Verifica 'porta chiusa' $false (Test-RispostaMySql -Porta $portaChiusa)
Verifica 'porta che accetta e chiude' $false (Test-ConServerFinto ([byte[]] @()) 0)
Verifica 'porta che tace' $false (Test-ConServerFinto ([byte[]] @()) 2000)
Verifica 'saluto di MySQL' $true (Test-ConServerFinto ([byte[]] (74, 0, 0, 0, 10, 57, 46, 55)) 100)
Verifica 'errore di MySQL' $false (Test-ConServerFinto ([byte[]] (23, 0, 0, 0, 255, 0, 0)) 100)

# --- stabilita'
$sequenza = @($true, $true, $false, $true, $true, $true)
$conta = @{ n = 0 }
$esito = Wait-Stabile -Scadenza (Get-Date).AddMinutes(1) -PausaSecondi 0 -Controllo { $v = $sequenza[$conta.n]; $conta.n++; $v }
Verifica 'stabile dopo tre risposte di fila' 'True 6' "$esito $($conta.n)"
$esito = Wait-Stabile -Scadenza (Get-Date).AddSeconds(2) -PausaSecondi 1 -Controllo { $false }
Verifica 'mai stabile' $false $esito

# --- tentativi
function Test-Avvio([int] $UsciteIniziali, [bool] $Db = $true, [bool] $Risponde = $true, [int] $Secondi = 60) {
    $giro = @{ avvii = 0 }
    $esito = Invoke-AvvioConTentativi -Scadenza (Get-Date).AddSeconds($Secondi) -PausaControllo 0 -PausaTentativo 0 `
        -AttendiDb { $Db } -Pronta { $Risponde } -Annota { } `
        -Avvia { $giro.avvii++; [pscustomobject] @{ Id = $giro.avvii; HasExited = ($giro.avvii -le $UsciteIniziali); ExitCode = 1 } }
    return "$esito $($giro.avvii)"
}
Verifica 'pronta al primo tentativo' 'pronta 1' (Test-Avvio 0)
Verifica 'due uscite e poi pronta' 'pronta 3' (Test-Avvio 2)
Verifica 'esce sempre' 'uscito 4' (Test-Avvio 9)
Verifica 'viva ma non risponde' 'lenta 1' (Test-Avvio 0 -Risponde $false -Secondi 0)
Verifica 'database assente' 'mysql 0' (Test-Avvio 0 -Db $false)

Write-Host ''
Write-Host "Prove: $script:prove, fallite: $script:fallite"
if ($script:fallite -gt 0) { exit 1 }
exit 0
