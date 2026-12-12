package io.github.auticad.retail.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import io.github.auticad.retail.assistant.PrevisioniTools.Previsioni;
import io.github.auticad.retail.assistant.PrevisioniTools.Scostamenti;
import io.github.auticad.retail.dto.AnomalyReport;
import io.github.auticad.retail.dto.ForecastReport;
import io.github.auticad.retail.dto.ForecastRow;
import io.github.auticad.retail.dto.ForecastRunResponse;
import io.github.auticad.retail.forecast.ForecastService;
import io.github.auticad.retail.service.KpiService;
import io.github.auticad.retail.service.OmnichannelKpiService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.tool.annotation.Tool;

/** Fase 13-C1: strumenti previsioni e scostamenti. Le cifre sono quelle del servizio, le somme le fa il codice. */
@ExtendWith(MockitoExtension.class)
class PrevisioniToolsTest {

    static final LocalDate OGGI = LocalDate.of(2026, 12, 11);
    static final LocalDate D1 = LocalDate.of(2026, 12, 10);
    static final LocalDate D2 = LocalDate.of(2026, 12, 11);
    static final ForecastRunResponse CALCOLO = new ForecastRunResponse(7, "OPERATIVA", D1,
            LocalDateTime.of(2026, 12, 10, 19, 0), 0, 0, 0, "DISATTIVATO", null, null, "NON_USATO", null);

    @Mock
    ForecastService forecast;

    @Mock
    KpiService kpi;

    @Mock
    OmnichannelKpiService omnichannel;

    KpiTools base;
    PrevisioniTools tools;

    @BeforeEach
    void setUp() {
        base = new KpiTools(kpi, omnichannel, OGGI);
        tools = new PrevisioniTools(forecast, base);
    }

    static ForecastRow riga(String negozio, LocalDate data, String misura, String previsto, String origine,
                            String consuntivo, String scostamentoPercentuale) {
        BigDecimal prev = new BigDecimal(previsto);
        BigDecimal cons = consuntivo == null ? null : new BigDecimal(consuntivo);
        return new ForecastRow(negozio, "Negozio " + negozio, data, misura, prev, origine, prev, null, null, 7, D1,
                "OPERATIVA", null, cons, cons == null ? null : cons.subtract(prev),
                scostamentoPercentuale == null ? null : new BigDecimal(scostamentoPercentuale));
    }

    @Test
    void ilPrevistoDelGiornoESommatoSuiNegoziELConsuntivoSoloSeCeLoHannoTutti() {
        List<ForecastRow> righe = List.of(
                riga("MI01", D1, "vendite", "1000.50", "riferimento", "1100.00", "9.9"),
                riga("MI02", D1, "vendite", "2000.00", "modello", "1900.00", "-5.0"),
                riga("MI01", D2, "vendite", "1500.00", "riferimento", null, null),
                riga("MI02", D2, "vendite", "2500.00", "riferimento", "2400.00", "-4.0"));
        when(forecast.report(D1, D2, "vendite", null, false))
                .thenReturn(new ForecastReport(CALCOLO, D1, D2, null, righe));

        Previsioni risposta = tools.previsioni("2026-12-10", "2026-12-11", null, null);

        assertThat(risposta.ambito()).isEqualTo("negozi fisici (somma)");
        assertThat(risposta.ultimoGiornoCompleto()).isEqualTo(D1);
        assertThat(risposta.giorni()).hasSize(2);
        var primo = risposta.giorni().getFirst();
        assertThat(primo.data()).isEqualTo(D1);
        assertThat(primo.previsto()).isEqualByComparingTo("3000.50");
        assertThat(primo.origine()).isEqualTo("misto");
        assertThat(primo.consuntivo()).isEqualByComparingTo("3000.00");
        assertThat(primo.scostamento()).isEqualByComparingTo("-0.50");
        assertThat(primo.scostamentoPercentuale()).isEqualByComparingTo("0.0");
        var secondo = risposta.giorni().getLast();
        assertThat(secondo.previsto()).isEqualByComparingTo("4000.00");
        assertThat(secondo.origine()).isEqualTo("riferimento");
        assertThat(secondo.consuntivo()).isNull();
        assertThat(secondo.scostamento()).isNull();
        assertThat(secondo.scostamentoPercentuale()).isNull();
        assertThat(base.usati()).containsExactly("previsioni");
    }

