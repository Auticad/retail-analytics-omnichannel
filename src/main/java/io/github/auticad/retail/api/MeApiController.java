package io.github.auticad.retail.api;

import java.util.List;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.auticad.retail.dto.MeResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Utente", description = "Utente collegato e ruoli")
public class MeApiController {

    @GetMapping("/me")
    @Operation(summary = "Utente collegato e ruoli; per un visitatore anonimo authenticated = false")
    public MeResponse me() {
        // Letto dal contesto e non come parametro: così non compare nel contratto OpenAPI
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken
                || !authentication.isAuthenticated()) {
            return new MeResponse(false, "", List.of());
        }
        List<String> roles = authentication.getAuthorities().stream()
                .map(a -> a.getAuthority())
                .filter(a -> a.startsWith("ROLE_"))
                .map(a -> a.substring("ROLE_".length()))
                .sorted()
                .toList();
        return new MeResponse(true, authentication.getName(), roles);
    }
}
