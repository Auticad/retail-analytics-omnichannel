package io.github.auticad.retail.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Fase 8: il nome del file dice tipo, negozio e giorno. */
class StoreFileNameTest {

    @Test
    void tipoNegozioEGiornoDalNome() {
        StoreFileName name = StoreFileName.parse("vendite_MI01_20261124.csv");
        assertThat(name.type()).isEqualTo(ImportFileType.VENDITE);
        assertThat(name.storeCode()).isEqualTo("MI01");
        assertThat(name.date()).isEqualTo(LocalDate.of(2026, 11, 24));
        assertThat(name.fileName()).isEqualTo("vendite_MI01_20261124.csv");
    }

    @Test
    void maiuscoleEMinuscoleNormalizzate() {
        StoreFileName name = StoreFileName.parse("Ingressi_mb02_20261124.csv");
        assertThat(name.type()).isEqualTo(ImportFileType.INGRESSI);
        assertThat(name.fileName()).isEqualTo("ingressi_MB02_20261124.csv");
    }

    @ParameterizedTest(name = "\"{0}\" rifiutato")
    @ValueSource(strings = {"vendite_MI01.csv", "vendite-MI01-20261124.csv", "vendite_MI01_2026112.csv",
            "vendite_MI01_20261124.txt", "../vendite_MI01_20261124.csv", "vendite_MI 01_20261124.csv", ""})
    void nomiNonValidi(String fileName) {
        assertThatThrownBy(() -> StoreFileName.parse(fileName)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void tipoSconosciutoEDataInesistente() {
        assertThatThrownBy(() -> StoreFileName.parse("resi_MI01_20261124.csv"))
                .hasMessageContaining("Tipo di file sconosciuto");
        assertThatThrownBy(() -> StoreFileName.parse("vendite_MI01_20261131.csv"))
                .hasMessageContaining("Data non valida");
    }
}