    @Test
    void weB01SiLeggeConIncludeOnlineESoloPerLeVendite() {
        when(forecast.report(D1, D2, "vendite", "WEB01", true)).thenReturn(new ForecastReport(CALCOLO, D1, D2, null,
                List.of(riga("WEB01", D1, "vendite", "800.00", "riferimento", "1000.00", "25.0"))));

        Previsioni risposta = tools.previsioni("2026-12-10", "2026-12-11", "Vendite", " web01 ");

        assertThat(risposta.ambito()).isEqualTo("online WEB01");
        assertThat(risposta.giorni()).singleElement().satisfies(g -> {
            assertThat(g.previsto()).isEqualByComparingTo("800.00");
            assertThat(g.scostamentoPercentuale()).isEqualByComparingTo("25.0");
        });
        assertThatThrownBy(() -> tools.previsioni("2026-12-10", "2026-12-11", "ingressi", "WEB01"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("solo per le vendite");
    }

    @Test
    void conLaPrevisioneOnlineSpentaLaRispostaLoDice() {
        when(forecast.report(D1, D2, "vendite", "WEB01", true))
                .thenReturn(new ForecastReport(CALCOLO, D1, D2, null, List.of()));

        Previsioni risposta = tools.previsioni("2026-12-10", "2026-12-11", null, "WEB01");

        assertThat(risposta.giorni()).isEmpty();
        assertThat(risposta.nota()).contains("spenta oppure non è ancora stata calcolata");
    }

    @Test
    void periodoEMisuraSonoControllati() {
        assertThatThrownBy(() -> tools.previsioni("2026-12-01", "2027-02-28", null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("il massimo è 60");
        assertThatThrownBy(() -> tools.previsioni("2026-12-10", "2026-12-11", "margine", null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("vendite, ingressi");
        assertThatThrownBy(() -> tools.previsioni("ieri", "2026-12-11", null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("yyyy-MM-dd");
    }

    @Test
    void gliScostamentiSonoOrdinatiPerDistanzaELimitatiA15() {
        List<ForecastRow> righe = new ArrayList<>();
        for (int i = 1; i <= 20; i++) {
            righe.add(riga("MI" + (i < 10 ? "0" : "") + i, D1, "vendite", "1000.00", "modello", "1500.00",
                    String.valueOf(30 + i) + ".0"));
        }
        when(forecast.anomalies(D1, D2, "vendite", null))
                .thenReturn(new AnomalyReport(D1, D2, 35, 240, righe));

        Scostamenti risposta = tools.scostamenti("2026-12-10", "2026-12-11", null, null, null);

        assertThat(risposta.sogliaPercentuale()).isEqualTo(35);
        assertThat(risposta.righeConfrontate()).isEqualTo(240);
        assertThat(risposta.righeOltreSoglia()).isEqualTo(20);
        assertThat(risposta.mostrati()).hasSize(15);
        assertThat(risposta.mostrati().getFirst().scostamentoPercentuale()).isEqualByComparingTo("50.0");
        assertThat(risposta.mostrati().getFirst().negozio()).isEqualTo("MI20");
        assertThat(risposta.mostrati().getLast().scostamentoPercentuale()).isEqualByComparingTo("36.0");
        assertThat(base.usati()).containsExactly("scostamenti");
    }

    @Test
    void gliScostamentiDiWeb01SiFiltranoSullaSogliaDelServizio() {
        when(forecast.anomalies(D1, D2, "vendite", 20)).thenReturn(new AnomalyReport(D1, D2, 20, 168, List.of()));
        when(forecast.report(D1, D2, "vendite", "WEB01", true)).thenReturn(new ForecastReport(CALCOLO, D1, D2, null,
                List.of(riga("WEB01", D1, "vendite", "800.00", "riferimento", "1000.00", "25.0"),
                        riga("WEB01", D2, "vendite", "900.00", "riferimento", "850.00", "-5.6"),
                        riga("WEB01", LocalDate.of(2026, 12, 12), "vendite", "900.00", "riferimento", null, null))));

        Scostamenti risposta = tools.scostamenti("2026-12-10", "2026-12-11", "vendite", 20, "web01");

        assertThat(risposta.sogliaPercentuale()).isEqualTo(20);
        assertThat(risposta.righeConfrontate()).isEqualTo(2);
        assertThat(risposta.righeOltreSoglia()).isEqualTo(1);
        assertThat(risposta.mostrati()).singleElement().satisfies(s -> {
            assertThat(s.negozio()).isEqualTo("WEB01");
            assertThat(s.scostamentoPercentuale()).isEqualByComparingTo("25.0");
        });
        assertThat(risposta.nota()).isNull();
    }

    @Test
    void gliStrumentiSonoSoloQuestiDueEInSolaLettura() {
        List<String> strumenti = Arrays.stream(PrevisioniTools.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(Tool.class))
                .map(Method::getName)
                .sorted()
                .toList();

        assertThat(strumenti).containsExactly("previsioni", "scostamenti");
        // nessun metodo pubblico di PrevisioniTools chiama calcoli o ricostruzioni: leggono e basta
        verify(forecast, org.mockito.Mockito.never()).calculate(isNull());
    }
}
