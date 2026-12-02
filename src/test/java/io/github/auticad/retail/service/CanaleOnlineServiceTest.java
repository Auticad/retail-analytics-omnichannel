package io.github.auticad.retail.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import io.github.auticad.retail.dto.DateRange;
import io.github.auticad.retail.repository.CanaleOnlineRepository;
import io.github.auticad.retail.repository.CanaleOnlineRepository.ClientiRow;
import io.github.auticad.retail.repository.CanaleOnlineRepository.FunnelRow;
import io.github.auticad.retail.repository.CanaleOnlineRepository.Raggruppamento;
import io.github.auticad.retail.service.CanaleOnlineService.ClientiOnline;
import io.github.auticad.retail.service.CanaleOnlineService.FunnelOnline;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

/** Fase 11-ter: tassi del canale online TheLook, fonte dichiarata, schema mancante. */
@ExtendWith(MockitoExtension.class)
class CanaleOnlineServiceTest {

    static final LocalDate DAL = LocalDate.of(2026, 11, 1);
    static final LocalDate AL = LocalDate.of(2026, 11, 30);
    static final DateRange NOVEMBRE = new DateRange(DAL, AL);

    @Mock
    CanaleOnlineRepository repository;

    @InjectMocks
    CanaleOnlineService service;

    @Test
    void ilFunnelHaTotaleTassiEFonte() {
        given(repository.funnel(DAL, AL)).willReturn(List.of(
                new FunnelRow("Email", 1000, 990, 700, 400),
                new FunnelRow("Organic", 0, 0, 0, 0)));

        FunnelOnline funnel = service.funnel(NOVEMBRE);

        assertThat(funnel.totale().sessioni()).isEqualTo(1000);
        assertThat(funnel.totale().conversionePercento()).isEqualByComparingTo("40.00");
        assertThat(funnel.perFonteDiTraffico().get(0).acquistoSuCarrelloPercento()).isEqualByComparingTo("57.14");
        assertThat(funnel.perFonteDiTraffico().get(1).conversionePercento()).isNull();
        assertThat(funnel.fonte()).contains("TheLook").contains("non si somma a WEB01");
    }

    @Test
    void iGruppiHannoPrezzoMedioTassiEUnLimite() {
        List<ClientiRow> righe = new java.util.ArrayList<>();
        righe.add(new ClientiRow("Jeans", 120, 100, new BigDecimal("5000.00"), 10, 20));
        for (int i = 0; i < 20; i++) {
            righe.add(new ClientiRow("Gruppo " + i, 1, 1, BigDecimal.ONE, 0, 0));
        }
        given(repository.clienti(DAL, AL, Raggruppamento.CATEGORIA)).willReturn(righe);

        ClientiOnline clienti = service.clienti(NOVEMBRE, Raggruppamento.CATEGORIA);

        assertThat(clienti.gruppi()).hasSize(CanaleOnlineService.MAX_GRUPPI);
        assertThat(clienti.gruppiOmessi()).isEqualTo(21 - CanaleOnlineService.MAX_GRUPPI);
        assertThat(clienti.gruppi().get(0).prezzoMedio()).isEqualByComparingTo("50.00");
        assertThat(clienti.gruppi().get(0).tassoResoPercento()).isEqualByComparingTo("10.00");
        assertThat(clienti.gruppi().get(0).tassoAnnullamentoPercento()).isEqualByComparingTo("16.67");
        assertThat(clienti.raggruppamento()).isEqualTo("categoria");
    }

    @Test
    void senzaSchemaIlModelloRiceveUnaFraseChiara() {
        given(repository.funnel(DAL, AL)).willThrow(new DataAccessResourceFailureException("Unknown database"));

        assertThatThrownBy(() -> service.funnel(NOVEMBRE))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("non è disponibile");
    }
}
