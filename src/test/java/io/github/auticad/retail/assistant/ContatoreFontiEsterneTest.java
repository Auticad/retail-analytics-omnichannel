package io.github.auticad.retail.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.Test;

/** Fase 15: 20 richieste esterne al giorno, contatore unico in memoria. */
class ContatoreFontiEsterneTest {

    static FontiEsterneProperties limiti(int massimo) {
        return new FontiEsterneProperties(true, massimo, Duration.ofSeconds(8), 7, 2);
    }

    @Test
    void ilVentunesimoTentativoDelGiornoEFermato() {
        ContatoreFontiEsterne contatore = new ContatoreFontiEsterne(limiti(20),
                OrologioMobile.alle("2026-12-21T09:00:00Z"));
        for (int i = 0; i < 20; i++) {
            contatore.consuma();
        }
        assertThat(contatore.usateOggi()).isEqualTo(20);
        assertThatThrownBy(contatore::consuma).isInstanceOf(FonteEsternaException.class)
                .hasMessageContaining("limite di 20").hasMessageContaining("domani");
        assertThat(contatore.usateOggi()).isEqualTo(20);
    }

    @Test
    void ilContoRipartePerIlGiornoDopoSulFusoDiRoma() {
        OrologioMobile orologio = OrologioMobile.alle("2026-12-21T21:30:00Z"); // 22:30 a Roma
        ContatoreFontiEsterne contatore = new ContatoreFontiEsterne(limiti(2), orologio);
        contatore.consuma();
        contatore.consuma();
        assertThatThrownBy(contatore::consuma).isInstanceOf(FonteEsternaException.class);

        orologio.avanza(Duration.ofHours(2)); // 00:30 del 22/12 a Roma
        assertThat(contatore.usateOggi()).isZero();
        contatore.consuma();
        assertThat(contatore.usateOggi()).isEqualTo(1);
    }
}
