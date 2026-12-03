package io.github.auticad.retail.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import io.github.auticad.retail.service.CalendarioStagioni.Fase;
import io.github.auticad.retail.service.CalendarioStagioni.Periodo;
import org.junit.jupiter.api.Test;

/**
 * Fase 12-ter: il calendario delle stagioni. Le date si verificano sul calendario: il 1/1/2027 è un venerdì, quindi
 * il primo sabato di gennaio 2027 è il 2/1; il 1/7/2027 è un giovedì, quindi il primo sabato di luglio è il 3/7.
 */
class CalendarioStagioniTest {

    @Test
    void ilPrimoSabatoDelMese() {
        assertThat(CalendarioStagioni.inizioSaldi(2027, 1)).isEqualTo(LocalDate.of(2027, 1, 2));
        assertThat(CalendarioStagioni.inizioSaldi(2027, 7)).isEqualTo(LocalDate.of(2027, 7, 3));
        assertThat(CalendarioStagioni.inizioSaldi(2026, 7)).isEqualTo(LocalDate.of(2026, 7, 4));
        assertThat(CalendarioStagioni.inizioSaldi(2026, 1)).isEqualTo(LocalDate.of(2026, 1, 3));
        // se il primo del mese è già sabato, i saldi partono quel giorno (agosto 2026 comincia di sabato)
        assertThat(CalendarioStagioni.inizioSaldi(2026, 8)).isEqualTo(LocalDate.of(2026, 8, 1));
    }

    @Test
    void laStagioneInvernaleAi26() {
        Periodo p = CalendarioStagioni.periodo("AI", LocalDate.of(2026, 12, 3), 30).orElseThrow();

        assertThat(p.etichetta()).isEqualTo("AI26");
        assertThat(p.inizioStagione()).isEqualTo(LocalDate.of(2026, 7, 1));
        assertThat(p.inizioPreSaldi()).isEqualTo(LocalDate.of(2026, 12, 3));
        assertThat(p.inizioSaldi()).isEqualTo(LocalDate.of(2027, 1, 2));
        assertThat(p.fineSaldi()).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(p.fineStagionePiena()).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(p.inizioOutlet()).isEqualTo(LocalDate.of(2027, 3, 1));
    }

    @Test
    void laStagioneEstivaPe27() {
        Periodo p = CalendarioStagioni.periodo("PE", LocalDate.of(2027, 3, 15), 30).orElseThrow();

        assertThat(p.etichetta()).isEqualTo("PE27");
        assertThat(p.inizioStagione()).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(p.inizioPreSaldi()).isEqualTo(LocalDate.of(2027, 6, 3));
        assertThat(p.inizioSaldi()).isEqualTo(LocalDate.of(2027, 7, 3));
        assertThat(p.fineSaldi()).isEqualTo(LocalDate.of(2027, 8, 31));
        assertThat(p.fineStagionePiena()).isEqualTo(LocalDate.of(2027, 7, 2));
        assertThat(p.inizioOutlet()).isEqualTo(LocalDate.of(2027, 9, 1));
    }

    @Test
    void leQuattroFasiDiAi26() {
        assertThat(fase("AI", 2026, 7, 1)).isEqualTo(Fase.IN_STAGIONE);
        assertThat(fase("AI", 2026, 12, 2)).isEqualTo(Fase.IN_STAGIONE);
        assertThat(fase("AI", 2026, 12, 3)).isEqualTo(Fase.PRE_SALDI);
        assertThat(fase("AI", 2027, 1, 1)).isEqualTo(Fase.PRE_SALDI);
        assertThat(fase("AI", 2027, 1, 2)).isEqualTo(Fase.SALDI);
        assertThat(fase("AI", 2027, 2, 28)).isEqualTo(Fase.SALDI);
        assertThat(fase("AI", 2027, 3, 1)).isEqualTo(Fase.OUTLET);
        assertThat(fase("AI", 2027, 6, 30)).isEqualTo(Fase.OUTLET);
        // dal 1/7/2027 parte la stagione AI27
        assertThat(fase("AI", 2027, 7, 1)).isEqualTo(Fase.IN_STAGIONE);
        assertThat(CalendarioStagioni.periodo("AI", LocalDate.of(2027, 7, 1), 30).orElseThrow().etichetta())
                .isEqualTo("AI27");
        // gennaio e febbraio appartengono all'annata partita a luglio dell'anno prima
        assertThat(CalendarioStagioni.periodo("AI", LocalDate.of(2027, 1, 15), 30).orElseThrow().etichetta())
                .isEqualTo("AI26");
    }

    @Test
    void leQuattroFasiDiPe27() {
        assertThat(fase("PE", 2027, 1, 1)).isEqualTo(Fase.IN_STAGIONE);
        assertThat(fase("PE", 2027, 6, 2)).isEqualTo(Fase.IN_STAGIONE);
        assertThat(fase("PE", 2027, 6, 3)).isEqualTo(Fase.PRE_SALDI);
        assertThat(fase("PE", 2027, 7, 2)).isEqualTo(Fase.PRE_SALDI);
        assertThat(fase("PE", 2027, 7, 3)).isEqualTo(Fase.SALDI);
        assertThat(fase("PE", 2027, 8, 31)).isEqualTo(Fase.SALDI);
        assertThat(fase("PE", 2027, 9, 1)).isEqualTo(Fase.OUTLET);
        assertThat(fase("PE", 2027, 12, 31)).isEqualTo(Fase.OUTLET);
        // a dicembre 2026 la PE26 è già in outlet
        assertThat(fase("PE", 2026, 12, 3)).isEqualTo(Fase.OUTLET);
    }

    @Test
    void ilDivietoDiPromozioniEUnParametro() {
        // senza divieto non esiste pre-saldi: si passa direttamente dalla stagione ai saldi
        assertThat(fase("AI", 2027, 1, 1, 0)).isEqualTo(Fase.IN_STAGIONE);
        assertThat(fase("AI", 2027, 1, 2, 0)).isEqualTo(Fase.SALDI);
        // 15 giorni: dal 18/12/2026
        assertThat(fase("AI", 2026, 12, 17, 15)).isEqualTo(Fase.IN_STAGIONE);
        assertThat(fase("AI", 2026, 12, 18, 15)).isEqualTo(Fase.PRE_SALDI);
    }

    @Test
    void ilContinuativoELeStagioniSconosciuteSonoSempreInStagione() {
        for (String stagione : new String[] {"CONTINUATIVO", null, "", "XX"}) {
            assertThat(CalendarioStagioni.periodo(stagione, LocalDate.of(2027, 1, 15), 30)).isEmpty();
            assertThat(CalendarioStagioni.fase(stagione, LocalDate.of(2027, 1, 15), 30)).isEqualTo(Fase.IN_STAGIONE);
        }
        assertThat(CalendarioStagioni.fase(" ai ", LocalDate.of(2027, 1, 15), 30)).isEqualTo(Fase.SALDI);
    }

    private static Fase fase(String stagione, int anno, int mese, int giorno) {
        return fase(stagione, anno, mese, giorno, 30);
    }

    private static Fase fase(String stagione, int anno, int mese, int giorno, int divieto) {
        return CalendarioStagioni.fase(stagione, LocalDate.of(anno, mese, giorno), divieto);
    }
}
