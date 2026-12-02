package io.github.auticad.retail.assistant;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

import io.github.auticad.retail.repository.CanaleOnlineRepository.Raggruppamento;
import io.github.auticad.retail.service.CanaleOnlineService;
import io.github.auticad.retail.service.CanaleOnlineService.ClientiOnline;
import io.github.auticad.retail.service.CanaleOnlineService.FunnelOnline;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * Fase 11-ter: strumenti della modalità Esteso sul canale online di riferimento TheLook, in sola lettura.
 * Come AssortimentoTools registrano il nome nell'elenco di {@link KpiTools}. La modalità KPI non li riceve.
 */
public class CanaleOnlineTools {

    private final CanaleOnlineService canale;
    private final KpiTools kpi;

    public CanaleOnlineTools(CanaleOnlineService canale, KpiTools kpi) {
        this.canale = canale;
        this.kpi = kpi;
    }

    @Tool(description = "Canale online di riferimento TheLook, separato dalla catena: sessioni per fonte di "
            + "traffico (Email, Adwords, Facebook, YouTube, Organic) e quante arrivano a prodotto, carrello e "
            + "acquisto, con i tassi di conversione. Dati dal 01/12/2025 al 30/11/2026.")
    public FunnelOnline funnelOnline(
            @ToolParam(description = "Primo giorno del periodo, formato yyyy-MM-dd") String dal,
            @ToolParam(description = "Ultimo giorno del periodo, incluso, formato yyyy-MM-dd") String al) {
        kpi.registra("funnelOnline");
        return canale.funnel(KpiTools.periodo(dal, al));
    }

    @Tool(description = "Canale online di riferimento TheLook, separato dalla catena: pezzi, ricavo, prezzo medio, "
            + "resi e annullamenti per gruppo di clienti o di prodotti, con i tassi. Dati dal 01/12/2025 al "
            + "30/11/2026.")
    public ClientiOnline clientiOnline(
            @ToolParam(description = "Primo giorno del periodo, formato yyyy-MM-dd") String dal,
            @ToolParam(description = "Ultimo giorno del periodo, incluso, formato yyyy-MM-dd") String al,
            @ToolParam(description = "Raggruppamento: CATEGORIA, REPARTO (uomo o donna), ETA (fasce), GENERE, PAESE "
                    + "o FONTE (fonte di traffico con cui il cliente si è registrato)") String per) {
        kpi.registra("clientiOnline");
        return canale.clienti(KpiTools.periodo(dal, al), raggruppamento(per));
    }

    static Raggruppamento raggruppamento(String valore) {
        String pulito = valore == null ? "" : valore.strip().toUpperCase(Locale.ROOT).replace("À", "A");
        try {
            return Raggruppamento.valueOf(pulito);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Raggruppamento non valido: '" + valore + "'. Valori ammessi: "
                    + Arrays.stream(Raggruppamento.values()).map(Enum::name).collect(Collectors.joining(", ")), e);
        }
    }
}
