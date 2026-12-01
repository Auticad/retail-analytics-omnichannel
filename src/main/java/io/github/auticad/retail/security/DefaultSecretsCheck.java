package io.github.auticad.retail.security;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Segreti rimasti ai valori predefiniti scritti nel repository (revisione di sicurezza del 30/11).
 *
 * <p>Il segreto HMAC dei pagamenti e la password del database hanno un valore di sviluppo, utile per partire
 * subito ma noto a chiunque legga il codice. Con i soli profili {@code dev} e {@code test} l'applicazione parte
 * e scrive un avviso nel log; con qualunque altro profilo si ferma all'avvio con un messaggio che dice cosa
 * impostare. Meglio non partire che accettare pagamenti firmati con un segreto pubblico.
 */
@Component
public class DefaultSecretsCheck {

    private static final Logger log = LoggerFactory.getLogger(DefaultSecretsCheck.class);

    /** Valori predefiniti di application.properties e compose.yaml. */
    static final String DEFAULT_PAYMENT_SECRET = "dev-secret-cambiami";
    static final String DEFAULT_DB_PASSWORD = "retail";

    /** Profili in cui un valore predefinito produce solo un avviso. */
    static final Set<String> DEVELOPMENT_PROFILES = Set.of("dev", "test");

    public DefaultSecretsCheck(Environment environment) {
        List<String> defaults = defaultsInUse(
                environment.getProperty("retail.payment.secret", DEFAULT_PAYMENT_SECRET),
                environment.getProperty("spring.datasource.password", ""));
        if (defaults.isEmpty()) {
            return;
        }
        List<String> profiles = effectiveProfiles(environment.getActiveProfiles(), environment.getDefaultProfiles());
        String message = "Segreti con il valore predefinito del repository: " + String.join(", ", defaults)
                + ". Impostali in config/local-secrets.properties o con le variabili d'ambiente (profili: " + profiles + ").";
        if (isDevelopment(profiles)) {
            log.warn("{} Ammesso solo in sviluppo.", message);
        } else {
            throw new IllegalStateException(message + " Fuori dai profili dev e test l'applicazione non parte.");
        }
    }

    /** Nomi delle impostazioni ancora al valore predefinito, con la variabile che le sostituisce. */
    static List<String> defaultsInUse(String paymentSecret, String dbPassword) {
        List<String> found = new ArrayList<>();
        if (paymentSecret == null || paymentSecret.isBlank() || DEFAULT_PAYMENT_SECRET.equals(paymentSecret)) {
            found.add("retail.payment.secret (PAYMENT_SECRET)");
        }
        if (DEFAULT_DB_PASSWORD.equals(dbPassword)) {
            found.add("spring.datasource.password (DB_PASSWORD)");
        }
        return found;
    }

    /** Profili attivi; se non ce ne sono, quelli predefiniti (spring.profiles.default=dev). */
    static List<String> effectiveProfiles(String[] active, String[] defaults) {
        return Arrays.asList(active.length > 0 ? active : defaults);
    }

    /** Sviluppo solo se tutti i profili sono di sviluppo: "dev,prod" non basta per essere indulgenti. */
    static boolean isDevelopment(List<String> profiles) {
        return !profiles.isEmpty() && DEVELOPMENT_PROFILES.containsAll(profiles);
    }
}
