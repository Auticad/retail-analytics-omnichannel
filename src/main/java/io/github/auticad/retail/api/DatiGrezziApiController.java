package io.github.auticad.retail.api;

import java.util.List;

import io.github.auticad.retail.dto.RawPreview;
import io.github.auticad.retail.dto.RawTable;
import io.github.auticad.retail.security.Roles;
import io.github.auticad.retail.service.DatiGrezziService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Fase 11-ter: dati grezzi delle tabelle, per MANAGER e ADMIN (regola in SecurityConfig).
 * Il manager riceve i dati personali mascherati; l'amministratore li vede in chiaro.
 */
@RestController
@RequestMapping("/api/v1/raw")
@Tag(name = "Dati grezzi", description = "Prime righe delle tabelle, come l'anteprima di Power Query")
public class DatiGrezziApiController {

    private final DatiGrezziService service;

    public DatiGrezziApiController(DatiGrezziService service) {
        this.service = service;
    }

    @GetMapping("/tables")
    @Operation(summary = "Tabelle consultabili dello schema dell'applicazione e dello schema thelook")
    public List<RawTable> tables() {
        return service.tabelle();
    }

    @GetMapping("/tables/{schema}/{table}")
    @Operation(summary = "Prime righe di una tabella (al massimo 100), con tipo e valori vuoti per colonna; "
            + "dati personali mascherati per chi non è ADMIN")
    public RawPreview preview(@PathVariable String schema, @PathVariable String table,
                              @RequestParam(defaultValue = "100") int limit, Authentication authentication) {
        boolean admin = authentication.getAuthorities().stream()
                .anyMatch(a -> ("ROLE_" + Roles.ADMIN).equals(a.getAuthority()));
        return service.anteprima(schema, table, limit, !admin, authentication.getName());
    }
}
