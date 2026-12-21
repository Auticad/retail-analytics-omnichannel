package io.github.auticad.retail.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Fase 15: l'interruttore delle fonti esterne è spento per impostazione predefinita e spento non lascia passare nulla. */
class FontiEsterneFlagTest {

    @Test
    void aFlagSpentoLaModalitaWebNonVaAvantiENonLasciaSpazioAUnaSpesa() {
        FontiEsterneProperties spento = new FontiEsterneProperties(false, 20, Duration.ofSeconds(8), 7, 2);
        assertThatThrownBy(spento::richiediAttive).isInstanceOf(AssistantUnavailableException.class)
                .hasMessageContaining("spenta").hasMessageContaining("retail.assistant.fonti-esterne.attive");
    }

    @Test
    void aFlagAccesoPassa() {
        FontiEsterneProperties acceso = new FontiEsterneProperties(true, 20, Duration.ofSeconds(8), 7, 2);
        assertThatCode(acceso::richiediAttive).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/application.properties", "/application-prod.properties"})
    void ilFileDelRepositoryNonPortaMaiIlFlagAcceso(String risorsa) throws IOException {
        Properties proprieta = new Properties();
        try (InputStream in = getClass().getResourceAsStream(risorsa)) {
            assertThat(in).isNotNull();
            proprieta.load(new java.io.InputStreamReader(in, StandardCharsets.UTF_8));
        }
        assertThat(proprieta.getProperty("retail.assistant.fonti-esterne.attive")).isEqualTo("false");
        assertThat(proprieta.getProperty("spring.ai.openai.chat.model", "gpt-6-luna")).isEqualTo("gpt-6-luna");
    }

    @Test
    void illimiteDi20RichiesteEIl7GiorniDiMeteoSonoNelFileDelleProprieta() throws IOException {
        Properties proprieta = new Properties();
        try (InputStream in = getClass().getResourceAsStream("/application.properties")) {
            proprieta.load(new java.io.InputStreamReader(in, StandardCharsets.UTF_8));
        }
        assertThat(proprieta.getProperty("retail.assistant.fonti-esterne.max-chiamate-al-giorno")).isEqualTo("20");
        assertThat(proprieta.getProperty("retail.assistant.fonti-esterne.max-giorni-meteo")).isEqualTo("7");
    }
}
