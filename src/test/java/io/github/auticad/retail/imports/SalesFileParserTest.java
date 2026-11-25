package io.github.auticad.retail.imports;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Fase 8: controlli formali del file delle vendite, riga per riga e scontrino per scontrino. */
class SalesFileParserTest {

    static final LocalDate DAY = LocalDate.of(2026, 11, 24);
    // EAN con cifra di controllo corretta
    static final String EAN = "2100000098002";
    static final String VALID = "42;1;2026-11-24 10:05:13;" + EAN + ";2;15,50;3,00;CONTANTI;C02";

    @Test
    void rigaValida() {
        SalesFileParser.Result result = SalesFileParser.parse(List.of(VALID), DAY, false);
        assertThat(result.rejections()).isEmpty();
        SalesRow row = result.rows().getFirst();
        assertThat(row.receipt()).isEqualTo("00042");
        assertThat(row.payment()).isEqualTo("CASH");
        assertThat(row.lineNumber()).isEqualTo(2);
        // 2 x 15,50 - 3,00 = 28,00, cioè 14,00 l'uno
        assertThat(row.amount()).isEqualByComparingTo("28.00");
        assertThat(row.unitPrice()).isEqualByComparingTo("14.00");
    }

    @ParameterizedTest(name = "{1}")
    @CsvSource(delimiter = '|', quoteCharacter = '"', textBlock = """
            42;1;2026-11-24 10:05:13;2100000098002;2;15,50;3,00;CONTANTI                     | Numero di colonne
            A42;1;2026-11-24 10:05:13;2100000098002;2;15,50;3,00;CONTANTI;C02                | Numero di scontrino
            42;0;2026-11-24 10:05:13;2100000098002;2;15,50;3,00;CONTANTI;C02                 | Numero di riga
            42;1;24/11/2026 10:05;2100000098002;2;15,50;3,00;CONTANTI;C02                    | Data e ora non valide
            42;1;2026-11-23 10:05:13;2100000098002;2;15,50;3,00;CONTANTI;C02                 | diversa da quella del file
            42;1;2026-11-24 10:05:13;210000009800;2;15,50;3,00;CONTANTI;C02                  | servono 13 cifre
            42;1;2026-11-24 10:05:13;2100000098003;2;15,50;3,00;CONTANTI;C02                 | cifra di controllo
            42;1;2026-11-24 10:05:13;2100000098002;-1;15,50;3,00;CONTANTI;C02                | i resi non sono gestiti
            42;1;2026-11-24 10:05:13;2100000098002;150;15,50;3,00;CONTANTI;C02               | fuori misura
            42;1;2026-11-24 10:05:13;2100000098002;2;15.50;3,00;CONTANTI;C02                 | Prezzo non valido
            42;1;2026-11-24 10:05:13;2100000098002;2;15,50;40,00;CONTANTI;C02                | superiore all'importo
            42;1;2026-11-24 10:05:13;2100000098002;2;15,50;3,00;BONIFICO;C02                 | Pagamento non valido
            42;1;2026-11-24 10:05:13;2100000098002;2;15,50;3,00;CONTANTI;CASSA2              | Cassa non valida
            """)
    void righeScartateConIlMotivo(String line, String reason) {
        SalesFileParser.Result result = SalesFileParser.parse(List.of(line), DAY, false);
        assertThat(result.rows()).isEmpty();
        assertThat(result.rejections()).singleElement()
                .satisfies(r -> assertThat(r.reason()).contains(reason.trim()));
    }

    @Test
    void scontrinoCoerenteERigheRipetute() {
        List<String> lines = List.of(
                VALID,
                "", // le righe vuote non contano
                "42;2;2026-11-24 10:05:13;" + EAN + ";1;9,90;0,00;CONTANTI;C02",
                "42;3;2026-11-24 10:07:00;" + EAN + ";1;9,90;0,00;CONTANTI;C02", // ora diversa
                "42;2;2026-11-24 10:05:13;" + EAN + ";1;9,90;0,00;CONTANTI;C02"); // riga ripetuta
        SalesFileParser.Result result = SalesFileParser.parse(lines, DAY, false);
        assertThat(result.rowsRead()).isEqualTo(4);
        assertThat(result.rows()).hasSize(2);
        assertThat(result.rejections()).extracting(SalesFileParser.Rejection::lineNumber).containsExactly(5, 6);
        assertThat(result.rejections().get(0).reason()).contains("diversi dalle altre righe");
        assertThat(result.rejections().get(1).reason()).contains("ripetuta");
    }

    @Test
    void negozioOnlineSoloCartaECassaWeb() {
        String online = "7;1;2026-11-24 22:05:13;" + EAN + ";1;15,50;0,00;CARTA;WEB";
        assertThat(SalesFileParser.parse(List.of(online), DAY, true).rejections()).isEmpty();
        assertThat(SalesFileParser.parse(List.of(online.replace("CARTA", "CONTANTI")), DAY, true).rejections())
                .singleElement().satisfies(r -> assertThat(r.reason()).contains("solo pagamenti con carta"));
        assertThat(SalesFileParser.parse(List.of(online), DAY, false).rejections())
                .singleElement().satisfies(r -> assertThat(r.reason()).contains("Cassa non valida"));
    }
}
