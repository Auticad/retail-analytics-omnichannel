package io.github.auticad.retail.assistant;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import io.github.auticad.retail.dto.AnomalyReport;
import io.github.auticad.retail.dto.DateRange;
import io.github.auticad.retail.dto.ForecastReport;
import io.github.auticad.retail.dto.ForecastRow;
import io.github.auticad.retail.forecast.ForecastService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * Fase 13-C1: previsioni e scostamenti per l'assistente, in sola lettura. Leggono lo stesso {@link ForecastService}
 * delle API /api/v1/kpi/forecast e /api/v1/kpi/anomalies: le cifre dette dal modello sono quelle dell'API. Le somme
 * per giorno le fa il codice (il modello non calcola numeri nuovi). Come gli altri strumenti registrano il nome
 * nell'elenco di {@link KpiTools}.
 *
 * <p>Negozi fisici: previsione e consuntivo sommati sui negozi. WEB01: solo vendite e solo se la previsione online
 * è attiva ({@code retail.forecast.canale-online}), sempre con il riferimento stagionale.
 */
public class PrevisioniTools {

    static final int MAX_GIORNI = 60;
    static final int MAX_SCOSTAMENTI = 15;
    static final String ONLINE = "WEB01";

    private final ForecastService forecast;
    private final KpiTools kpi;

    public PrevisioniTools(ForecastService forecast, KpiTools kpi) {
        this.forecast = forecast;
        this.kpi = kpi;
    }

    /**
     * Un giorno previsto.
     *
     * @param origine "riferimento", "modello" oppure "misto" (alcuni negozi dal modello, altri dal riferimento)
     */
    public record GiornoPrevisto(LocalDate data, BigDecimal previsto, String origine, BigDecimal consuntivo,
                                 BigDecimal scostamento, BigDecimal scostamentoPercentuale) {
    }

    /** @param ambito "negozi fisici (somma)", "online WEB01" oppure il codice del negozio */
    public record Previsioni(String misura, String ambito, LocalDate dal, LocalDate al,
                             LocalDate ultimoGiornoCompleto, String nota, List<GiornoPrevisto> giorni) {
    }

    public record Scostamento(String negozio, String nomeNegozio, LocalDate data, String misura, BigDecimal previsto,
                              String origine, BigDecimal consuntivo, BigDecimal scostamento,
                              BigDecimal scostamentoPercentuale) {
    }

    /** @param mostrati i più lontani dal previsto, fino a {@value #MAX_SCOSTAMENTI} */
    public record Scostamenti(LocalDate dal, LocalDate al, String misura, int sogliaPercentuale, int righeConfrontate,
                              int righeOltreSoglia, String nota, List<Scostamento> mostrati) {
    }

    @Tool(description = "Previsto, consuntivo e scostamento per giorno, per le vendite (euro) o gli ingressi "
            + "(visitatori). Senza negozio: somma dei negozi fisici. Con negozio: quel negozio, oppure WEB01 per il "
            + "negozio online (solo vendite, previsione con il riferimento stagionale, disponibile solo se attiva). "
            + "Il consuntivo c'è solo per i giorni già completi. L'origine dice se il previsto viene dal modello o "
            + "dal riferimento stagionale. Vale anche per giorni futuri, fino a 28 giorni dopo l'ultimo completo.")
    public Previsioni previsioni(
            @ToolParam(description = "Primo giorno del periodo, formato yyyy-MM-dd") String dal,
            @ToolParam(description = "Ultimo giorno del periodo, incluso, formato yyyy-MM-dd; al massimo 60 giorni")
            String al,
            @ToolParam(description = "vendite oppure ingressi; se manca, vendite", required = false) String misura,
            @ToolParam(description = "Codice del negozio (per esempio MI01) oppure WEB01; se manca, tutti i negozi "
                    + "fisici sommati", required = false) String negozio) {
        kpi.registra("previsioni");
        DateRange periodo = periodoPrevisioni(dal, al);
        String chiave = misura(misura);
        String codice = negozio == null || negozio.isBlank() ? null : negozio.strip().toUpperCase(Locale.ROOT);
        boolean online = ONLINE.equals(codice);
        if (online && !"vendite".equals(chiave)) {
            throw new IllegalArgumentException("Per WEB01 la previsione esiste solo per le vendite");
        }
        ForecastReport report = forecast.report(periodo.from(), periodo.to(), chiave, codice, online);
        String ambito = online ? "online WEB01" : codice == null ? "negozi fisici (somma)" : "negozio " + codice;
        String nota = null;
        if (report.rows().isEmpty()) {
            nota = online
                    ? "Nessuna previsione per WEB01 in questo periodo: la previsione online è spenta oppure non è "
                            + "ancora stata calcolata"
                    : "Nessuna previsione in questo periodo" + (codice == null ? "" : " per " + codice);
        }
        LocalDate origine = report.lastRun() == null ? null : report.lastRun().originDate();
        return new Previsioni(chiave, ambito, periodo.from(), periodo.to(), origine, nota, giorni(report.rows()));
    }

