package io.github.auticad.retail.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Attività pianificate dentro l'applicazione. Per ora una sola: l'aggiornamento mattutino di giacenze e resi
 * (DatiAssortimento, fase 11-bis). Il ciclo serale resta in n8n.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class SchedulingConfig {
}
