package io.github.auticad.retail.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Query dei KPI omnicanale. Applicano le stesse regole delle viste lette da Power BI
 * (v_fact_transaction, v_fact_traffic, v_fact_web_funnel), così API, React e report danno gli stessi numeri:
 * <ul>
 *   <li>scontrini: solo status = 'COMPLETED', data = business_date;</li>
 *   <li>ingressi: store_traffic, solo negozi fisici;</li>
 *   <li>sessioni e funnel online: la vista v_fact_web_funnel (storico aggregato + sessioni reali).</li>
 * </ul>
 * Le prime due leggono le tabelle e non le viste: il filtro su business_date usa gli indici della V7,
 * mentre il date_key calcolato nella vista li renderebbe inutilizzabili.
 */
@Repository
public class OmnichannelKpiRepository {

    /** Totali di un canale nel periodo. */
    public record ChannelTotals(String channel, BigDecimal revenue, long transactions, long units) {
    }

    /** Contatori del funnel online nel periodo. */
    public record FunnelCounts(long sessions, long productViews, long addToCart, long checkouts, long payments,
                               long orders) {
    }

    /** Scontrini e fatturato di un'ora per canale. */
    public record HourChannel(int hour, String channel, long transactions, BigDecimal revenue) {
    }

    /** Ingressi in negozio di un'ora. */
    public record HourVisitors(int hour, long visitors) {
    }

    private final JdbcClient jdbc;

    public OmnichannelKpiRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<ChannelTotals> channelTotals(LocalDate from, LocalDate to) {
        String sql = """
                SELECT channel,
                       COALESCE(SUM(total_amount), 0) AS revenue,
                       COUNT(*)                       AS transactions,
                       COALESCE(SUM(units), 0)        AS units
                FROM sales_transaction
                WHERE status = 'COMPLETED'
                  AND business_date BETWEEN :from AND :to
                GROUP BY channel
                """;
        return jdbc.sql(sql)
                .param("from", from)
                .param("to", to)
                .query((rs, n) -> new ChannelTotals(rs.getString("channel"), rs.getBigDecimal("revenue"),
                        rs.getLong("transactions"), rs.getLong("units")))
                .list();
    }

    public long storeVisitors(LocalDate from, LocalDate to) {
        String sql = """
                SELECT COALESCE(SUM(visitors), 0)
                FROM store_traffic
                WHERE business_date BETWEEN :from AND :to
                """;
        return jdbc.sql(sql).param("from", from).param("to", to).query(Long.class).single();
    }

    public FunnelCounts funnel(LocalDate from, LocalDate to) {
        String sql = """
                SELECT COALESCE(SUM(sessions), 0)      AS sessions,
                       COALESCE(SUM(product_views), 0) AS product_views,
                       COALESCE(SUM(add_to_cart), 0)   AS add_to_cart,
                       COALESCE(SUM(checkouts), 0)     AS checkouts,
                       COALESCE(SUM(payments), 0)      AS payments,
                       COALESCE(SUM(orders), 0)        AS orders
                FROM v_fact_web_funnel
                WHERE date_key BETWEEN :fromKey AND :toKey
                """;
        return jdbc.sql(sql)
                .param("fromKey", dateKey(from))
                .param("toKey", dateKey(to))
                .query((rs, n) -> new FunnelCounts(rs.getLong("sessions"), rs.getLong("product_views"),
                        rs.getLong("add_to_cart"), rs.getLong("checkouts"), rs.getLong("payments"),
                        rs.getLong("orders")))
                .single();
    }

    public List<HourChannel> hourly(LocalDate from, LocalDate to) {
        String sql = """
                SELECT HOUR(created_at)               AS hour_of_day,
                       channel,
                       COUNT(*)                       AS transactions,
                       COALESCE(SUM(total_amount), 0) AS revenue
                FROM sales_transaction
                WHERE status = 'COMPLETED'
                  AND business_date BETWEEN :from AND :to
                GROUP BY HOUR(created_at), channel
                """;
        return jdbc.sql(sql)
                .param("from", from)
                .param("to", to)
                .query((rs, n) -> new HourChannel(rs.getInt("hour_of_day"), rs.getString("channel"),
                        rs.getLong("transactions"), rs.getBigDecimal("revenue")))
                .list();
    }

    public List<HourVisitors> hourlyVisitors(LocalDate from, LocalDate to) {
        String sql = """
                SELECT hour_of_day, COALESCE(SUM(visitors), 0) AS visitors
                FROM store_traffic
                WHERE business_date BETWEEN :from AND :to
                GROUP BY hour_of_day
                """;
        return jdbc.sql(sql)
                .param("from", from)
                .param("to", to)
                .query((rs, n) -> new HourVisitors(rs.getInt("hour_of_day"), rs.getLong("visitors")))
                .list();
    }

    /** 2026-11-23 -> 20261123, lo stesso formato di date_key nelle viste. */
    static int dateKey(LocalDate date) {
        return date.getYear() * 10_000 + date.getMonthValue() * 100 + date.getDayOfMonth();
    }
}
