package io.github.auticad.retail.assistant;

import java.time.LocalDate;

import io.github.auticad.retail.dto.AzioneAssortimento;
import io.github.auticad.retail.dto.ReportProposte;
import io.github.auticad.retail.service.ProposteAssortimentoService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * Fase 12-bis: strumento della modalità Esteso con le proposte di riassortimento e di sconto, in sola lettura.
 * Come {@link AssortimentoTools} registra il nome nell'elenco di {@link KpiTools}. La modalità KPI non lo riceve.
 */
public class ProposteAssortimentoTools {

    private final ProposteAssortimentoService proposte;
    private final KpiTools kpi;
    private final LocalDate oggi;

    public ProposteAssortimentoTools(ProposteAssortimentoService proposte, KpiTools kpi, LocalDate oggi) {
        this.proposte = proposte;
        this.kpi = kpi;
        this.oggi = oggi;
    }

    @Tool(description = "Proposte di riassortimento (varianti da riordinare, con quantità) e di sconto (articoli "
            + "stagionali lenti, con percentuale, prezzo e margine), calcolate sull'ultima rilevazione delle "
            + "giacenze. Segue il calendario delle stagioni PE e AI: stagione piena (sconto standard e riordino), "
            + "pre-saldi (promozioni vietate: gli sconti sono programmati dal primo giorno dei saldi, il riordino "
            + "vale fino al giorno prima), saldi (sconti a scalare, nessun riordino) e outlet (nessuna proposta); il "
            + "continuativo solo per il riassortimento. Restituisce anche il calendario alla data, i totali, i casi "
            + "esclusi (merce che arriverebbe a prezzo pieno finito, riordini sospesi, sconti senza margine) e le "
            + "regole usate. In più, per pre-saldi, saldi e outlet: il bilancio del margine medio di stagione per "
            + "negozio (vendite realizzate più residuo ai prezzi proposti, ipotesi ottimistica; dopo il primo mese di "
            + "saldi gli sconti si riducono per non farlo scendere sotto la soglia), l'analisi del residuo che va "
            + "all'outlet allo sconto medio (pezzi, quota dello stock, capitale al costo, ricavo atteso, utile o "
            + "perdita, effetto sul margine) e il confronto per articolo fra liquidazione al 70% nell'ultima "
            + "settimana e outlet al 50%: la scelta è dell'utente, citane i limiti (nessun effetto sconto sulle "
            + "vendite, nessun costo di magazzino o del capitale). Tempo di consegna, margine minimo, sconto outlet "
            + "e date dei saldi sono ipotesi, non dati dei fornitori né decreti regionali; per le date future i dati "
            + "sono quelli dell'ultima rilevazione reale.")
    public ReportProposte proposteAssortimento(
            @ToolParam(description = "Codice del negozio (per esempio MI01, WEB01 per l'online); se manca, tutta "
                    + "la rete", required = false) String negozio,
            @ToolParam(description = "Nome della categoria (per esempio Running, Outdoor); se manca, tutte",
                    required = false) String categoria,
            @ToolParam(description = "RIASSORTIMENTO oppure SCONTO per un solo elenco; se manca, entrambi",
                    required = false) String azione,
            @ToolParam(description = "Data di valutazione yyyy-MM-dd: decide la fase di ogni stagione e la giacenza "
                    + "usata; se manca, oggi", required = false) String data) {
        kpi.registra("proposteAssortimento");
        LocalDate giorno = data == null || data.isBlank() ? oggi : KpiTools.periodo(data, data).to();
        return proposte.proposte(giorno, vuotoANull(negozio), vuotoANull(categoria), azione(azione), null);
    }

    private static String vuotoANull(String valore) {
        return valore == null || valore.isBlank() ? null : valore.strip();
    }

    private static AzioneAssortimento azione(String valore) {
        if (valore == null || valore.isBlank()) {
            return null;
        }
        try {
            return AzioneAssortimento.valueOf(valore.strip().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Azione sconosciuta: '" + valore + "'. Valori: RIASSORTIMENTO, SCONTO.");
        }
    }
}
