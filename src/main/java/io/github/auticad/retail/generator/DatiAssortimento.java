package io.github.auticad.retail.generator;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Fase 11-bis: giacenze settimanali (stock_snapshot) e resi (sales_return) calcolati dalle vendite registrate,
 * per l'assistente in modalità Esteso. Gira all'avvio, dopo il generatore dei dati di esempio, e ogni mattina.
 *
 * <p>Tutto è deterministico: ogni scelta "casuale" è un CRC32 di negozio, variante, riga o settimana, così
 * due esecuzioni sugli stessi dati danno le stesse righe. Le regole, in breve:
 * <ul>
 *   <li>giacenza del lunedì = vendita media settimanale della variante nelle 8 settimane precedenti × settimane
 *       di copertura (5-9 in negozio, 6-10 online), più alta per le taglie estreme e per gli articoli fuori
 *       stagione, più bassa per le taglie centrali; almeno 1 pezzo esposto (2 online) se l'articolo vende;</li>
 *   <li>rotture: un quarto delle taglie centrali che vendono resta a zero 2 settimane su 6;</li>
 *   <li>resi: circa l'1% dei pezzi in negozio e il 2% online, più frequenti per taglie estreme e calzature;
 *       un articolo su cento ha un lotto difettoso con resi tripli; motivo taglia, difetto o ripensamento.</li>
 * </ul>
 * I KPI esistenti, le viste di Power BI e il commento serale non leggono queste tabelle.
 */
