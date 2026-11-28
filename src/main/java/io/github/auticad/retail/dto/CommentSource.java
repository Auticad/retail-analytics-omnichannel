package io.github.auticad.retail.dto;

/** Fase 11: chi ha scritto il commento del giorno. */
public enum CommentSource {
    /** Il modello, con tutti i numeri verificati. */
    AI,
    /** Il testo a modello fisso del codice: modello non disponibile, numeri non verificati o giorno senza vendite. */
    TESTO_FISSO
}
