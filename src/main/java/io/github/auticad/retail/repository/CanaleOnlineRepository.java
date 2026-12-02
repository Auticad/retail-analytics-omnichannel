package io.github.auticad.retail.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Fase 11-ter: query sul canale online di riferimento TheLook (schema thelook, sola lettura).
 * Le date degli eventi sono in UTC, come nel dataset; le righe d'ordine si filtrano per sale_date.
 */
@Repository
public class CanaleOnlineRepository {

    /** Sessioni di una fonte di traffico e quante hanno raggiunto ogni passo del funnel. */
    public record FunnelRow(String fonte, long sessioni, long conProdotto, long conCarrello, long conAcquisto) {
    }

    /** Righe d'ordine di un gruppo: una riga è un pezzo. */
    public record ClientiRow(String gruppo, long righe, long pezzi, BigDecimal ricavo, long resi, long annullati) {
    }

    /** Raggruppamenti ammessi per {@link #clienti}: l'espressione SQL viene da qui, mai da chi chiama. */
    public enum Raggruppamento {
        CATEGORIA("p.category"),
        REPARTO("p.department"),
        ETA("""
                CASE WHEN u.age < 18 THEN '12-17' WHEN u.age < 25 THEN '18-24' WHEN u.age < 35 THEN '25-34'
                     WHEN u.age < 45 THEN '35-44' WHEN u.age < 55 THEN '45-54' WHEN u.age < 65 THEN '55-64'
                     ELSE '65+' END"""),
        GENERE("u.gender"),
        PAESE("u.country"),
        FONTE("u.traffic_source");

        final String espressione;

        Raggruppamento(String espressione) {
            this.espressione = espressione;
        }
    }

    private final JdbcClient jdbc;
    private final String schema;

    public CanaleOnlineRepository(JdbcClient jdbc, @Value("${retail.thelook.schema:thelook}") String schema) {
        this.jdbc = jdbc;
        this.schema = "`" + schema.replace("`", "``") + "`";
    }

    public List<FunnelRow> funnel(LocalDate dal, LocalDate al) {
        String sql = """
                SELECT s.fonte, COUNT(*) AS sessioni, SUM(s.prodotto) AS prodotto, SUM(s.carrello) AS carrello,
                       SUM(s.acquisto) AS acquisto
                FROM (SELECT e.session_id, MIN(e.traffic_source) AS fonte,
                             MAX(e.event_type = 'product') AS prodotto,
                             MAX(e.event_type = 'cart') AS carrello,
                             MAX(e.event_type = 'purchase') AS acquisto
                      FROM %s.events e
                      WHERE e.created_at >= :dal AND e.created_at < :dopo
                      GROUP BY e.session_id) s
                GROUP BY s.fonte
                ORDER BY sessioni DESC
                """.formatted(schema);
        return jdbc.sql(sql).param("dal", dal).param("dopo", al.plusDays(1))
                .query((rs, n) -> new FunnelRow(rs.getString("fonte"), rs.getLong("sessioni"), rs.getLong("prodotto"),
                        rs.getLong("carrello"), rs.getLong("acquisto")))
                .list();
    }

    public List<ClientiRow> clienti(LocalDate dal, LocalDate al, Raggruppamento per) {
        String sql = """
                SELECT %2$s AS gruppo,
                       COUNT(*) AS righe,
                       SUM(oi.status <> 'Cancelled') AS pezzi,
                       SUM(CASE WHEN oi.status <> 'Cancelled' THEN oi.unit_price ELSE 0 END) AS ricavo,
                       SUM(oi.status = 'Returned') AS resi,
                       SUM(oi.status = 'Cancelled') AS annullati
                FROM %1$s.order_items oi
                JOIN %1$s.users u ON u.id = oi.customer_id
                JOIN %1$s.products p ON p.id = oi.product_id
                WHERE oi.sale_date BETWEEN :dal AND :al
                GROUP BY gruppo
                ORDER BY ricavo DESC
                """.formatted(schema, per.espressione);
        return jdbc.sql(sql).param("dal", dal).param("al", al)
                .query((rs, n) -> new ClientiRow(rs.getString("gruppo"), rs.getLong("righe"), rs.getLong("pezzi"),
                        rs.getBigDecimal("ricavo"), rs.getLong("resi"), rs.getLong("annullati")))
                .list();
    }
}
