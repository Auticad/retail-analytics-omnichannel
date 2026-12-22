package io.github.auticad.retail.assistant;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import io.github.auticad.retail.assistant.IstatCommercio.IndiceVendite;
import io.github.auticad.retail.assistant.MeteoEsterno.Meteo;
import io.github.auticad.retail.assistant.SaldiRegola.InizioSaldi;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * Fase 15: gli strumenti con fonti esterne della modalità WEB. Come {@link KpiTools} non è un bean: se ne crea uno
 * per domanda, così tiene il conto degli strumenti esterni usati (tetto per domanda) e delle fonti consultate, che
 * servono al piè di pagina e al registro d'uso. Il modello passa solo il nome di una località, un numero di giorni,
 * un anno o un settore di un elenco chiuso: gli indirizzi li compone il codice, e nessun dato della catena può finire
 * in una richiesta esterna. Fase 15-bis: in più l'indice Istat delle vendite al dettaglio.
 */
public class FontiEsterneTools {

    static final String FONTE_SALDI = "regola interna (nessun sito esterno)";

    private final KpiTools base;
    private final MeteoEsterno meteo;
    private final IstatCommercio istat;
    private final FontiEsterneProperties properties;
    private final LocalDate oggi;
    private final Set<String> fonti = Collections.synchronizedSet(new LinkedHashSet<>());
    private int usi;

    public FontiEsterneTools(KpiTools base, MeteoEsterno meteo, IstatCommercio istat,
                             FontiEsterneProperties properties, LocalDate oggi) {
        this.base = base;
        this.meteo = meteo;
        this.istat = istat;
        this.properties = properties;
        this.oggi = oggi;
    }

    @Tool(description = "Meteo previsto per una località qualunque, anche non legata ai negozi: temperatura minima e "
            + "massima, pioggia e condizioni per ciascun giorno, da oggi in avanti, fino a 7 giorni. Passa solo il "
            + "nome della città e il numero di giorni. Oltre 7 giorni non è disponibile.")
    public Meteo meteo(
            @ToolParam(description = "Nome della città, per esempio Mantova") String citta,
            @ToolParam(description = "Quanti giorni di previsione, da 1 a 7 (1 = solo oggi); se manca, 1",
                    required = false) Integer giorni) {
        riservaUso();
        Meteo risultato = meteo.cerca(citta, giorni);
        base.registra("meteo");
        fonti.add(MeteoEsterno.FONTE);
        return risultato;
    }

    @Tool(description = "Data di inizio dei saldi invernali ed estivi. È una data indicativa calcolata con una regola "
            + "generale, non ufficiale: dillo sempre e invita a controllare i siti ufficiali. Senza anno restituisce "
            + "il prossimo inizio dei saldi.")
    public List<InizioSaldi> inizioSaldi(
            @ToolParam(description = "Anno, per esempio 2027; se manca, il prossimo inizio dei saldi da oggi",
                    required = false) Integer anno) {
        riservaUso();
        List<InizioSaldi> risultato;
        if (anno == null) {
            risultato = List.of(SaldiRegola.prossimi(oggi));
        } else if (anno < 2000 || anno > 2100) {
            throw new IllegalArgumentException("Anno non valido: scrivi un anno tra 2000 e 2100");
        } else {
            risultato = List.of(SaldiRegola.invernali(anno), SaldiRegola.estivi(anno));
        }
        base.registra("inizioSaldi");
        fonti.add(FONTE_SALDI);
        return risultato;
    }

    @Tool(description = "Andamento del mercato italiano secondo l'Istat: indice del valore delle vendite del "
            + "commercio al dettaglio (numero indice nazionale, base 2021 = 100, dati grezzi) per gli ultimi 3 mesi "
            + "pubblicati, ciascuno con la variazione percentuale sullo stesso mese dell'anno prima, già calcolata. "
            + "Settori disponibili: abbigliamento, calzature, non alimentare, totale. Non sono euro e non sono dati "
            + "della catena; l'ultimo mese disponibile è indicato nel risultato ed è di alcune settimane fa.")
    public IndiceVendite indiceVenditeIstat(
            @ToolParam(description = "Settore: abbigliamento, calzature, non alimentare oppure totale; se manca, "
                    + "totale", required = false) String settore) {
        riservaUso();
        IndiceVendite risultato = istat.cerca(settore);
        base.registra("indiceVenditeIstat");
        fonti.add(IstatCommercio.FONTE);
        return risultato;
    }

    /** Conta l'uso prima di partire: oltre il tetto per domanda lo strumento rifiuta, senza traffico esterno. */
    private synchronized void riservaUso() {
        if (usi >= properties.maxStrumentiPerDomanda()) {
            throw new IllegalArgumentException("Limite di " + properties.maxStrumentiPerDomanda()
                    + " strumenti esterni per domanda raggiunto: rispondi con ciò che hai già");
        }
        usi++;
    }

    /** Le fonti consultate per questa domanda, nell'ordine d'uso (per il registro). */
    public List<String> fonti() {
        synchronized (fonti) {
            return new ArrayList<>(fonti);
        }
    }

    /**
     * Piè di pagina scritto dal codice, non dal modello: fonti in testo semplice (l'indirizzo si copia e si incolla
     * nel browser, nessun collegamento cliccabile), data della consultazione e attribuzione richiesta da Open-Meteo e Istat.
     * Vuoto se la risposta non ha usato nessuno strumento esterno.
     */
    public String pieDiPagina() {
        List<String> usate = fonti();
        if (usate.isEmpty()) {
            return "";
        }
        StringBuilder testo = new StringBuilder("\n\n---\n**Fonti** (testo da copiare nel browser, non sono link): ");
        List<String> voci = new ArrayList<>();
        if (usate.contains(MeteoEsterno.FONTE)) {
            voci.add(MeteoEsterno.FONTE + ", consultata il " + Numeri.data(oggi) + ". " + MeteoEsterno.LICENZA);
        }
        if (usate.contains(IstatCommercio.FONTE)) {
            voci.add(IstatCommercio.FONTE + ", consultata il " + Numeri.data(oggi) + ". " + IstatCommercio.LICENZA);
        }
        if (usate.contains(FONTE_SALDI)) {
            voci.add("date dei saldi con " + FONTE_SALDI + ": non ufficiali, controlla i siti ufficiali");
        }
        return testo.append(String.join("; ", voci)).append('.').toString();
    }
}
