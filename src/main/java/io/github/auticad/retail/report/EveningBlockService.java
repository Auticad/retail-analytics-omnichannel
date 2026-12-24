package io.github.auticad.retail.report;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;

import io.github.auticad.retail.assistant.AssistantProperties;
import io.github.auticad.retail.dto.EveningBlockTextResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Blocco serale: raccoglie i dati dei tre pannelli e li restituisce come immagine o come testo fisso.
 * Sta accanto alla sintesi del giorno e segue le stesse regole sul giorno richiesto.
 */
@Service
@Transactional(readOnly = true)
public class EveningBlockService {

    /** Il PNG con il giorno a cui si riferisce, che serve al nome del file. */
    public record Immagine(LocalDate giorno, byte[] png) {
    }

    private static final int GIORNI_RESI = 28;

    private final EveningBlockRepository repository;
    private final AssistantProperties properties;
    private final Clock clock;

    EveningBlockService(EveningBlockRepository repository, AssistantProperties properties, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    public EveningBlock dati(LocalDate richiesto) {
        LocalDate giorno = DailySnapshotService.giornoConcluso(richiesto, LocalDate.now(clock),
                properties.summaryMaxAgeDays());
        // le fotografie del mattino dopo descrivono la chiusura del giorno richiesto
        LocalDate entro = giorno.plusDays(1);
        return new EveningBlock(giorno,
                repository.previsioni(giorno),
                repository.giacenza(entro),
                repository.resi(giorno.minusDays(GIORNI_RESI - 1), giorno),
                repository.assortimento(entro),
                LocalDateTime.now(clock));
    }

    public Immagine immagine(LocalDate richiesto) {
        EveningBlock dati = dati(richiesto);
        return new Immagine(dati.giorno(), EveningBlockRenderer.png(dati));
    }

    public EveningBlockTextResponse testo(LocalDate richiesto) {
        EveningBlock dati = dati(richiesto);
        return new EveningBlockTextResponse(dati.giorno(), EveningBlockText.testo(dati));
    }
}
