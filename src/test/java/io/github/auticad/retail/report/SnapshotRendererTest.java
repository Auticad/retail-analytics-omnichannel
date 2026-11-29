package io.github.auticad.retail.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import javax.imageio.ImageIO;

import io.github.auticad.retail.assistant.FattiDiProvaPubblici;
import io.github.auticad.retail.dto.DistrictSales;
import io.github.auticad.retail.dto.MonthlySales;
import org.junit.jupiter.api.Test;

/** Il disegno della sintesi: un PNG valido delle dimensioni attese, anche senza vendite e senza schermo. */
class SnapshotRendererTest {

    static {
        // Come fa Spring Boot all'avvio: grafica senza schermo
        System.setProperty("java.awt.headless", "true");
    }

    static final LocalDate GIORNO = LocalDate.of(2026, 11, 26);

    static final List<MonthlySales> MESI = List.of(
            new MonthlySales("2026-10", new BigDecimal("250000"), new BigDecimal("102000"), 9000, new BigDecimal("246000")),
            new MonthlySales("2026-11", new BigDecimal("201500"), new BigDecimal("83000"), 7400, new BigDecimal("252000")));

    static final List<DistrictSales> DISTRETTI = List.of(
            new DistrictSales("Milano e Brianza", "Rossi", 5, new BigDecimal("21450.10"), new BigDecimal("8800"), new BigDecimal("41.0")),
            new DistrictSales("Piemonte", "Verdi", 3, new BigDecimal("12770.00"), new BigDecimal("5300"), new BigDecimal("41.5")));

    @Test
    void produceUnPng1280x720ConLIntestazioneBlu() throws Exception {
        DailySnapshot dati = new DailySnapshot(GIORNO, FattiDiProvaPubblici.giovedi(), MESI, new BigDecimal("80.0"),
                DISTRETTI, LocalDateTime.of(2026, 11, 27, 19, 5));

        byte[] png = SnapshotRenderer.png(dati);

        // Firma dei file PNG: 0x89 'P' 'N' 'G'
        assertThat(png).startsWith((byte) 0x89, (byte) 'P', (byte) 'N', (byte) 'G');
        BufferedImage immagine = ImageIO.read(new ByteArrayInputStream(png));
        assertThat(immagine.getWidth()).isEqualTo(SnapshotRenderer.LARGHEZZA);
        assertThat(immagine.getHeight()).isEqualTo(SnapshotRenderer.ALTEZZA);
        assertThat(immagine.getRGB(5, 5) & 0xFFFFFF).isEqualTo(0x206BC4);
        assertThat(png.length).isBetween(10_000, 1_000_000);
    }

    @Test
    void unGiornoSenzaVenditeSiDisegnaComunque() {
        DailySnapshot dati = new DailySnapshot(GIORNO, FattiDiProvaPubblici.senzaVendite(), List.of(), null,
                List.of(), LocalDateTime.of(2026, 11, 27, 19, 5));

        assertThat(SnapshotRenderer.png(dati)).isNotEmpty();
    }

    @Test
    void assiETestiInFormatoItaliano() {
        assertThat(SnapshotRenderer.scalaTonda(289_000)).isEqualTo(300_000);
        assertThat(SnapshotRenderer.scalaTonda(41_000)).isEqualTo(50_000);
        assertThat(SnapshotRenderer.compatto(75_000)).isEqualTo("75 k");
        assertThat(SnapshotRenderer.compatto(1_250_000)).isEqualTo("1,3 Mln");
        assertThat(SnapshotRenderer.euro(new BigDecimal("48210.35"))).isEqualTo("48.210,35");
        assertThat(SnapshotRenderer.segno(new BigDecimal("-4.2"))).isEqualTo("-4,2");
        assertThat(SnapshotRenderer.etichettaMese("2026-03")).isEqualTo("mar");
    }
}
