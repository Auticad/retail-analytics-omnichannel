package io.github.auticad.retail.assistant;

/**
 * Chi fa la domanda, per il registro d'uso della chat con fonti esterne (fase 15). Il ruolo c'è sempre; il nome
 * utente solo se la persona ha dato il consenso (casella nella pagina Assistente, spenta per impostazione
 * predefinita), altrimenti è null e il registro non sa chi è.
 */
public record Richiedente(String ruolo, String utente) {

    /** Per chi chiama senza identità (test, uso interno). */
    public static final Richiedente SCONOSCIUTO = new Richiedente("SCONOSCIUTO", null);
}
