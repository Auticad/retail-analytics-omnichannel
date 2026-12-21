package io.github.auticad.retail.api;

import java.time.LocalDate;

import io.github.auticad.retail.assistant.AssistantService;
import io.github.auticad.retail.assistant.DailySummaryService;
import io.github.auticad.retail.assistant.Richiedente;
import io.github.auticad.retail.dto.AskRequest;
import io.github.auticad.retail.dto.AskResponse;
import io.github.auticad.retail.dto.DailySummaryResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Fase 11: assistente KPI. Le regole di accesso sono in SecurityConfig: domande solo MANAGER,
 * commento del giorno anche per i sistemi in lettura (n8n).
 */
@RestController
@RequestMapping("/api/v1/assistant")
@Tag(name = "Assistente", description = "Assistente KPI con Spring AI: domande sui KPI e commento del giorno")
public class AssistantApiController {

    private final AssistantService assistant;
    private final DailySummaryService dailySummary;

    public AssistantApiController(AssistantService assistant, DailySummaryService dailySummary) {
        this.assistant = assistant;
        this.dailySummary = dailySummary;
    }

    @PostMapping("/ask")
    @Operation(summary = "Risponde a una domanda con gli strumenti KPI in sola lettura, in modalità KPI (predefinita), "
            + "ESTESO o WEB (chat di prova con fonti esterne, registrata nel registro d'uso); 503 se il modello non è "
            + "disponibile o, in modalità WEB, se l'interruttore delle fonti esterne è spento")
    public AskResponse ask(@Valid @RequestBody AskRequest request, Authentication autenticazione) {
        return assistant.ask(request.question(), request.modalita(), richiedente(request, autenticazione));
    }

    /**
     * Fase 15: chi chiede, per il registro d'uso della modalità WEB. Il ruolo c'è sempre; il nome utente solo con il
     * consenso esplicito della persona.
     */
    static Richiedente richiedente(AskRequest request, Authentication autenticazione) {
        if (autenticazione == null) {
            return Richiedente.SCONOSCIUTO;
        }
        String ruolo = autenticazione.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("ROLE_")).map(a -> a.substring("ROLE_".length())).sorted().findFirst()
                .orElse("SCONOSCIUTO");
        return new Richiedente(ruolo, request.consensoRegistro() ? autenticazione.getName() : null);
    }

    @GetMapping("/daily-summary")
    @Operation(summary = "Commento di 3-5 frasi sui KPI di un giorno concluso (default ieri), con controllo dei numeri")
    public DailySummaryResponse dailySummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return dailySummary.riepilogo(date);
    }
}
