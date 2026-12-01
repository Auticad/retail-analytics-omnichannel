package io.github.auticad.retail.api;

import java.time.LocalDate;

import io.github.auticad.retail.assistant.AssistantService;
import io.github.auticad.retail.assistant.DailySummaryService;
import io.github.auticad.retail.dto.AskRequest;
import io.github.auticad.retail.dto.AskResponse;
import io.github.auticad.retail.dto.DailySummaryResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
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
    @Operation(summary = "Risponde a una domanda con gli strumenti KPI in sola lettura, in modalità KPI (predefinita) "
            + "o ESTESO; 503 se il modello non è disponibile")
    public AskResponse ask(@Valid @RequestBody AskRequest request) {
        return assistant.ask(request.question(), request.modalita());
    }

    @GetMapping("/daily-summary")
    @Operation(summary = "Commento di 3-5 frasi sui KPI di un giorno concluso (default ieri), con controllo dei numeri")
    public DailySummaryResponse dailySummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return dailySummary.riepilogo(date);
    }
}