@Component
@Order(3)
public class DatiAssortimento implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DatiAssortimento.class);

    /** I resi arrivano entro 30 giorni: ogni giorno si ricalcolano quelli delle vendite degli ultimi 45. */
    static final int GIORNI_RICALCOLO_RESI = 45;

    private static final String GIACENZE = """
            INSERT INTO stock_snapshot (snapshot_date, store_id, variant_id, on_hand)
            SELECT :lunedi, x.store_id, x.variant_id,
                   CASE WHEN x.rottura = 1 THEN 0
                        ELSE GREATEST(x.minimo,
                                      ROUND(x.media * x.copertura * x.fattore_taglia * x.fattore_stagione)) END
            FROM (SELECT a.store_id, v.id AS variant_id,
                         COALESCE(w.pezzi, 0) / 8 AS media,
                         CASE WHEN COALESCE(wp.pezzi, 0) > 0 THEN (CASE WHEN st.channel = 'ONLINE' THEN 2 ELSE 1 END)
                              WHEN CRC32(CONCAT('min-', a.store_id, '-', v.id)) % 3 = 0 THEN 1
                              ELSE 0 END AS minimo,
                         (CASE WHEN st.channel = 'ONLINE' THEN 6 ELSE 5 END)
                             + CRC32(CONCAT('cop-', a.store_id, '-', v.id)) % 5 AS copertura,
                         CASE WHEN v.size_label IN ('XXL', '39', '45') THEN 2.2
                              WHEN v.size_label IN ('S', '40', '44') THEN 1.3
                              WHEN v.size_label IN ('M', 'L', '42', '43') THEN 0.7
                              ELSE 1 END AS fattore_taglia,
                         CASE WHEN p.season = 'PE' AND MONTH(:lunedi) IN (9, 10, 11, 12, 1, 2) THEN 3
                              WHEN p.season = 'AI' AND MONTH(:lunedi) IN (3, 4, 5, 6, 7, 8) THEN 3
                              ELSE 1 END AS fattore_stagione,
                         CASE WHEN v.size_label IN ('M', 'L', '42', '43')
                               AND COALESCE(w.pezzi, 0) >= 1
                               AND CRC32(CONCAT('rot-', a.store_id, '-', v.id)) % 100 < 25
                               AND (FLOOR(DATEDIFF(:lunedi, '2025-01-06') / 7)
                                    + CRC32(CONCAT('fase-', a.store_id, '-', v.id))) % 6 < 2
                              THEN 1 ELSE 0 END AS rottura
                  FROM store_assortment a
                  JOIN store st ON st.id = a.store_id AND st.active = 1 AND st.opened_on < :lunedi
                  JOIN product p ON p.id = a.product_id AND p.status = 'ATTIVO'
                                AND (p.launch_date IS NULL OR p.launch_date < :lunedi)
                  JOIN product_variant v ON v.product_id = p.id
                  LEFT JOIN (SELECT store_id, variant_id, SUM(quantity) AS pezzi
                             FROM sale
                             WHERE sale_date >= :inizio AND sale_date < :lunedi AND variant_id IS NOT NULL
                             GROUP BY store_id, variant_id) w ON w.store_id = a.store_id AND w.variant_id = v.id
                  LEFT JOIN (SELECT store_id, product_id, SUM(quantity) AS pezzi
                             FROM sale
                             WHERE sale_date >= :inizio AND sale_date < :lunedi
                             GROUP BY store_id, product_id) wp ON wp.store_id = a.store_id AND wp.product_id = p.id) x
            """;

    private static final String RESI = """
            INSERT INTO sales_return (sale_id, sale_date, return_date, store_id, channel, variant_id, quantity,
                                      amount, reason)
            SELECT x.id, x.sale_date, x.return_date, x.store_id, x.channel, x.variant_id, 1, x.prezzo,
                   CASE WHEN x.r < (CASE WHEN x.estrema = 1 THEN 65 ELSE 40 END) THEN 'TAGLIA'
                        WHEN x.r < (CASE WHEN x.channel = 'ONLINE' THEN 88 ELSE 72 END) THEN 'RIPENSAMENTO'
                        ELSE 'DIFETTO' END
            FROM (SELECT s.id, s.sale_date, s.store_id, t.channel, s.variant_id,
                         ROUND(s.amount / s.quantity, 2) AS prezzo,
                         CRC32(CONCAT('reso-', s.id)) % 10000 AS h,
                         CRC32(CONCAT('motivo-', s.id)) % 100 AS r,
                         CASE WHEN v.size_label IN ('XXL', '39', '45') THEN 1 ELSE 0 END AS estrema,
                         (CASE WHEN t.channel = 'ONLINE' THEN 185 ELSE 115 END)
                           * (CASE WHEN v.size_label IN ('XXL', '39', '45') THEN 1.35
                                   WHEN v.size_label IN ('S', '40', '44') THEN 1.10 ELSE 1 END)
                           * (CASE WHEN v.size_label REGEXP '^[0-9]+$' THEN 1.15 ELSE 1 END)
                           * (CASE WHEN CRC32(CONCAT('lotto-', s.product_id)) % 100 = 0 THEN 3 ELSE 1 END) AS soglia,
                         DATE_ADD(s.sale_date, INTERVAL CASE WHEN t.channel = 'ONLINE'
                                                             THEN 3 + CRC32(CONCAT('giorni-', s.id)) % 26
                                                             ELSE 1 + CRC32(CONCAT('giorni-', s.id)) % 14 END DAY)
                             AS return_date
                  FROM sale s
                  JOIN sales_transaction t ON t.id = s.transaction_id
                  JOIN product_variant v ON v.id = s.variant_id
                  WHERE s.sale_date >= :dal
                    AND s.quantity > 0
                    AND t.status = 'COMPLETED') x
            WHERE x.h < x.soglia
              AND x.return_date <= :oggi
            """;

    /** Esito di un aggiornamento, per il log e per i test. */
    public record Esito(int settimaneAggiunte, long righeGiacenza, long resi) {
    }

    private final JdbcClient jdbc;
    private final Clock clock;
    private final boolean enabled;
    private final int settimane;
    private final ApplicationEventPublisher eventi;

    @Autowired
    public DatiAssortimento(JdbcClient jdbc, Clock clock,
                            @Value("${retail.assortimento.enabled:true}") boolean enabled,
                            @Value("${retail.assortimento.settimane:13}") int settimane,
                            ApplicationEventPublisher eventi) {
        this.eventi = eventi;
        this.jdbc = jdbc;
        this.clock = clock;
        this.enabled = enabled;
        this.settimane = Math.max(1, settimane);
    }

    /** Senza ascoltatori: chi calcola solo giacenze e resi, come i test. */
    public DatiAssortimento(JdbcClient jdbc, Clock clock, boolean enabled, int settimane) {
        this(jdbc, clock, enabled, settimane, evento -> {
        });
    }

    /**
     * All'avvio il calcolo gira in un thread a parte: la prima volta dopo la V9 richiede circa un minuto e non
     * deve ritardare l'applicazione (lo script di avvio aspetta al massimo 3 minuti). Fino alla riga di log
     * "Giacenze e resi: ..." lo strumento giacenze risponde che non ci sono rilevazioni.
     */
    @Override
    public void run(ApplicationArguments args) {
        if (enabled) {
            Thread.ofVirtual().name("dati-assortimento").start(() -> {
                try {
                    aggiornaEAvvisa();
                } catch (RuntimeException e) {
                    log.error("Giacenze e resi non aggiornati: {}", e.getMessage(), e);
                }
            });
        }
    }

    /** Ogni mattina: la giacenza del lunedì e i resi del giorno prima. Con cron "-" non gira. */
    @Scheduled(cron = "${retail.assortimento.cron:0 30 5 * * *}", zone = "Europe/Rome")
    public void ogniMattina() {
        if (enabled) {
            aggiornaEAvvisa();
        }
    }

    private void aggiornaEAvvisa() {
        LocalDate oggi = LocalDate.now(clock);
        aggiorna(oggi);
        eventi.publishEvent(new GiacenzeAggiornate(oggi));
    }

    /**
     * Aggiunge le rilevazioni del lunedì che mancano nelle ultime {@code settimane} settimane, elimina quelle
     * più vecchie e ricalcola i resi recenti (tutti, se la tabella è vuota). Se è tutto aggiornato costa due
     * query. Restituisce cosa ha fatto.
     */
    public synchronized Esito aggiorna(LocalDate oggi) {
        long inizio = System.currentTimeMillis();
        LocalDate ultimoLunedi = oggi.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate primoLunedi = ultimoLunedi.minusWeeks(settimane - 1L);

        jdbc.sql("DELETE FROM stock_snapshot WHERE snapshot_date < :primo").param("primo", primoLunedi).update();
        int aggiunte = 0;
        long righe = 0;
        for (LocalDate lunedi = primoLunedi; !lunedi.isAfter(ultimoLunedi); lunedi = lunedi.plusWeeks(1)) {
            boolean presente = jdbc.sql("SELECT EXISTS(SELECT 1 FROM stock_snapshot WHERE snapshot_date = :d)")
                    .param("d", lunedi).query(Boolean.class).single();
            if (!presente) {
                righe += jdbc.sql(GIACENZE)
                        .param("lunedi", lunedi)
                        .param("inizio", lunedi.minusWeeks(8))
                        .update();
                aggiunte++;
            }
        }

        if (righe > 0) {
            // dopo un caricamento a blocchi le statistiche di MySQL sono vecchie per qualche secondo: con quelle
            // le query che partono subito (fotografia dell'assortimento) possono scegliere un piano lentissimo
            jdbc.sql("ANALYZE TABLE stock_snapshot").query().listOfRows();
        }

        boolean resiPresenti = jdbc.sql("SELECT EXISTS(SELECT 1 FROM sales_return)").query(Boolean.class).single();
        LocalDate dal = resiPresenti
                ? oggi.minusDays(GIORNI_RICALCOLO_RESI)
                : jdbc.sql("SELECT MIN(sale_date) FROM sale")
                        .query((rs, n) -> rs.getObject(1, LocalDate.class)).list().stream()
                        .filter(Objects::nonNull).findFirst().orElse(null);
        long resi = 0;
        if (dal != null) {
            jdbc.sql("DELETE FROM sales_return WHERE sale_date >= :dal").param("dal", dal).update();
            resi = jdbc.sql(RESI).param("dal", dal).param("oggi", oggi).update();
        }

        Esito esito = new Esito(aggiunte, righe, resi);
        if (aggiunte > 0) {
            log.info("Giacenze e resi: {} settimane aggiunte ({} righe), {} resi ricalcolati dal {} in {} s",
                    aggiunte, righe, resi, dal, (System.currentTimeMillis() - inizio) / 1000);
        } else {
            log.debug("Giacenze aggiornate; {} resi ricalcolati dal {}", resi, dal);
        }
        return esito;
    }
}
