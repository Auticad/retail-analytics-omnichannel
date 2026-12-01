package io.github.auticad.retail.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import io.github.auticad.retail.repository.AssortimentoRepository;
import io.github.auticad.retail.repository.AssortimentoRepository.GiacenzaRow;
import io.github.auticad.retail.repository.AssortimentoRepository.ResoRow;
import io.github.auticad.retail.repository.AssortimentoRepository.VendutoRow;
import io.github.auticad.retail.service.AssortimentoService.ReportGiacenze;
import io.github.auticad.retail.service.AssortimentoService.RigaResi;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Calcoli del servizio delle giacenze e dei resi: copertura, tassi, filtri sconosciuti. */
@ExtendWith(MockitoExtension.class)
class AssortimentoServiceTest {

    static final LocalDate LUNEDI = LocalDate.of(2026, 11, 30);

    @Mock
    AssortimentoRepository repository;

    @InjectMocks
    AssortimentoService service;

    @Test
    void laCoperturaEInSettimaneSulleUltimeQuattroEIndicaIlRaggruppamento() {
        given(repository.rilevazione(LocalDate.of(2026, 12, 1))).willReturn(Optional.of(LUNEDI));
        given(repository.categoria("running")).willReturn(Optional.of(1L));
        given(repository.giacenze(LUNEDI, null, 1L, true)).willReturn(List.of(
                new GiacenzaRow("M", 120, 40, 3, 0),     // 120 pezzi, 10 a settimana: 12 settimane
                new GiacenzaRow("XXL", 90, 0, 0, 7)));   // nessuna vendita: copertura non calcolabile
        given(repository.rotture(LUNEDI, null, 1L, AssortimentoService.MAX_VARIANTI)).willReturn(List.of());
        given(repository.eccedenze(LUNEDI, null, 1L, AssortimentoService.MAX_VARIANTI)).willReturn(List.of());

        ReportGiacenze report = service.giacenze(LocalDate.of(2026, 12, 1), null, "running");

        assertThat(report.rilevazione()).isEqualTo(LUNEDI);
        assertThat(report.raggruppamento()).isEqualTo("taglia");
        assertThat(report.negozio()).isEqualTo("tutta la rete");
        assertThat(report.righe().get(0).coperturaSettimane()).isEqualByComparingTo("12.0");
        assertThat(report.righe().get(1).coperturaSettimane()).isNull();
        assertThat(report.definizioni()).contains("Rottura").contains("Eccesso");
    }

    @Test
    void senzaRilevazioniLErroreSpiegaComeSonoFatte() {
        given(repository.rilevazione(LocalDate.of(2025, 1, 1))).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.giacenze(LocalDate.of(2025, 1, 1), null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("lunedì");
    }

    @Test
    void unNegozioSconosciutoElencaICodiciValidi() {
        given(repository.negozio("XX01")).willReturn(Optional.empty());
        given(repository.codiciNegozi()).willReturn(List.of("MI01", "WEB01"));

        assertThatThrownBy(() -> service.giacenze(LUNEDI, "XX01", null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("MI01, WEB01");
    }

    @Test
    void venditeEResiSonoAffiancatiPerGruppoConIlTasso() {
        List<RigaResi> righe = AssortimentoService.unisci(
                List.of(new VendutoRow("S", 400), new VendutoRow("M", 1000), new VendutoRow("XXL", 0)),
                List.of(new ResoRow("M", 15, new BigDecimal("450.00")), new ResoRow("S", 8, new BigDecimal("200.00")),
                        new ResoRow("XL", 2, new BigDecimal("60.00"))));

        assertThat(righe).extracting(RigaResi::gruppo).containsExactly("S", "M", "XXL", "XL");
        assertThat(righe.get(0).tassoResoPercento()).isEqualByComparingTo("2.00");
        assertThat(righe.get(1).tassoResoPercento()).isEqualByComparingTo("1.50");
        assertThat(righe.get(2).pezziResi()).isZero();
        assertThat(righe.get(2).tassoResoPercento()).isNull();
        assertThat(righe.get(3).pezziVenduti()).isZero();
    }

    @Test
    void laPercentualeHaDueDecimaliENonDivideperZero() {
        assertThat(AssortimentoService.percentuale(1, 3L)).isEqualByComparingTo("33.33");
        assertThat(AssortimentoService.percentuale(5, 0L)).isNull();
        assertThat(AssortimentoService.percentuale(5, null)).isNull();
    }
}
