package io.github.auticad.retail.report;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

/** Immagine a tre pannelli: stesse dimensioni della sintesi, anche quando mancano i dati. */
class EveningBlockRendererTest {

    @Test
    void disegnaITrePannelli() throws IOException {
        BufferedImage immagine = disegna(EveningBlockDati.completi(), "blocco-serale.png");

        assertThat(immagine.getWidth()).isEqualTo(1280);
        assertThat(immagine.getHeight()).isEqualTo(720);
        // intestazione blu di Tabler e, al centro di ogni terzo, il fondo bianco del pannello
        assertThat(immagine.getRGB(5, 5) & 0xFFFFFF).isEqualTo(0x206BC4);
        for (int x : new int[] {40, 450, 860}) {
            assertThat(immagine.getRGB(x, 660) & 0xFFFFFF).as("pannello a x=%d", x).isEqualTo(0xFFFFFF);
        }
    }

    @Test
    void senzaDatiDisegnaComunqueLImmagine() throws IOException {
        BufferedImage immagine = disegna(EveningBlockDati.vuoti(), "blocco-serale-vuoto.png");

        assertThat(immagine.getWidth()).isEqualTo(1280);
        assertThat(immagine.getHeight()).isEqualTo(720);
    }

    /** L'immagine resta in target/ per poterla guardare. */
    private static BufferedImage disegna(EveningBlock dati, String nome) throws IOException {
        byte[] png = EveningBlockRenderer.png(dati);
        Files.createDirectories(Path.of("target"));
        Files.write(Path.of("target", nome), png);
        return ImageIO.read(new ByteArrayInputStream(png));
    }
}
