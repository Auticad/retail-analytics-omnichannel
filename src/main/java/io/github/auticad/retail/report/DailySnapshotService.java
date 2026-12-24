package io.github.auticad.retail.report;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import io.github.auticad.retail.assistant.AssistantProperties;
import io.github.auticad.retail.assistant.DailyFactsService;
import io.github.auticad.retail.dto.DateRange;
import io.github.auticad.retail.dto.MonthlySales;
import io.github.auticad.retail.service.BadRequestException;
import io.github.auticad.retail.service.KpiService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fase 10-bis: raccoglie i dati della sintesi di un giorno e li disegna in PNG. Nessuna chiamata al modello:
 * solo i servizi KPI, quindi l'immagine è gratuita, ripetibile e con gli stessi numeri delle API.
 */
@Service
@Transactional(readOnly = true)
public class DailySnapshotService {

    /** Il PNG con il giorno a cui si riferisce, che serve al nome del file. */
    public record Immagine(LocalDate giorno, byte[] png) {
    }

    private static final BigDecimal CENTO = BigDecimal.valueOf(100);

    private final DailyFactsService facts;
    private final KpiService kpi;
    private final AssistantProperties properties;
    private final Clock clock;

    public DailySnapshotService(DailyFactsService facts, KpiService kpi, AssistantProperties properties, Clock clock) {
        this.facts = facts;
        this.kpi = kpi;
        this.properties = properties;
        this.clock = clock;
    }

    public Immagine immagine(LocalDate richiesto) {
        DailySnapshot dati = dati(richiesto);
        return new Immagine(dati.giorno(), SnapshotRenderer.png(dati));
    }

    /** Stesse regole del commento del giorno: un giorno concluso, al massimo summary-max-age-days giorni fa. */
    public DailySnapshot dati(LocalDate richiesto) {
        LocalDate giorno = giornoConcluso(richiesto, LocalDate.now(clock), properties.summaryMaxAgeDays());

        List<MonthlySales> mesi = kpi.monthly(new DateRange(giorno.withDayOfYear(1), giorno));
        return new DailySnapshot(
                giorno,
                facts.fatti(giorno),
                mesi,
                obiettivoDelMese(mesi, giorno),
                kpi.byDistrict(new DateRange(giorno, giorno)),
                LocalDateTime.now(clock));
    }

    /** Il giorno chiesto, o ieri: concluso e non più vecchio di {@code massimo} giorni. Vale anche per il blocco serale. */
    static LocalDate giornoConcluso(LocalDate richiesto, LocalDate oggi, int massimo) {
        LocalDate giorno = richiesto != null ? richiesto : oggi.minusDays(1);
        if (!giorno.isBefore(oggi)) {
            throw new BadRequestException("La sintesi si chiede per un giorno concluso: al più tardi ieri, "
                    + oggi.minusDays(1));
        }
        if (giorno.isBefore(oggi.minusDays(massimo))) {
            throw new BadRequestException("La sintesi si chiede al massimo per gli ultimi " + massimo + " giorni");
        }
        return giorno;
    }

    /** Mese del giorno (etichetta yyyy-MM): fatturato fino al giorno rispetto all'obiettivo dell'intero mese. */
    static BigDecimal obiettivoDelMese(List<MonthlySales> mesi, LocalDate giorno) {
        String mese = giorno.toString().substring(0, 7);
        return mesi.stream()
                .filter(m -> mese.equals(m.month()))
                .filter(m -> m.target() != null && m.target().signum() > 0 && m.revenue() != null)
                .map(m -> m.revenue().multiply(CENTO).divide(m.target(), 1, RoundingMode.HALF_UP))
                .findFirst()
                .orElse(null);
    }
}
