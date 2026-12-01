package io.github.auticad.retail.assistant;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

import io.github.auticad.retail.dto.CategorySales;
import io.github.auticad.retail.dto.ChannelReport;
import io.github.auticad.retail.dto.DateRange;
import io.github.auticad.retail.dto.DistrictSales;
import io.github.auticad.retail.dto.FunnelReport;
import io.github.auticad.retail.dto.HourlyKpi;
import io.github.auticad.retail.dto.KpiSummary;
import io.github.auticad.retail.dto.MonthlySales;
import io.github.auticad.retail.dto.ProductRanking;
import io.github.auticad.retail.dto.SalesChannel;
import io.github.auticad.retail.dto.StorePerformance;
import io.github.auticad.retail.service.KpiService;
import io.github.auticad.retail.service.OmnichannelKpiService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * Fase 11: gli strumenti che il modello può chiamare. Sono gli stessi servizi delle API /api/v1/kpi,
 * in sola lettura: una cifra detta dall'assistente coincide per costruzione con quella dell'API dello
 * stesso periodo. Nessun metodo scrive, e nessun DTO restituito contiene dati dei clienti.
 *
 * <p>Non è un bean: se ne crea uno per domanda, così {@link #usati()} elenca gli strumenti chiamati
 * per quella domanda e la pagina React può mostrarli.
 */
public class KpiTools {

    /** Periodo massimo per chiamata: tiene piccole le risposte (e quindi i token pagati). */
    static final int MAX_GIORNI = 400;
    static final int MAX_PRODOTTI = 20;

    private final KpiService kpi;
    private final OmnichannelKpiService omnichannel;
    private final LocalDate oggi;
    private final List<String> usati = Collections.synchronizedList(new ArrayList<>());

    public KpiTools(KpiService kpi, OmnichannelKpiService omnichannel, LocalDate oggi) {
        this.kpi = kpi;
        this.omnichannel = omnichannel;
        this.oggi = oggi;
    }

    /** Risposta dello strumento calendario. */
    public record Calendario(LocalDate oggi, String giornoDellaSettimana, LocalDate ultimoGiornoConVendite) {
    }

    @Tool(description = "Data di oggi e ultimo giorno con vendite registrate. Chiamalo prima di interpretare "
            + "espressioni come ieri, questa settimana, il mese scorso, o quando l'utente non indica un periodo.")
    public Calendario calendario() {
        usati.add("calendario");
        LocalDate ultimo = kpi.resolveRange(null, null).to();
        return new Calendario(oggi, Numeri.giornoSettimana(oggi), ultimo);
    }

    @Tool(description = "Totali della rete nel periodo: fatturato, margine in euro e in percentuale, pezzi venduti, "
            + "righe di vendita e valore medio per riga.")
    public KpiSummary riepilogo(
            @ToolParam(description = "Primo giorno del periodo, formato yyyy-MM-dd") String dal,
            @ToolParam(description = "Ultimo giorno del periodo, incluso, formato yyyy-MM-dd") String al) {
        usati.add("riepilogo");
        return kpi.summary(periodo(dal, al));
    }

    @Tool(description = "Classifica dei negozi nel periodo, compreso il negozio online WEB01: fatturato, margine, "
            + "obiettivo mensile del periodo, percentuale di raggiungimento, fatturato al metro quadro.")
    public List<StorePerformance> negozi(
            @ToolParam(description = "Primo giorno del periodo, formato yyyy-MM-dd") String dal,
            @ToolParam(description = "Ultimo giorno del periodo, incluso, formato yyyy-MM-dd") String al) {
        usati.add("negozi");
        return kpi.storePerformance(periodo(dal, al));
    }

    @Tool(description = "Vendite per distretto nel periodo: fatturato, margine, numero di negozi, responsabile.")
    public List<DistrictSales> distretti(
            @ToolParam(description = "Primo giorno del periodo, formato yyyy-MM-dd") String dal,
            @ToolParam(description = "Ultimo giorno del periodo, incluso, formato yyyy-MM-dd") String al) {
        usati.add("distretti");
        return kpi.byDistrict(periodo(dal, al));
    }

    @Tool(description = "Vendite per categoria merceologica nel periodo: fatturato, margine, pezzi.")
    public List<CategorySales> categorie(
            @ToolParam(description = "Primo giorno del periodo, formato yyyy-MM-dd") String dal,
            @ToolParam(description = "Ultimo giorno del periodo, incluso, formato yyyy-MM-dd") String al) {
        usati.add("categorie");
        return kpi.byCategory(periodo(dal, al));
    }

    @Tool(description = "Prodotti con il fatturato più alto nel periodo, in ordine decrescente.")
    public List<ProductRanking> prodotti(
            @ToolParam(description = "Primo giorno del periodo, formato yyyy-MM-dd") String dal,
            @ToolParam(description = "Ultimo giorno del periodo, incluso, formato yyyy-MM-dd") String al,
            @ToolParam(description = "Quanti prodotti restituire, da 1 a 20; se manca, 10", required = false)
            Integer quanti) {
        usati.add("prodotti");
        int limite = quanti == null ? 10 : Math.clamp(quanti, 1, MAX_PRODOTTI);
        return kpi.topProducts(periodo(dal, al), limite);
    }

    @Tool(description = "Andamento mese per mese nel periodo: fatturato, margine, pezzi, obiettivo del mese.")
    public List<MonthlySales> mensile(
            @ToolParam(description = "Primo giorno del periodo, formato yyyy-MM-dd") String dal,
            @ToolParam(description = "Ultimo giorno del periodo, incluso, formato yyyy-MM-dd") String al) {
        usati.add("mensile");
        return kpi.monthly(periodo(dal, al));
    }

    @Tool(description = "Negozi fisici e online a confronto nel periodo: fatturato, scontrini, pezzi, visitatori "
            + "(ingressi in negozio, sessioni online), conversione, scontrino medio, UPT, prezzo medio, quota.")
    public ChannelReport canali(
            @ToolParam(description = "Primo giorno del periodo, formato yyyy-MM-dd") String dal,
            @ToolParam(description = "Ultimo giorno del periodo, incluso, formato yyyy-MM-dd") String al) {
        usati.add("canali");
        return omnichannel.channels(periodo(dal, al), null);
    }

    @Tool(description = "Funnel del negozio online nel periodo: sessioni, prodotti visti, carrelli, checkout, "
            + "pagamenti, ordini; conversione, abbandono del carrello, pagamenti non riusciti.")
    public FunnelReport funnel(
            @ToolParam(description = "Primo giorno del periodo, formato yyyy-MM-dd") String dal,
            @ToolParam(description = "Ultimo giorno del periodo, incluso, formato yyyy-MM-dd") String al) {
        usati.add("funnel");
        return omnichannel.funnel(periodo(dal, al));
    }

    @Tool(description = "Attività per ora del giorno (0-23) nel periodo: scontrini, fatturato, ingressi e "
            + "conversione in negozio.")
    public List<HourlyKpi> orario(
            @ToolParam(description = "Primo giorno del periodo, formato yyyy-MM-dd") String dal,
            @ToolParam(description = "Ultimo giorno del periodo, incluso, formato yyyy-MM-dd") String al,
            @ToolParam(description = "STORE per i negozi fisici, ONLINE per il negozio online; se manca, tutti",
                    required = false) String canale) {
        usati.add("orario");
        return omnichannel.hourly(periodo(dal, al), canale(canale));
    }

    /** Registra uno strumento chiamato; lo usano anche gli strumenti della modalità Esteso (AssortimentoTools). */
    void registra(String nome) {
        usati.add(nome);
    }

    /** Strumenti chiamati, nell'ordine e senza ripetizioni. */
    public List<String> usati() {
        synchronized (usati) {
            return List.copyOf(new LinkedHashSet<>(usati));
        }
    }

    /**
     * Controlla le date scritte dal modello. Un errore qui torna al modello come testo, che di solito
     * corregge la chiamata da solo (vedi la guida, sezione sugli strumenti).
     */
    static DateRange periodo(String dal, String al) {
        LocalDate inizio = data(dal, "dal");
        LocalDate fine = data(al, "al");
        DateRange range = new DateRange(inizio, fine); // scambia gli estremi se sono invertiti
        long giorni = ChronoUnit.DAYS.between(range.from(), range.to()) + 1;
        if (giorni > MAX_GIORNI) {
            throw new IllegalArgumentException("Periodo di " + giorni + " giorni: il massimo è " + MAX_GIORNI
                    + ". Dividi la domanda in periodi più brevi o usa lo strumento mensile.");
        }
        return range;
    }

    private static LocalDate data(String valore, String nome) {
        if (valore == null || valore.isBlank()) {
            throw new IllegalArgumentException("Manca il parametro " + nome + " (formato yyyy-MM-dd)");
        }
        try {
            return LocalDate.parse(valore.strip());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Data non valida in " + nome + ": '" + valore + "'. Usa yyyy-MM-dd");
        }
    }

    static SalesChannel canale(String valore) {
        if (valore == null || valore.isBlank()) {
            return null;
        }
        try {
            return SalesChannel.valueOf(valore.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Canale non valido: '" + valore + "'. Valori ammessi: STORE, ONLINE");
        }
    }
}
