package io.github.auticad.retail.assistant;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import io.github.auticad.retail.dto.CommentSource;
import io.github.auticad.retail.dto.DailySummaryResponse;
import io.github.auticad.retail.service.BadRequestException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Commento del giorno: il codice calcola i fatti, il modello scrive, il controllo dei numeri decide.
 *
 * <ol>
 *   <li>Fatti del giorno da {@link DailyFactsService} (poche query, gratuite).</li>
 *   <li>Se per quel giorno c'è già un commento con fatti identici, si restituisce quello: un secondo
 *       tentativo di n8n non paga una seconda chiamata. Se i fatti cambiano (file importato dopo), si riscrive.</li>
 *   <li>Altrimenti il modello scrive; {@link NumberGuard} verifica ogni numero.</li>
 *   <li>Qualunque problema produce il testo fisso con la nota del motivo: il messaggio di Telegram parte sempre.</li>
 * </ol>
 */
@Service
public class DailySummaryService {

    private static final Logger log = LoggerFactory.getLogger(DailySummaryService.class);

    /** Un commento più lungo non è più "3-5 frasi" e non entrerebbe come didascalia di una foto (fase 10-bis). */
    static final int MAX_CARATTERI = 900;

    private final DailyFactsService facts;
    private final CommentWriter writer;
    private final AiBudget budget;
    private final AssistantProperties properties;
    private final Clock clock;
    private final Map<LocalDate, DailySummaryResponse> cache = new ConcurrentHashMap<>();

    public DailySummaryService(DailyFactsService facts, CommentWriter writer, AiBudget budget,
                               AssistantProperties properties, Clock clock) {
        this.facts = facts;
        this.writer = writer;
        this.budget = budget;
        this.properties = properties;
        this.clock = clock;
    }

    /** @param richiesto giorno da commentare; null = ieri (fuso di Roma) */
    public DailySummaryResponse riepilogo(LocalDate richiesto) {
        LocalDate oggi = LocalDate.now(clock);
        LocalDate giorno = richiesto != null ? richiesto : oggi.minusDays(1);
        if (!giorno.isBefore(oggi)) {
            throw new BadRequestException("Il commento si chiede per un giorno concluso: al più tardi ieri, "
                    + oggi.minusDays(1));
        }
        if (giorno.isBefore(oggi.minusDays(properties.summaryMaxAgeDays()))) {
            throw new BadRequestException("Il commento si chiede al massimo per gli ultimi "
                    + properties.summaryMaxAgeDays() + " giorni");
        }

        DailyFacts fatti = facts.fatti(giorno);
        DailySummaryResponse precedente = cache.get(giorno);
        if (precedente != null && precedente.facts().equals(fatti)) {
            return precedente;
        }
        if (fatti.senzaVendite()) {
            // Non va in cache: i file del giorno possono ancora arrivare
            return new DailySummaryResponse(giorno, "Nessuna vendita registrata per " + Numeri.data(giorno)
                    + ": i file dei negozi potrebbero non essere ancora stati importati.",
                    CommentSource.TESTO_FISSO, "Nessuna vendita nel giorno: il modello non è stato chiamato", fatti);
        }

        DailySummaryResponse risposta;
        try {
            budget.consuma();
            risposta = valuta(fatti, normalizza(writer.scrivi(fatti)));
        } catch (AssistantUnavailableException e) {
            log.warn("Commento del {}: modello non disponibile ({}), uso il testo fisso", giorno, e.getMessage());
            // Non va in cache: un nuovo tentativo, quando il modello torna disponibile, può riuscire
            return testoFisso(fatti, e.getMessage());
        }
        cache.put(giorno, risposta);
        return risposta;
    }

    /** Decide se il testo del modello è accettabile. */
    private DailySummaryResponse valuta(DailyFacts fatti, String testo) {
        if (testo.isEmpty()) {
            return testoFisso(fatti, "Il modello ha restituito un testo vuoto");
        }
        if (testo.length() > MAX_CARATTERI) {
            return testoFisso(fatti, "Il testo del modello supera " + MAX_CARATTERI + " caratteri (" + testo.length() + ")");
        }
        List<String> estranei = NumberGuard.numeriNonPresenti(testo, fatti);
        if (!estranei.isEmpty()) {
            log.warn("Commento del {} scartato: numeri assenti dai fatti {}. Testo: {}", fatti.giorno(), estranei, testo);
            return testoFisso(fatti, "Il modello ha scritto numeri assenti dai dati (" + String.join(", ", estranei)
                    + "): uso il testo fisso");
        }
        return new DailySummaryResponse(fatti.giorno(), testo, CommentSource.AI, null, fatti);
    }

    static DailySummaryResponse testoFisso(DailyFacts fatti, String nota) {
        return new DailySummaryResponse(fatti.giorno(), testoFisso(fatti), CommentSource.TESTO_FISSO, nota, fatti);
    }

    /** Il commento di riserva: stesse informazioni, frasi fisse, numeri presi direttamente dai fatti. */
    static String testoFisso(DailyFacts f) {
        StringBuilder testo = new StringBuilder();
        String giorno = f.giornoSettimana();
        testo.append(Character.toUpperCase(giorno.charAt(0))).append(giorno.substring(1)).append(' ')
                .append(Numeri.data(f.giorno())).append(" la rete ha fatturato ").append(Numeri.euro(f.fatturato())).append(" euro");
        if (f.variazionePct() != null) {
            testo.append(" (").append(Numeri.variazione(f.variazionePct())).append(" % rispetto a ")
                    .append(Numeri.data(f.giornoConfronto())).append(')');
        }
        testo.append(", con ").append(Numeri.intero(f.scontrini())).append(" scontrini e ")
                .append(Numeri.intero(f.pezzi())).append(" pezzi");
        if (f.marginePct() != null) {
            testo.append(" e margine del ").append(Numeri.decimali(f.marginePct(), 1)).append(" %");
        }
        testo.append('.');
        if (f.fatturatoOnline() != null) {
            testo.append(" L'online ha fatturato ").append(Numeri.euro(f.fatturatoOnline())).append(" euro, il ")
                    .append(Numeri.decimali(f.quotaOnlinePct(), 1)).append(" % del totale.");
        }
        if (f.negozioMigliore() != null) {
            testo.append(" Primo negozio: ").append(f.negozioMigliore()).append(" con ")
                    .append(Numeri.euro(f.fatturatoNegozioMigliore())).append(" euro.");
        }
        if (f.prodottoMigliore() != null) {
            testo.append(" Prodotto con il fatturato più alto: ").append(f.prodottoMigliore()).append('.');
        }
        return testo.toString();
    }

    private static String normalizza(String testo) {
        return testo == null ? "" : testo.strip().replaceAll("\\n{3,}", "\n\n");
    }
}
