package io.github.auticad.retail.service;

/** Fase 8: parametri della richiesta non utilizzabili (periodo troppo lungo, date future...): l'API risponde 400. */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
