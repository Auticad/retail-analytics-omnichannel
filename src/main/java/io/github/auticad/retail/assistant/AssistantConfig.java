package io.github.auticad.retail.assistant;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Fase 11: proprietà dell'assistente e orologio con il fuso dei negozi. */
@Configuration
@EnableConfigurationProperties({AssistantProperties.class, FontiEsterneProperties.class})
public class AssistantConfig {

    /** "Ieri" e "oggi" si contano sul fuso di Roma, come nel ciclo serale di n8n. */
    public static final ZoneId ZONA = ZoneId.of("Europe/Rome");

    /** Un bean, e non LocalDate.now() sparso nel codice: nei test si sostituisce con un orologio fermo. */
    @Bean
    Clock assistantClock() {
        return Clock.system(ZONA);
    }
}
