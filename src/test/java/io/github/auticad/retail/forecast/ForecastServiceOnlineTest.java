package io.github.auticad.retail.forecast;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.auticad.retail.dto.ForecastRunResponse;
import io.github.auticad.retail.forecast.ForecastRepository.NewForecast;
import io.github.auticad.retail.forecast.ForecastRepository.StoreRef;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Fase 13-C1: la previsione di WEB01 (solo vendite, riferimento stagionale) è accesa solo dall'impostazione
 * {@code canale-online}; quando è spenta il calcolo dei negozi fisici non cambia e WEB01 non viene nemmeno letto.
 * Il repository è simulato: la prova su MySQL reale è in ForecastIT.
 */
class ForecastServiceOnlineTest {

    static final LocalDate ORIGINE = LocalDate.of(2026, 12, 10);
    static final StoreRef FISICO = new StoreRef(1, "MI01", "MI");
    static final StoreRef WEB = new StoreRef(99, "WEB01", "MI");

    final ForecastRepository repository = mock(ForecastRepository.class);
    final ContractRepository contracts = mock(ContractRepository.class);
    final ServingClient serving = mock(ServingClient.class);
    final WeatherClient weather = mock(WeatherClient.class);
    final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);

    /** Negozio fisico con soli due giorni di storia (nessun modello da chiamare), WEB01 con un anno e mezzo a 100. */
    private ForecastService service(boolean canaleOnline) {
        ForecastProperties properties = new ForecastProperties(false, "ml/modelli", "http://localhost:1", false,
                "http://localhost:1", 28, 35, Duration.ofSeconds(1), canaleOnline);
        Map<LocalDate, Double> pochi = Map.of(ORIGINE, 100.0, ORIGINE.minusDays(1), 100.0);
        DailySeries fisico = new DailySeries(ORIGINE.minusDays(1), ORIGINE, pochi);
        Map<LocalDate, Double> molti = new HashMap<>();
        for (int i = 0; i < 600; i++) {
            molti.put(ORIGINE.minusDays(i), 100.0);
        }
        DailySeries online = new DailySeries(ORIGINE.minusDays(599), ORIGINE, molti);
        when(repository.physicalStores()).thenReturn(List.of(FISICO));
        when(repository.series(eq(Measure.VENDITE), eq(List.of(FISICO)))).thenReturn(Map.of(1L, fisico));
        when(repository.series(eq(Measure.INGRESSI), eq(List.of(FISICO)))).thenReturn(Map.of(1L, fisico));
        when(repository.onlineStores()).thenReturn(List.of(WEB));
        when(repository.series(eq(Measure.VENDITE), eq(List.of(WEB)))).thenReturn(Map.of(99L, online));
        when(repository.insertRun(any())).thenReturn(7L);
        when(repository.insert(anyLong(), any(), any(), anyBoolean())).thenReturn(0);
        when(repository.run(7L)).thenReturn(Optional.of(new ForecastRunResponse(7, "OPERATIVA", ORIGINE,
                LocalDateTime.of(2026, 12, 11, 19, 0), 0, 0, 0, "DISATTIVATO", null, null, "NON_USATO", null)));
        return new ForecastService(properties, repository, contracts, serving, weather, transactions);
    }

    @SuppressWarnings("unchecked")
    private List<NewForecast> righeScritte() {
        ArgumentCaptor<List<NewForecast>> righe = ArgumentCaptor.forClass(List.class);
        verify(repository).insert(anyLong(), eq(ORIGINE), righe.capture(), eq(false));
        return righe.getValue();
    }

    @Test
    void conLImpostazioneAccesaWeb01HaLeSoleVenditeConIlRiferimento() {
        service(true).calculate("test");

        List<NewForecast> righe = righeScritte();
        assertThat(righe).hasSize(28).allSatisfy(r -> {
            assertThat(r.storeId()).isEqualTo(99L);
            assertThat(r.measure()).isEqualTo(Measure.VENDITE);
            assertThat(r.source()).isEqualTo("riferimento");
            assertThat(r.model()).isNull();
            assertThat(r.variant()).isNull();
            assertThat(r.weatherSource()).isNull();
            assertThat(r.forecast()).isEqualByComparingTo(new BigDecimal("100.00"));
        });
        assertThat(righe.getFirst().date()).isEqualTo(ORIGINE.plusDays(1));
        assertThat(righe.getLast().date()).isEqualTo(ORIGINE.plusDays(28));
        assertThat(righe.getFirst().horizon()).isEqualTo(7);
        assertThat(righe.getLast().horizon()).isEqualTo(28);
    }

    @Test
    void conLImpostazioneSpentaWeb01NonSiLeggeNeSiScrive() {
        service(false).calculate("test");

        assertThat(righeScritte()).isEmpty();
        verify(repository, never()).onlineStores();
        verify(repository, never()).series(eq(Measure.VENDITE), eq(List.of(WEB)));
    }

    @Test
    void laCompletezzaEIlGiornoDiOrigineRestanoQuelliDeiNegoziFisici() {
        // WEB01 ha dati fino a un giorno dopo l'origine: l'origine resta l'ultimo giorno completo dei fisici
        ForecastService service = service(true);
        Map<LocalDate, Double> oltre = new HashMap<>();
        for (int i = 0; i < 600; i++) {
            oltre.put(ORIGINE.plusDays(1).minusDays(i), 100.0);
        }
        when(repository.series(eq(Measure.VENDITE), eq(List.of(WEB))))
                .thenReturn(Map.of(99L, new DailySeries(ORIGINE.minusDays(598), ORIGINE.plusDays(1), oltre)));

        ForecastRunResponse risposta = service.calculate("test");

        assertThat(risposta.originDate()).isEqualTo(ORIGINE);
        assertThat(righeScritte()).first().extracting(NewForecast::date).isEqualTo(ORIGINE.plusDays(1));
    }
}
