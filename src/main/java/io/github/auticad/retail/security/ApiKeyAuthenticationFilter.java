package io.github.auticad.retail.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Autenticazione dei sistemi esterni con una chiave tecnica, una per sistema e revocabile togliendola
 * dalla configurazione.
 *
 * <ul>
 *   <li>Intestazione X-API-Key: il modo normale (n8n, script della demo).</li>
 *   <li>Parametro api_key, solo per le richieste GET: serve a Power BI, che con le credenziali
 *       "Chiave API Web" conserva la chiave nelle credenziali e non nel file .pbix.</li>
 * </ul>
 * Una chiave presente ma sbagliata produce subito un 401: la richiesta non prosegue con la sessione
 * del browser. Per questo le richieste con chiave possono essere escluse dal controllo CSRF.
 * La chiave vale solo per la richiesta corrente: nessuna sessione viene creata.
 */
public class ApiKeyAuthenticationFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-API-Key";
    public static final String PARAMETER = "api_key";

    /** Sistema → impronta SHA-256 della sua chiave. Il confronto avviene sulle impronte, a tempo costante. */
    private final Map<String, byte[]> digests = new HashMap<>();

    public ApiKeyAuthenticationFilter(Map<String, String> keysBySystem) {
        keysBySystem.forEach((system, key) -> digests.put(system, sha256(key)));
    }

    /** Vero se la richiesta porta una chiave, giusta o sbagliata. */
    public static boolean carriesApiKey(HttpServletRequest request) {
        return request.getHeader(HEADER) != null || request.getParameter(PARAMETER) != null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String key = request.getHeader(HEADER);
        String parameter = request.getParameter(PARAMETER);
        if (key == null && parameter != null) {
            if (!"GET".equals(request.getMethod())) {
                ProblemResponses.write(response, HttpServletResponse.SC_UNAUTHORIZED, "Chiave non accettata",
                        "Il parametro api_key vale solo per le richieste GET: usa l'intestazione X-API-Key.");
                return;
            }
            key = parameter;
        }
        if (key == null) {
            chain.doFilter(request, response);
            return;
        }

        String system = find(key);
        if (system == null) {
            ProblemResponses.write(response, HttpServletResponse.SC_UNAUTHORIZED, "Chiave non valida",
                    "La chiave tecnica non corrisponde a nessun sistema configurato.");
            return;
        }

        List<SimpleGrantedAuthority> authorities = Roles.API_KEYS.getOrDefault(system, List.of()).stream()
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                .toList();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated("system:" + system, null, authorities));
        SecurityContextHolder.setContext(context);
        try {
            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private String find(String key) {
        byte[] candidate = sha256(key);
        String found = null;
        // Nessuna uscita anticipata: il tempo non dipende da quale chiave corrisponde
        for (Map.Entry<String, byte[]> entry : digests.entrySet()) {
            if (MessageDigest.isEqual(candidate, entry.getValue())) {
                found = entry.getKey();
            }
        }
        return found;
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 non disponibile", e);
        }
    }
}
