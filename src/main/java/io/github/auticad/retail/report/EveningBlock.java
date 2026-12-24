package io.github.auticad.retail.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Blocco serale: i dati dei tre pannelli (previsioni, magazzino e resi, assortimento e saldi) che accompagnano la
 * sintesi del giorno. Un pannello senza dati è null: il blocco si compone comunque.
 *
 * @param giorno       il giorno concluso a cui si riferisce, lo stesso della sintesi
 * @param previsioni   null se non è mai stato fatto un calcolo operativo
 * @param giacenza     null se non c'è una rilevazione di magazzino
 * @param resi         resi dei 28 giorni che finiscono in {@code giorno}; zero se non ce ne sono
 * @param assortimento null se manca la fotografia delle proposte e dei margini
 */
public record EveningBlock(
        LocalDate giorno,
        Previsioni previsioni,
        Giacenza giacenza,
        Resi resi,
        Assortimento assortimento,
        LocalDateTime generataIl) {

    /** Soglie degli scostamenti: le stesse della pagina Previsioni (frontend/src/utils/previsioni.ts). */
    public static final int SOGLIA_VENDITE = 25;
    public static final int SOGLIA_INGRESSI = 20;

    /**
     * @param calcolo       ultimo giorno completo usato dall'ultimo calcolo operativo
     * @param dal           primo dei sette giorni mostrati (il giorno dopo {@code giorno})
     * @param giorni        vendite previste dei negozi, solo per i giorni che hanno una previsione
     * @param online        vendite previste online negli stessi giorni; null se il canale non ha previsioni
     * @param confronti     negozio e misura di {@code giorno} con un consuntivo confrontabile
     */
    public record Previsioni(LocalDate calcolo, LocalDate dal, LocalDate al, List<VenditeGiorno> giorni,
                             BigDecimal vendite, long ingressi, BigDecimal online, int confronti, int oltreVendite,
                             int oltreIngressi) {
    }

    public record VenditeGiorno(LocalDate data, BigDecimal vendite) {
    }

    public record Giacenza(LocalDate data, long pezzi, BigDecimal alCosto) {
    }

    public record Resi(LocalDate dal, LocalDate al, long pezzi, BigDecimal valore) {
    }

    public record Assortimento(LocalDate data, long riordini, long riordiniAlta, long sconti,
                               BigDecimal capitaleInSconto, int negoziSotto, int negoziTotali) {
    }
}