    @Tool(description = "Giorni in cui il consuntivo si è allontanato dal previsto oltre una soglia percentuale, "
            + "con i più lontani in testa (al massimo 15), il numero dei giorni-negozio confrontati e di quelli oltre "
            + "soglia. Senza negozio: negozi fisici; con WEB01: il negozio online (solo vendite, se la previsione "
            + "online è attiva). Confronta solo giorni già completi.")
    public Scostamenti scostamenti(
            @ToolParam(description = "Primo giorno del periodo, formato yyyy-MM-dd") String dal,
            @ToolParam(description = "Ultimo giorno del periodo, incluso, formato yyyy-MM-dd; al massimo 60 giorni")
            String al,
            @ToolParam(description = "vendite oppure ingressi; se manca, vendite", required = false) String misura,
            @ToolParam(description = "Soglia in percentuale del previsto, da 1 a 1000; se manca, quella "
                    + "dell'applicazione", required = false) Integer soglia,
            @ToolParam(description = "WEB01 per il negozio online; se manca, i negozi fisici", required = false)
            String negozio) {
        kpi.registra("scostamenti");
        DateRange periodo = periodoPrevisioni(dal, al);
        String chiave = misura(misura);
        boolean online = negozio != null && ONLINE.equals(negozio.strip().toUpperCase(Locale.ROOT));
        if (online && !"vendite".equals(chiave)) {
            throw new IllegalArgumentException("Per WEB01 la previsione esiste solo per le vendite");
        }
        AnomalyReport fisici = forecast.anomalies(periodo.from(), periodo.to(), chiave, soglia);
        if (!online) {
            List<ForecastRow> ordinate = piuLontane(fisici.rows());
            return new Scostamenti(periodo.from(), periodo.to(), chiave, fisici.thresholdPercent(),
                    fisici.comparedRows(), fisici.rows().size(), null,
                    ordinate.stream().limit(MAX_SCOSTAMENTI).map(PrevisioniTools::scostamento).toList());
        }
        // WEB01: la soglia è quella già risolta dal servizio; si leggono le righe online e si filtrano qui
        int limite = fisici.thresholdPercent();
        List<ForecastRow> confrontate = forecast.report(periodo.from(), periodo.to(), chiave, ONLINE, true).rows()
                .stream().filter(r -> r.deviationPercent() != null).toList();
        List<ForecastRow> oltre = piuLontane(confrontate.stream()
                .filter(r -> r.deviationPercent().abs().compareTo(BigDecimal.valueOf(limite)) > 0).toList());
        String nota = confrontate.isEmpty()
                ? "Nessun giorno di WEB01 confrontabile in questo periodo: la previsione online è spenta oppure i "
                        + "giorni non sono ancora completi"
                : null;
        return new Scostamenti(periodo.from(), periodo.to(), chiave, limite, confrontate.size(), oltre.size(), nota,
                oltre.stream().limit(MAX_SCOSTAMENTI).map(PrevisioniTools::scostamento).toList());
    }

    /** Somma per giorno delle righe: il previsto di tutti i negozi, il consuntivo solo se c'è per tutti. */
    static List<GiornoPrevisto> giorni(List<ForecastRow> righe) {
        Map<LocalDate, List<ForecastRow>> perGiorno = righe.stream()
                .collect(Collectors.groupingBy(ForecastRow::date, LinkedHashMap::new, Collectors.toList()));
        return perGiorno.entrySet().stream().map(e -> {
            List<ForecastRow> del = e.getValue();
            BigDecimal previsto = del.stream().map(ForecastRow::forecast).reduce(BigDecimal.ZERO, BigDecimal::add);
            boolean completo = del.stream().allMatch(r -> r.actual() != null);
            BigDecimal consuntivo = completo
                    ? del.stream().map(ForecastRow::actual).reduce(BigDecimal.ZERO, BigDecimal::add) : null;
            BigDecimal scostamento = consuntivo == null ? null : consuntivo.subtract(previsto);
            return new GiornoPrevisto(e.getKey(), previsto, origine(del), consuntivo, scostamento,
                    percentuale(scostamento, previsto));
        }).toList();
    }

    static BigDecimal percentuale(BigDecimal scostamento, BigDecimal previsto) {
        if (scostamento == null || previsto.signum() <= 0) {
            return null;
        }
        return scostamento.multiply(BigDecimal.valueOf(100)).divide(previsto, 1, RoundingMode.HALF_UP);
    }

    private static String origine(List<ForecastRow> righe) {
        long dalModello = righe.stream().filter(r -> "modello".equals(r.forecastSource())).count();
        return dalModello == 0 ? "riferimento" : dalModello == righe.size() ? "modello" : "misto";
    }

    private static List<ForecastRow> piuLontane(List<ForecastRow> righe) {
        return righe.stream()
                .sorted(Comparator.comparing((ForecastRow r) -> r.deviationPercent().abs()).reversed()
                        .thenComparing(ForecastRow::date, Comparator.reverseOrder())
                        .thenComparing(ForecastRow::storeCode))
                .toList();
    }

    private static Scostamento scostamento(ForecastRow r) {
        return new Scostamento(r.storeCode(), r.storeName(), r.date(), r.measure(), r.forecast(), r.forecastSource(),
                r.actual(), r.deviation(), r.deviationPercent());
    }

    private static DateRange periodoPrevisioni(String dal, String al) {
        DateRange periodo = KpiTools.periodo(dal, al);
        long giorni = ChronoUnit.DAYS.between(periodo.from(), periodo.to()) + 1;
        if (giorni > MAX_GIORNI) {
            throw new IllegalArgumentException("Periodo di " + giorni + " giorni: per le previsioni il massimo è "
                    + MAX_GIORNI + ". Dividi la domanda in periodi più brevi.");
        }
        return periodo;
    }

    private static String misura(String valore) {
        String pulita = valore == null || valore.isBlank() ? "vendite" : valore.strip().toLowerCase(Locale.ROOT);
        if (!pulita.equals("vendite") && !pulita.equals("ingressi")) {
            throw new IllegalArgumentException("Misura non valida: '" + valore + "'. Valori ammessi: vendite, ingressi");
        }
        return pulita;
    }
}
