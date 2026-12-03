package io.github.auticad.retail.dto;

/**
 * Fase 12-bis: parametri del motore di assortimento. Sono ipotesi di lavoro, non dati del sistema: tempi
 * di consegna e margini minimi reali andrebbero presi dai fornitori e dal listino.
 *
 * @param leadTimeSettimane            settimane tra l'ordine e l'arrivo della merce
 * @param coperturaObiettivoSettimane  settimane di vendita da coprire dopo l'arrivo
 * @param slowMoverMaxPezziSettimana   un articolo è lento se vende meno di questi pezzi a settimana (in un negozio)
 * @param slowMoverCoperturaSettimane  e se la giacenza copre più di queste settimane di vendita
 * @param margineMinimoPercento        margine minimo sul costo dopo lo sconto: (prezzo scontato - costo) / costo
 * @param scontoPercento               sconto standard proposto sugli articoli lenti
 */
public record ParametriAssortimento(int leadTimeSettimane, int coperturaObiettivoSettimane,
                                    int slowMoverMaxPezziSettimana, int slowMoverCoperturaSettimane,
                                    int margineMinimoPercento, int scontoPercento) {

    public ParametriAssortimento {
        if (leadTimeSettimane < 1 || coperturaObiettivoSettimane < 1 || slowMoverMaxPezziSettimana < 1
                || slowMoverCoperturaSettimane < 1 || margineMinimoPercento < 0 || scontoPercento < 5
                || scontoPercento > 70) {
            throw new IllegalArgumentException("Parametri di assortimento fuori dai limiti consentiti");
        }
    }

    /** 3 settimane di consegna, 4 di copertura, lento sotto 1 pezzo a settimana e sopra 12 di copertura, 15% e 20%. */
    public static ParametriAssortimento predefiniti() {
        return new ParametriAssortimento(3, 4, 1, 12, 15, 20);
    }
}
