package io.github.auticad.retail.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

import io.github.auticad.retail.dto.DateRange;
import io.github.auticad.retail.repository.CanaleOnlineRepository;
import io.github.auticad.retail.repository.CanaleOnlineRepository.ClientiRow;
import io.github.auticad.retail.repository.CanaleOnlineRepository.FunnelRow;
import io.github.auticad.retail.repository.CanaleOnlineRepository.Raggruppamento;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fase 11-ter: canale online di riferimento TheLook per l'assistente in modalità Esteso. Sola lettura.
 * Ogni risposta porta la fonte, perché il modello non confonda questi numeri con quelli di WEB01.
 */
@Service
@Transactional(readOnly = true)
public class CanaleOnlineService {

    static final String FONTE = "Canale online di riferimento TheLook (dataset pubblico di e-commerce di moda): "
            + "importi in euro, orari UTC, dal 01/12/2025 al 30/11/2026. È separato dalla catena: non si somma a "
            + "WEB01 né agli altri strumenti.";
    static final int MAX_GRUPPI = 15;

    public record PassoFunnel(String fonteTraffico, long sessioni, long conProdotto, long conCarrello,
                              long conAcquisto, BigDecimal conversionePercento, BigDecimal carrelloSuSessioniPercento,
                              BigDecimal acquistoSuCarrelloPercento) {
    }

    public record FunnelOnline(String fonte, LocalDate dal, LocalDate al, PassoFunnel totale,
                               List<PassoFunnel> perFonteDiTraffico) {
    }

    public record GruppoClienti(String gruppo, long pezzi, BigDecimal ricavo, BigDecimal prezzoMedio, long resi,
                                BigDecimal tassoResoPercento, long annullati, BigDecimal tassoAnnullamentoPercento) {
    }

    public record ClientiOnline(String fonte, LocalDate dal, LocalDate al, String raggruppamento,
                                List<GruppoClienti> gruppi, int gruppiOmessi, String definizioni) {
    }

    static final String DEFINIZIONI = "Pezzi: righe d'ordine non annullate (una riga è un pezzo), per data della "
            + "riga. Ricavo: prezzo dei pezzi non annullati. Tasso di reso: pezzi resi su pezzi non annullati. "
            + "Tasso di annullamento: righe annullate su tutte le righe. Gruppi ordinati per ricavo.";

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final CanaleOnlineRepository repository;

    public CanaleOnlineService(CanaleOnlineRepository repository) {
        this.repository = repository;
    }

    public FunnelOnline funnel(DateRange periodo) {
        List<PassoFunnel> righe = leggi(() -> repository.funnel(periodo.from(), periodo.to())).stream()
                .map(CanaleOnlineService::passo)
                .toList();
        FunnelRow somma = new FunnelRow("Totale",
                righe.stream().mapToLong(PassoFunnel::sessioni).sum(),
                righe.stream().mapToLong(PassoFunnel::conProdotto).sum(),
                righe.stream().mapToLong(PassoFunnel::conCarrello).sum(),
                righe.stream().mapToLong(PassoFunnel::conAcquisto).sum());
        return new FunnelOnline(FONTE, periodo.from(), periodo.to(), passo(somma), righe);
    }

    public ClientiOnline clienti(DateRange periodo, Raggruppamento per) {
        List<GruppoClienti> tutti = leggi(() -> repository.clienti(periodo.from(), periodo.to(), per)).stream()
                .map(CanaleOnlineService::gruppo)
                .toList();
        List<GruppoClienti> mostrati = tutti.stream().limit(MAX_GRUPPI).toList();
        return new ClientiOnline(FONTE, periodo.from(), periodo.to(), per.name().toLowerCase(Locale.ROOT), mostrati,
                tutti.size() - mostrati.size(), DEFINIZIONI);
    }

    private static PassoFunnel passo(FunnelRow r) {
        return new PassoFunnel(r.fonte(), r.sessioni(), r.conProdotto(), r.conCarrello(), r.conAcquisto(),
                percentuale(r.conAcquisto(), r.sessioni()), percentuale(r.conCarrello(), r.sessioni()),
                percentuale(r.conAcquisto(), r.conCarrello()));
    }

    private static GruppoClienti gruppo(ClientiRow r) {
        BigDecimal medio = r.pezzi() == 0 ? null
                : r.ricavo().divide(BigDecimal.valueOf(r.pezzi()), 2, RoundingMode.HALF_UP);
        return new GruppoClienti(r.gruppo(), r.pezzi(), r.ricavo().setScale(2, RoundingMode.HALF_UP), medio, r.resi(),
                percentuale(r.resi(), r.pezzi()), r.annullati(), percentuale(r.annullati(), r.righe()));
    }

    static BigDecimal percentuale(long parte, long totale) {
        if (totale == 0) {
            return null;
        }
        return BigDecimal.valueOf(parte).multiply(HUNDRED).divide(BigDecimal.valueOf(totale), 2, RoundingMode.HALF_UP);
    }

    /** Se lo schema non c'è (script non ancora eseguito) il modello riceve una frase chiara, non un errore SQL. */
    private static <T> List<T> leggi(Supplier<List<T>> query) {
        try {
            return query.get();
        } catch (DataAccessException e) {
            throw new IllegalStateException("Il canale online TheLook non è disponibile: lo schema thelook non è "
                    + "stato caricato o l'utente dell'applicazione non ha il permesso di lettura.", e);
        }
    }
}
