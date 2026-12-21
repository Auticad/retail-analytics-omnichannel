package io.github.auticad.retail.assistant;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;

/**
 * Fase 15: inizio dei saldi con una regola fissa, scelta il 21/12/2026: il primo sabato di gennaio (saldi invernali)
 * e il primo sabato di luglio (saldi estivi), per tutti. Nessun sito esterno: la data è calcolata dal codice e
 * accompagnata sempre da una nota che rimanda ai siti ufficiali, perché le date vere le fissa ogni Regione e
 * possono differire.
 */
public final class SaldiRegola {

    public static final String NOTA = "Data indicativa calcolata con la regola generale (primo sabato di gennaio e "
            + "di luglio), non ufficiale: le date vere le stabilisce ogni Regione. Controlla i siti ufficiali "
            + "(Regione o Camera di commercio, Confcommercio) prima di usarla.";

    /** @param stagione "invernali" o "estivi" */
    public record InizioSaldi(String stagione, int anno, LocalDate inizio, String giornoDellaSettimana, String nota) {
    }

    private SaldiRegola() {
    }

    /** Il primo sabato del mese indicato. */
    static LocalDate primoSabato(int anno, int mese) {
        return LocalDate.of(anno, mese, 1).with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY));
    }

    public static InizioSaldi invernali(int anno) {
        LocalDate data = primoSabato(anno, 1);
        return new InizioSaldi("invernali", anno, data, Numeri.giornoSettimana(data), NOTA);
    }

    public static InizioSaldi estivi(int anno) {
        LocalDate data = primoSabato(anno, 7);
        return new InizioSaldi("estivi", anno, data, Numeri.giornoSettimana(data), NOTA);
    }

    /** Il prossimo inizio dei saldi da oggi compreso: se l'anno non è indicato è questo che interessa. */
    public static InizioSaldi prossimi(LocalDate oggi) {
        InizioSaldi invernali = invernali(oggi.getYear());
        if (!invernali.inizio().isBefore(oggi)) {
            return invernali;
        }
        InizioSaldi estivi = estivi(oggi.getYear());
        if (!estivi.inizio().isBefore(oggi)) {
            return estivi;
        }
        return invernali(oggi.getYear() + 1);
    }
}
