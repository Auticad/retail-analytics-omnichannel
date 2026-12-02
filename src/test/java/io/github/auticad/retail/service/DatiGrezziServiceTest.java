package io.github.auticad.retail.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import io.github.auticad.retail.dto.RawColumn;
import io.github.auticad.retail.dto.RawPreview;
import io.github.auticad.retail.dto.RawTable;
import io.github.auticad.retail.repository.DatiGrezziRepository;
import io.github.auticad.retail.repository.DatiGrezziRepository.Colonna;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Fase 11-ter: elenco chiuso, limite, mascheramento dei dati personali e qualità delle colonne. */
@ExtendWith(MockitoExtension.class)
class DatiGrezziServiceTest {

    @Mock
    DatiGrezziRepository repository;

    @InjectMocks
    DatiGrezziService service;

    private void utenti() {
        given(repository.tabelle()).willReturn(List.of(new RawTable("thelook", "users", 95_000)));
        given(repository.colonne("thelook", "users")).willReturn(List.of(new Colonna("id", "int"),
                new Colonna("first_name", "varchar"), new Colonna("email", "varchar"), new Colonna("city", "varchar"),
                new Colonna("latitude", "double")));
        given(repository.chiavePrimaria("thelook", "users")).willReturn(List.of("id"));
        given(repository.righe(org.mockito.ArgumentMatchers.eq("thelook"), org.mockito.ArgumentMatchers.eq("users"),
                anyList(), anyList(), anyInt())).willAnswer(i -> {
                    List<List<String>> righe = new ArrayList<>();
                    righe.add(new ArrayList<>(Arrays.asList("1", "Timothy", "timothy@example.net", null, "-9.94")));
                    righe.add(new ArrayList<>(Arrays.asList("2", "Elizabeth", "senza-chiocciola", "Rome", "41.90")));
                    return righe;
                });
    }

    @Test
    void alManagerIDatiPersonaliArrivanoMascherati() {
        utenti();

        RawPreview anteprima = service.anteprima("thelook", "users", 100, true, "manager");

        assertThat(anteprima.columns()).extracting(RawColumn::masked).containsExactly(false, true, true, false, true);
        assertThat(anteprima.rows().get(0)).containsExactly("1", "T.", "t***@example.net", null, "•••");
        assertThat(anteprima.rows().get(1)).containsExactly("2", "E.", "•••", "Rome", "•••");
        assertThat(anteprima.estimatedRows()).isEqualTo(95_000);
    }

    @Test
    void lAmministratoreVedeTuttoInChiaro() {
        utenti();

        RawPreview anteprima = service.anteprima("thelook", "users", 100, false, "admin");

        assertThat(anteprima.columns()).extracting(RawColumn::masked).containsOnly(false);
        assertThat(anteprima.rows().get(0)).containsExactly("1", "Timothy", "timothy@example.net", null, "-9.94");
    }

    @Test
    void laQualitaDellaColonnaContaIValoriVuoti() {
        utenti();

        RawPreview anteprima = service.anteprima("thelook", "users", 100, true, "manager");

        assertThat(anteprima.columns().get(3).emptyPercent()).isEqualTo(50.0);
        assertThat(anteprima.columns().get(0).emptyPercent()).isEqualTo(0.0);
        assertThat(DatiGrezziService.percentualeVuoti(List.of(), 0)).isNull();
    }

    @Test
    void unaTabellaFuoriElencoOUnLimiteFuoriMisuraSonoRifiutati() {
        given(repository.tabelle()).willReturn(List.of(new RawTable("thelook", "users", 1)));

        assertThatThrownBy(() -> service.anteprima("thelook", "users`; DROP TABLE users; --", 100, true, "x"))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("Tabella non disponibile");
        assertThatThrownBy(() -> service.anteprima("mysql", "user", 100, false, "x"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.anteprima("thelook", "users", 101, false, "x"))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("da 1 a 100");
        assertThatThrownBy(() -> service.anteprima("thelook", "users", 0, false, "x"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void lePosizioniGeograficheSonoRiservateSoloPerLePersone() {
        assertThat(DatiGrezziService.riservata("users", "latitude")).isTrue();
        assertThat(DatiGrezziService.riservata("distribution_centers", "latitude")).isFalse();
        assertThat(DatiGrezziService.riservata("events", "IP_ADDRESS")).isTrue();
        assertThat(DatiGrezziService.riservata("store", "city")).isFalse();
        assertThat(DatiGrezziService.maschera("email", null)).isNull();
    }
}
