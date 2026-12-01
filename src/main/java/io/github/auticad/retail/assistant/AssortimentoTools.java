package io.github.auticad.retail.assistant;

import java.time.LocalDate;
import java.util.Locale;

import io.github.auticad.retail.dto.SalesChannel;
import io.github.auticad.retail.service.AssortimentoService;
import io.github.auticad.retail.service.AssortimentoService.ReportGiacenze;
import io.github.auticad.retail.service.AssortimentoService.ReportResi;
import io.github.auticad.retail.service.AssortimentoService.VenditePerTaglia;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * Fase 11-bis: strumenti aggiuntivi della modalità Esteso, in sola lettura: vendite per taglia, giacenze e resi.
 * Registrano il proprio nome nell'elenco degli strumenti usati di {@link KpiTools}, così la pagina mostra un
 * solo elenco nell'ordine delle chiamate. La modalità KPI non li riceve.
 */
public class AssortimentoTools {

    private final AssortimentoService assortimento;
    private final KpiTools kpi;
    private final LocalDate oggi;

    public AssortimentoTools(AssortimentoService assortimento, KpiTools kpi, LocalDate oggi) {
        this.assortimento = assortimento;
        this.kpi = kpi;
        this.oggi = oggi;
    }

    @Tool(description = "Pezzi e fatturato per taglia nel periodo, per categoria, con la quota di ogni taglia sui "
            + "pezzi della categoria. Filtri facoltativi: negozio e categoria.")
    public VenditePerTaglia taglie(
            @ToolParam(description = "Primo giorno del periodo, formato yyyy-MM-dd") String dal,
            @ToolParam(description = "Ultimo giorno del periodo, incluso, formato yyyy-MM-dd") String al,
            @ToolParam(description = "Codice del negozio (per esempio MI01, WEB01 per l'online); se manca, tutta la rete",
                    required = false) String negozio,
            @ToolParam(description = "Nome della categoria (per esempio Running, Outdoor); se manca, tutte",
                    required = false) String categoria) {
        kpi.registra("taglie");
        return assortimento.venditePerTaglia(KpiTools.periodo(dal, al), testo(negozio, true), testo(categoria, false));
    }

    @Tool(description = "Giacenze dell'ultima rilevazione settimanale (il lunedì): giacenza, venduto delle ultime "
            + "4 settimane, settimane di copertura, varianti in rottura e in eccesso; per categoria, oppure per "
            + "taglia se indichi la categoria. Elenca anche le rotture più vendute e le eccedenze maggiori, con "
            + "negozio, articolo, taglia e colore.")
    public ReportGiacenze giacenze(
            @ToolParam(description = "Codice del negozio (per esempio MI01, WEB01); se manca, tutta la rete",
                    required = false) String negozio,
            @ToolParam(description = "Nome della categoria; se indicata, il dettaglio è per taglia",
                    required = false) String categoria,
            @ToolParam(description = "Data di riferimento yyyy-MM-dd: si usa l'ultima rilevazione fino a quel giorno; "
                    + "se manca, la più recente", required = false) String al) {
        kpi.registra("giacenze");
        LocalDate riferimento = al == null || al.isBlank() ? oggi : KpiTools.periodo(al, al).to();
        return assortimento.giacenze(riferimento, testo(negozio, true), testo(categoria, false));
    }

    @Tool(description = "Resi nel periodo: pezzi venduti e resi, tasso di reso e importo, per canale, categoria e "
            + "taglia; quota per motivo (TAGLIA, DIFETTO, RIPENSAMENTO); articoli con il tasso di reso più alto.")
    public ReportResi resi(
            @ToolParam(description = "Primo giorno del periodo, formato yyyy-MM-dd") String dal,
            @ToolParam(description = "Ultimo giorno del periodo, incluso, formato yyyy-MM-dd") String al,
            @ToolParam(description = "STORE per i negozi fisici, ONLINE per il negozio online; se manca, tutti",
                    required = false) String canale) {
        kpi.registra("resi");
        return assortimento.resi(KpiTools.periodo(dal, al), KpiTools.canale(canale));
    }

    /** Toglie gli spazi; vuoto = nessun filtro. I codici dei negozi sono in maiuscolo. */
    private static String testo(String valore, boolean maiuscolo) {
        if (valore == null || valore.isBlank()) {
            return null;
        }
        String pulito = valore.strip();
        return maiuscolo ? pulito.toUpperCase(Locale.ROOT) : pulito;
    }
}
