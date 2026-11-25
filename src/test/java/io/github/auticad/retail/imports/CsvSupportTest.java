package io.github.auticad.retail.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Fase 8: numeri con la virgola, codifica e righe dei file dei negozi. */
class CsvSupportTest {

    @ParameterizedTest(name = "\"{0}\" = {1}")
    @CsvSource(delimiter = '|', textBlock = """
            12,50   | 12.50
            7       | 7.00
            0,5     | 0.50
            1234567 | 1234567.00
            """)
    void decimaliConLaVirgola(String text, String expected) {
        assertThat(CsvSupport.parseDecimal(text)).isEqualByComparingTo(expected);
    }

    @ParameterizedTest(name = "\"{0}\" non è un importo")
    @ValueSource(strings = {"12.50", "1.234,50", "12,505", "-3,00", "abc", "", "12345678"})
    void importiRifiutati(String text) {
        assertThat(CsvSupport.parseDecimal(text)).isNull();
    }

    @Test
    void bomTolteEUtf8Rigoroso() throws Exception {
        byte[] withBom = "﻿ora;ingressi\r\n9;10\r\n".getBytes(StandardCharsets.UTF_8);
        assertThat(CsvSupport.lines(CsvSupport.decode(withBom))).containsExactly("ora;ingressi", "9;10");
        // "città" salvato in Windows-1252 invece che in UTF-8: la à non è una sequenza UTF-8 valida
        byte[] latin = {'c', 'i', 't', 't', (byte) 0xE0};
        assertThatThrownBy(() -> CsvSupport.decode(latin)).isInstanceOf(CharacterCodingException.class);
    }

    @Test
    void dataEOraRigorose() {
        assertThat(CsvSupport.parseDateTime("2026-11-24 10:15:32")).isNotNull();
        assertThat(CsvSupport.parseDateTime("2026-04-31 10:00:00")).isNull();
        assertThat(CsvSupport.parseDateTime("24/11/2026 10:15")).isNull();
        assertThat(CsvSupport.formatDecimal(new java.math.BigDecimal("3.5"))).isEqualTo("3,50");
    }
}
