package io.github.auticad.retail.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import io.github.auticad.retail.dto.ProvinceResponse;
import org.junit.jupiter.api.Test;

/** Patch 7.1: l'elenco chiuso letto da geo/province-it.csv. */
class ItalianProvincesTest {

    @Test
    void elencoCompletoDi110Sigle() {
        assertThat(ItalianProvinces.all()).hasSize(110);
    }

    @Test
    void sigleDelRiordinoDellaSardegna() {
        // D.P.R. 183/2026: nuove OG, OT, VS; SU passa a Sulcis Iglesiente
        assertThat(ItalianProvinces.all())
                .filteredOn(p -> List.of("OG", "OT", "VS", "SU").contains(p.code()))
                .extracting(ProvinceResponse::name)
                .containsExactlyInAnyOrder("Ogliastra", "Gallura Nord-Est Sardegna", "Medio Campidano",
                        "Sulcis Iglesiente");
    }

    @Test
    void sigleInesistentiOSbagliateRifiutate() {
        assertThat(ItalianProvinces.isValid("mb")).isTrue();  // il repository la salva in maiuscolo
        assertThat(ItalianProvinces.isValid(" MI ")).isTrue();
        assertThat(List.of("XX", "12", "M", "MBX", "", "CI")).noneMatch(ItalianProvinces::isValid);
        assertThat(ItalianProvinces.isValid(null)).isFalse();
    }

    @Test
    void ordineAlfabeticoPerNome() {
        List<ProvinceResponse> tutte = ItalianProvinces.all();
        assertThat(tutte.getFirst().name()).isEqualTo("Agrigento");
        assertThat(tutte.getLast().name()).isEqualTo("Viterbo");
    }
}
