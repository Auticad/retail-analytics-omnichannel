package io.github.auticad.retail.security;

import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Credenziali lette da config/local-secrets.properties o da variabili d'ambiente, mai dal repository.
 *
 * <pre>
 * retail.security.users.admin=...        RETAIL_SECURITY_USERS_ADMIN
 * retail.security.users.manager=...      RETAIL_SECURITY_USERS_MANAGER
 * retail.security.users.cassa=...        RETAIL_SECURITY_USERS_CASSA
 * retail.security.api-keys.powerbi=...   RETAIL_SECURITY_APIKEYS_POWERBI
 * retail.security.api-keys.n8n=...       RETAIL_SECURITY_APIKEYS_N8N
 * retail.security.api-keys.demo=...      RETAIL_SECURITY_APIKEYS_DEMO
 * </pre>
 *
 * @param users   nome utente (admin, manager, cassa) → password, in chiaro o già codificata ({bcrypt}...)
 * @param apiKeys sistema (powerbi, n8n, demo) → chiave tecnica
 */
@ConfigurationProperties("retail.security")
public record SecurityProperties(Map<String, String> users, Map<String, String> apiKeys) {

    public SecurityProperties {
        users = users == null ? Map.of() : Map.copyOf(users);
        apiKeys = apiKeys == null ? Map.of() : Map.copyOf(apiKeys);
    }
}
