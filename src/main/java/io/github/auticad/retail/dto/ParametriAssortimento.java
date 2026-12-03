package io.github.auticad.retail.dto;

/**
 * Fase 12-bis: i parametri del motore di assortimento. Sono ipotesi di lavoro, non dati dei fornitori, e si
 * cambiano con le proprietà {@code retail.assortimento.*}.
 *
 * @param leadTimeSettimane           tempo di consegna ipotizzato
 * @param coperturaObiettivoSettimane settimane di vendita da coprire dopo l'arrivo della merce
 * @param slowMoverMaxPezziSettimana  sotto questa vendita settimanale un articolo è lento
 * @param slowMoverCoperturaSettimane e solo se la giacenza copre più di queste settimane
 * @param margineMinimoPercento       margine minimo sul costo per lo sconto standard (in stagione)
 * @param scontoPercento              sconto standard (in stagione)
 * @param giorniDivietoPromozioni     fase 12-ter: giorni prima dell'inizio dei saldi in cui le promozioni sono
 *                                    vietate (30 in Lombardia; altre regioni 0, 15 o 40)
 */
public record ParametriAssortimento(int leadTimeSettimane, int coperturaObiettivoSettimane,
                                    int slowMoverMaxPezziSettimana, int slowMoverCoperturaSettimane,
                                    int margineMinimoPercento, int scontoPercento, int giorniDivietoPromozioni) {

    public ParametriAssortimento {
        if (leadTimeSettimane < 1 || coperturaObiettivoSettimane < 1 || slowMoverMaxPezziSettimana < 1
                || slowMoverCoperturaSettimane < 1 || margineMinimoPercento < 0 || scontoPercento < 5
                || scontoPercento > 70 || giorniDivietoPromozioni < 0 || giorniDivietoPromozioni > 90) {
            throw new IllegalArgumentException("Parametri di assortimento fuori dai limiti consentiti");
        }
    }

    /** Come nella fase 12-bis: il divieto di promozioni prima dei saldi è quello lombardo, 30 giorni. */
    public ParametriAssortimento(int leadTimeSettimane, int coperturaObiettivoSettimane,
                                 int slowMoverMaxPezziSettimana, int slowMoverCoperturaSettimane,
                                 int margineMinimoPercento, int scontoPercento) {
        this(leadTimeSettimane, coperturaObiettivoSettimane, slowMoverMaxPezziSettimana, slowMoverCoperturaSettimane,
                margineMinimoPercento, scontoPercento, 30);
    }

    public static ParametriAssortimento predefiniti() {
        return new ParametriAssortimento(3, 4, 1, 12, 15, 20, 30);
    }
}
