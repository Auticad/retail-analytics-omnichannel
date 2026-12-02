package io.github.auticad.retail.api;

import java.util.LinkedHashMap;
import java.util.Map;

import io.github.auticad.retail.assistant.AssistantUnavailableException;
import io.github.auticad.retail.service.BadRequestException;
import io.github.auticad.retail.service.ConflictException;
import io.github.auticad.retail.service.NotFoundException;
import io.github.auticad.retail.service.UnauthorizedException;
import io.github.auticad.retail.shop.PosTerminalException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Traduce le eccezioni in risposte RFC 9457 (application/problem+json), solo per i controller REST.
 * Estendere ResponseEntityExceptionHandler dà lo stesso formato anche agli errori standard di Spring MVC
 * (JSON malformato, parametro di tipo errato, metodo non ammesso...).
 */
@RestControllerAdvice(basePackageClasses = ApiExceptionHandler.class)
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(NotFoundException.class)
    ProblemDetail handleNotFound(NotFoundException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Risorsa non trovata");
        return problem;
    }

    @ExceptionHandler(UnauthorizedException.class)
    ProblemDetail handleUnauthorized(UnauthorizedException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, ex.getMessage());
        problem.setTitle("Richiesta non autorizzata");
        return problem;
    }

    @ExceptionHandler(BadRequestException.class)
    ProblemDetail handleBadRequest(BadRequestException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        problem.setTitle("Richiesta non valida");
        return problem;
    }

    @ExceptionHandler(ConflictException.class)
    ProblemDetail handleConflict(ConflictException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        problem.setTitle("Operazione non consentita");
        if (ex.getField() != null) {
            problem.setProperty("field", ex.getField());
        }
        return problem;
    }

    /**
     * Fase 12: la richiesta al terminale POS non è andata a buon fine. Il carrello è già stato chiuso (CANCELLED).
     * 503 con codice TERMINAL_UNREACHABLE se non risponde, 409 se è occupato, 502 se rifiuta il messaggio.
     */
    @ExceptionHandler(PosTerminalException.class)
    ProblemDetail handlePosTerminal(PosTerminalException ex) {
        HttpStatus status = switch (ex.kind()) {
            case UNREACHABLE -> HttpStatus.SERVICE_UNAVAILABLE;
            case BUSY -> HttpStatus.CONFLICT;
            case REFUSED -> HttpStatus.BAD_GATEWAY;
        };
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, ex.getMessage());
        problem.setTitle("Terminale POS non disponibile");
        problem.setProperty("code", ex.kind().code());
        return problem;
    }

    /** Fase 11: modello non disponibile (chiave mancante, limite giornaliero, rete, timeout). */
    @ExceptionHandler(AssistantUnavailableException.class)
    ProblemDetail handleAssistantUnavailable(AssistantUnavailableException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
        problem.setTitle("Assistente non disponibile");
        return problem;
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
        }
        ProblemDetail problem = ex.getBody();
        problem.setTitle("Dati non validi");
        problem.setDetail("Uno o più campi non superano la validazione");
        problem.setProperty("errors", errors);
        return handleExceptionInternal(ex, problem, headers, status, request);
    }
}
