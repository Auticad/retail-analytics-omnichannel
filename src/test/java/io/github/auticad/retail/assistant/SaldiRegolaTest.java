package io.github.auticad.retail.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import io.github.auticad.retail.assistant.SaldiRegola.InizioSaldi;
import org.junit.jupiter.api.Test;

/** Fase 15: i saldi sono il primo sabato di gennaio e di luglio, sempre con la nota «non ufficiale». */
class SaldiRegolaTest {

    @Test
    void ilPrimoSabatoDiGennaioEDiLuglio() {
        assertThat(SaldiRegola.invernali(2027).inizio()).isEqualTo(LocalDate.of(2027, 1, 2));
        assertThat(SaldiRegola.estivi(2027).inizio()).isEqualTo(LocalDate.of(2027, 7, 3));
        assertThat(SaldiRegola.invernali(2026).inizio()).isEqualTo(LocalDate.of(2026, 1, 3));
        assertThat(SaldiRegola.estivi(2026).inizio()).isEqualTo(LocalDate.of(2026, 7, 4));
    }

    @Test
    void seIlPrimoDelMeseESabatoQuelGiornoStessoEIlPrimoSabato() {
        // 1 gennaio 2028 e 1 luglio 2028 sono sabati
        assertThat(SaldiRegola.invernali(2028).inizio()).isEqualTo(LocalDate.of(2028, 1, 1));
        assertThat(SaldiRegola.estivi(2028).inizio()).isEqualTo(LocalDate.of(2028, 7, 1));
    }

    @Test
    void ogniDataHaGiornoDellaSettimanaENotaDiControllo() {
        InizioSaldi saldi = SaldiRegola.invernali(2027);
        assertThat(saldi.giornoDellaSettimana()).isEqualTo("sabato");
        assertThat(saldi.stagione()).isEqualTo("invernali");
        assertThat(saldi.nota()).contains("non ufficiale").contains("siti ufficiali");
    }

    @Test
    void ilProssimoInizioDaOggiPassaDaGennaioALuglioEAlAnnoDopo() {
        assertThat(SaldiRegola.prossimi(LocalDate.of(2026, 12, 21)).inizio()).isEqualTo(LocalDate.of(2027, 1, 2));
        assertThat(SaldiRegola.prossimi(LocalDate.of(2027, 1, 2)).inizio()).isEqualTo(LocalDate.of(2027, 1, 2));
        assertThat(SaldiRegola.prossimi(LocalDate.of(2027, 1, 3)).inizio()).isEqualTo(LocalDate.of(2027, 7, 3));
        assertThat(SaldiRegola.prossimi(LocalDate.of(2027, 7, 4)).inizio()).isEqualTo(LocalDate.of(2028, 1, 1));
    }
}
