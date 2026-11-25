package io.github.auticad.retail.dto;

import java.util.List;

/**
 * Chi sta usando l'applicazione. Per un visitatore anonimo authenticated = false, username vuoto e nessun ruolo:
 * il front-end decide così quali voci di menu mostrare. Le autorizzazioni vere restano sul server.
 *
 * @param roles ruoli senza prefisso: ADMIN, MANAGER, CASSA (SYSTEM_READ per una chiave tecnica)
 */
public record MeResponse(boolean authenticated, String username, List<String> roles) {
}
