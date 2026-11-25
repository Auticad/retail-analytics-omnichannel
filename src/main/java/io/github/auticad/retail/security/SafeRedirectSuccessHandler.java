package io.github.auticad.retail.security;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;

/**
 * Dopo il login torna alla pagina indicata nel parametro "redirect" (lo usa l'app React: /app/omnicanale),
 * altrimenti alla pagina Thymeleaf che aveva chiesto il login, altrimenti alla pagina iniziale del ruolo:
 * dashboard per MANAGER e ADMIN, cassa per CASSA.
 * Accetta solo percorsi interni: "//sito.com" o "https://..." porterebbero l'utente fuori (open redirect).
 */
public class SafeRedirectSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {

    public SafeRedirectSuccessHandler() {
        setDefaultTargetUrl("/");
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws ServletException, IOException {
        String target = request.getParameter("redirect");
        if (isSafe(target)) {
            clearAuthenticationAttributes(request);
            getRedirectStrategy().sendRedirect(request, response, target);
            return;
        }
        super.onAuthenticationSuccess(request, response, authentication);
    }

    @Override
    protected String determineTargetUrl(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) {
        boolean seesDashboard = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_" + Roles.MANAGER) || a.getAuthority().equals("ROLE_" + Roles.ADMIN));
        return seesDashboard ? "/" : "/app/shop";
    }

    static boolean isSafe(String target) {
        return target != null
                && target.startsWith("/")
                && !target.startsWith("//")
                && !target.contains("\\")
                && !target.contains("://")
                && target.length() <= 200;
    }
}
