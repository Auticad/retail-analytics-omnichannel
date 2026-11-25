package io.github.auticad.retail.web;

import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Mette a disposizione di ogni pagina Thymeleaf l'utente collegato e i suoi ruoli: la barra mostra solo le voci
 * consentite e il pulsante "Esci". Thymeleaf 3.1 non espone più #request, quindi passano dal modello.
 */
@ControllerAdvice(basePackageClasses = CurrentUserAdvice.class)
public class CurrentUserAdvice {

    @ModelAttribute("utente")
    public String utente() {
        Authentication auth = current();
        return auth == null ? null : auth.getName();
    }

    @ModelAttribute("ruoli")
    public Set<String> ruoli() {
        Authentication auth = current();
        if (auth == null) {
            return Set.of();
        }
        return auth.getAuthorities().stream()
                .map(a -> a.getAuthority())
                .filter(a -> a.startsWith("ROLE_"))
                .map(a -> a.substring("ROLE_".length()))
                .collect(Collectors.toUnmodifiableSet());
    }

    private static Authentication current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null || auth instanceof AnonymousAuthenticationToken || !auth.isAuthenticated() ? null : auth;
    }
}
