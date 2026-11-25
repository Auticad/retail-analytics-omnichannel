package io.github.auticad.retail.validation;

/**
 * Patch 7.1: regole dei dati del cliente del negozio online, in un solo posto.
 * La pagina React ha le stesse espressioni in frontend/src/api/validazioneCliente.ts: se ne cambi una,
 * cambia anche l'altra. Il controllo che conta è questo, sul server: l'endpoint del checkout è pubblico
 * e può essere chiamato senza passare dalla pagina.
 */
public final class InputRules {

    /**
     * Nomi di persona e di città: lettere (anche accentate), spazi, apostrofo, trattino, punto e barra.
     * Comincia con una lettera e finisce con una lettera o un punto.
     * Esempi validi: D'Angelo, Forlì, Reggio nell'Emilia, Bolzano/Bozen, S. Giovanni.
     */
    public static final String NAME = "^\\p{L}(?:[\\p{L}'’ ./-]*[\\p{L}.])?$";

    /** CAP italiano: esattamente 5 cifre. */
    public static final String POSTAL_CODE = "^\\d{5}$";

    /** Indirizzo: almeno una lettera e un numero civico, oppure "snc" (senza numero civico). */
    public static final String ADDRESS = "^(?=.*\\p{L})(?=.*(?:\\d|\\b[sS]\\.?[nN]\\.?[cC]\\b)).*$";

    /**
     * Email: in aggiunta a @Email, il dominio deve avere almeno un punto e un suffisso di 2 o più caratteri.
     * @Email da sola accetta anche indirizzi come mario@localhost.
     */
    public static final String EMAIL_DOMAIN = "^[^@\\s]+@(?:[^@\\s.]+\\.)+[^@\\s.]{2,}$";

    private InputRules() {
    }
}
