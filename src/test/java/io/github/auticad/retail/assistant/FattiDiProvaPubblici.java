package io.github.auticad.retail.assistant;

/** I fatti di prova di questo pacchetto, resi visibili ai test di altri pacchetti (fase 10-bis). */
public final class FattiDiProvaPubblici {

    private FattiDiProvaPubblici() {
    }

    public static DailyFacts giovedi() {
        return FattiDiProva.giovedi();
    }

    public static DailyFacts senzaVendite() {
        return FattiDiProva.senzaVendite();
    }
}
