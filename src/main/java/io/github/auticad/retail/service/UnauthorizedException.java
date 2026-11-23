package io.github.auticad.retail.service;

/** Richiesta non autentica, per esempio una notifica di pagamento con firma errata: diventa 401. */
public class UnauthorizedException extends RuntimeException {

    public UnauthorizedException(String message) {
        super(message);
    }
}
