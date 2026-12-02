package io.github.auticad.retail.security;

import java.util.List;
import java.util.Map;

/**
 * Ruoli dell'applicazione. Spring Security li conserva con il prefisso "ROLE_" (ROLE_ADMIN...):
 * hasRole("ADMIN") e hasAnyRole(...) lo aggiungono da soli.
 *
 * <ul>
 *   <li>ADMIN: anagrafiche (negozi), import dei file, tutto ciò che può fare un MANAGER</li>
 *   <li>MANAGER: dashboard e KPI, cassa</li>
 *   <li>CASSA: vendite in negozio</li>
 *   <li>SYSTEM_READ, SYSTEM_IMPORT: sistemi esterni con chiave tecnica (Power BI, n8n, demo)</li>
 * </ul>
 */
public final class Roles {

    public static final String ADMIN = "ADMIN";
    public static final String MANAGER = "MANAGER";
    public static final String CASSA = "CASSA";
    public static final String SYSTEM_READ = "SYSTEM_READ";
    public static final String SYSTEM_IMPORT = "SYSTEM_IMPORT";

    /** Ruolo di ogni utente previsto: il nome utente coincide con il ruolo, in minuscolo. */
    public static final Map<String, String> USERS = Map.of("admin", ADMIN, "manager", MANAGER, "cassa", CASSA);

    /** Permessi di ogni chiave tecnica: Power BI e la demo leggono, n8n legge e importa (fase 8). */
    public static final Map<String, List<String>> API_KEYS = Map.of(
            "powerbi", List.of(SYSTEM_READ),
            "demo", List.of(SYSTEM_READ),
            "n8n", List.of(SYSTEM_READ, SYSTEM_IMPORT));

    // Gruppi usati nelle regole di SecurityConfig
    public static final String[] STORE_STAFF = {CASSA, MANAGER, ADMIN};
    public static final String[] STORE_STAFF_OR_SYSTEM = {CASSA, MANAGER, ADMIN, SYSTEM_READ};
    public static final String[] KPI_READERS = {MANAGER, ADMIN, SYSTEM_READ};
    /** Fase 8: chi carica i file dei negozi e chi ne consulta il registro. */
    public static final String[] IMPORTERS = {ADMIN, SYSTEM_IMPORT};
    public static final String[] IMPORT_READERS = {MANAGER, ADMIN, SYSTEM_IMPORT};
    /** Fase 11: il commento del giorno lo legge il manager e lo chiede n8n con la chiave di lettura. */
    public static final String[] DAILY_SUMMARY_READERS = {MANAGER, SYSTEM_READ};
    /** Fase 11-ter: pagina Dati grezzi; il manager vede i dati personali mascherati. */
    public static final String[] RAW_DATA_READERS = {MANAGER, ADMIN};

    private Roles() {
    }
}
