package io.github.auticad.retail.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * Risposte 401 e 403 delle API nello stesso formato problem+json (RFC 9457) degli altri errori,
 * così il front-end le legge con lo stesso codice. Le pagine Thymeleaf invece portano al login.
 */
public final class ProblemResponses {

    private ProblemResponses() {
    }

    /** 401: nessuna credenziale valida. */
    public static AuthenticationEntryPoint unauthorized() {
        return (request, response, ex) -> write(response, HttpServletResponse.SC_UNAUTHORIZED, "Accesso richiesto",
                "Effettua l'accesso o usa una chiave tecnica valida.");
    }

    /** 403: credenziali valide, ruolo insufficiente o token CSRF mancante. */
    public static AccessDeniedHandler forbidden() {
        return (request, response, ex) -> write(response, HttpServletResponse.SC_FORBIDDEN, "Accesso negato",
                csrfMissing(request) ? "Token CSRF mancante o non valido: ricarica la pagina e riprova."
                        : "Il tuo ruolo non consente questa operazione.");
    }

    static void write(HttpServletResponse response, int status, String title, String detail) throws IOException {
        response.setStatus(status);
        response.setContentType("application/problem+json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        // Testi fissi senza virgolette: il JSON si può comporre senza una libreria
        response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"" + title + "\",\"status\":" + status
                + ",\"detail\":\"" + detail + "\"}");
    }

    private static boolean csrfMissing(HttpServletRequest request) {
        String method = request.getMethod();
        boolean unsafe = !("GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method));
        return unsafe && request.getHeader("X-XSRF-TOKEN") == null && request.getParameter("_csrf") == null;
    }
}
