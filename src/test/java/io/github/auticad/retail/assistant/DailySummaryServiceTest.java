package io.github.auticad.retail.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.auticad.retail.dto.CommentSource;
import io.github.auticad.retail.dto.DailySummaryResponse;
import io.github.auticad.retail.service.BadRequestException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Commento del giorno con un "modello" finto: una lambda che restituisce il testo scelto dal test.
 * Nessuna rete, nessun costo, risultato ripetibile.
 */
class DailySummaryServiceTest {

    static final LocalDate GIORNO = FattiDiProva.GIORNO;
    /** Venerdì 27/11/2026 alle 19:30, fuso di Roma: "ieri" è il giorno dei fatti. */
    static final Clock OROLOGIO = Clock.fixed(
            ZonedDateTime.of(2026, 11, 27, 19, 30, 0, 0, AssistantConfig.ZONA).toInstant(), AssistantConfig.ZONA);

    static final String TESTO_CORRETTO = "Giovedì 26/11/2026 la rete ha fatturato 48.210,35 euro, +7,1 % sulla "
            + "settimana precedente. L'online ha pesato il 12,7 % del totale. Primo negozio Milano Duomo (MI01).";

    DailyFactsService facts = mock(DailyFactsService.class);
    AtomicInteger chiamate = new AtomicInteger();
    String testoDelModello = TESTO_CORRETTO;
    RuntimeException erroreDelModello;

    CommentWriter modelloFinto = fatti -> {
        chiamate.incrementAndGet();
        if (erroreDelModello != null) {
            throw erroreDelModello;
        }
        return testoDelModello;
    };

    DailySummaryService service;

    @BeforeEach
    void setUp() {
        given(facts.fatti(GIORNO)).willReturn(FattiDiProva.giovedi());
        service = servizio(100);
    }

    DailySummaryService servizio(int massimoChiamate) {
        AssistantProperties properties = new AssistantProperties(Duration.ofSeconds(5), massimoChiamate, 31);
        return new DailySummaryService(facts, modelloFinto, new AiBudget(properties, OROLOGIO), properties, OROLOGIO);
    }

    @Test
    void senzaDataCommentaIeriConIlTestoDelModello() {
        DailySummaryResponse risposta = service.riepilogo(null);

        assertThat(risposta.date()).isEqualTo(GIORNO);
        assertThat(risposta.source()).isEqualTo(CommentSource.AI);
        assertThat(risposta.text()).isEqualTo(TESTO_CORRETTO);
        assertThat(risposta.note()).isNull();
    }

    @Test
    void unNumeroInventatoFaUsareIlTestoFisso() {
        testoDelModello = "Giovedì la rete ha fatturato 50.000,00 euro.";

        DailySummaryResponse risposta = service.riepilogo(GIORNO);

        assertThat(risposta.source()).isEqualTo(CommentSource.TESTO_FISSO);
        assertThat(risposta.note()).contains("50.000,00");
        assertThat(risposta.text()).contains("48.210,35");
    }

    @Test
    void conIlModelloIrraggiungibileArrivaComunqueUnCommento() {
        erroreDelModello = new AssistantUnavailableException("Il modello non ha risposto entro 90 secondi");

        DailySummaryResponse prima = service.riepilogo(GIORNO);
        DailySummaryResponse seconda = service.riepilogo(GIORNO);

        assertThat(prima.source()).isEqualTo(CommentSource.TESTO_FISSO);
        assertThat(prima.note()).contains("90 secondi");
        // Il ripiego non va in cache: il secondo tentativo riprova il modello
        assertThat(seconda.source()).isEqualTo(CommentSource.TESTO_FISSO);
        assertThat(chiamate).hasValue(2);
    }

    @Test
    void loStessoGiornoConGliStessiFattiSiPagaUnaVolta() {
        DailySummaryResponse prima = service.riepilogo(GIORNO);
        DailySummaryResponse seconda = service.riepilogo(GIORNO);

        assertThat(seconda).isSameAs(prima);
        assertThat(chiamate).hasValue(1);
    }

    @Test
    void seIFattiCambianoIlCommentoSiRiscrive() {
        service.riepilogo(GIORNO);
        // Un file arrivato in ritardo cambia i totali del giorno
        given(facts.fatti(GIORNO)).willReturn(FattiDiProva.conVariazione(new BigDecimal("6.9"), new BigDecimal("45100.00")));
        testoDelModello = "Giovedì 26/11/2026 fatturato 48.210,35 euro, +6,9 % rispetto a giovedì 19/11/2026.";

        DailySummaryResponse seconda = service.riepilogo(GIORNO);

        assertThat(seconda.source()).isEqualTo(CommentSource.AI);
        assertThat(chiamate).hasValue(2);
    }

    @Test
    void unGiornoSenzaVenditeNonChiamaIlModello() {
        given(facts.fatti(GIORNO)).willReturn(FattiDiProva.senzaVendite());

        DailySummaryResponse risposta = service.riepilogo(GIORNO);

        assertThat(risposta.source()).isEqualTo(CommentSource.TESTO_FISSO);
        assertThat(risposta.text()).contains("Nessuna vendita");
        assertThat(chiamate).hasValue(0);
    }

    @Test
    void oggiEIGiorniTroppoVecchiSonoRifiutati() {
        assertThatThrownBy(() -> service.riepilogo(LocalDate.of(2026, 11, 27)))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("al più tardi ieri");
        assertThatThrownBy(() -> service.riepilogo(LocalDate.of(2026, 10, 1)))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("31 giorni");
    }

    @Test
    void oltreIlLimiteGiornalieroSiUsaIlTestoFisso() {
        LocalDate altroGiorno = GIORNO.minusDays(1);
        given(facts.fatti(altroGiorno)).willReturn(FattiDiProva.giovedi());
        DailySummaryService conUnaSolaChiamata = servizio(1);

        conUnaSolaChiamata.riepilogo(GIORNO);
        DailySummaryResponse oltre = conUnaSolaChiamata.riepilogo(altroGiorno);

        assertThat(oltre.source()).isEqualTo(CommentSource.TESTO_FISSO);
        assertThat(oltre.note()).contains("limite");
        assertThat(chiamate).hasValue(1);
    }

    @Test
    void ilTestoFissoSuperaIlControlloDeiNumeri() {
        DailyFacts fatti = FattiDiProva.giovedi();

        String testo = DailySummaryService.testoFisso(fatti);

        assertThat(testo).startsWith("Giovedì 26/11/2026");
        assertThat(NumberGuard.numeriNonPresenti(testo, fatti)).isEmpty();
    }
}
