package io.github.auticad.retail.report;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Le letture del blocco serale. Previsioni, giacenze e fotografie di assortimento si leggono dalle tabelle salvate,
 * senza ricalcolare nulla: i numeri sono quelli che Power BI importa dalle stesse tabelle.
 */
@Repository
class EveningBlockRepository {

    private static final String DA_PREVISIONI = " FROM forecast f JOIN store s ON s.id = f.store_id ";

    private final JdbcTemplate jdbc;

    EveningBlockRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** null se non è mai stato fatto un calcolo operativo. */
    EveningBlock.Previsioni previsioni(LocalDate giorno) {
        List<LocalDate> calcoli = jdbc.query("SELECT origin_date FROM forecast_run WHERE run_type = 'OPERATIVA' "
                + "ORDER BY id DESC LIMIT 1", (rs, i) -> rs.getObject(1, LocalDate.class));
        if (calcoli.isEmpty()) {
            return null;
        }
        LocalDate dal = giorno.plusDays(1);
        LocalDate al = giorno.plusDays(7);
        List<EveningBlock.VenditeGiorno> giorni = jdbc.query("SELECT f.forecast_date, SUM(f.forecast_value)"
                        + DA_PREVISIONI + "WHERE f.measure = 'vendite' AND s.channel = 'STORE' "
                        + "AND f.forecast_date BETWEEN ? AND ? GROUP BY f.forecast_date ORDER BY f.forecast_date",
                (rs, i) -> new EveningBlock.VenditeGiorno(rs.getObject(1, LocalDate.class), rs.getBigDecimal(2)),
                dal, al);
        BigDecimal vendite = giorni.stream().map(EveningBlock.VenditeGiorno::vendite)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal ingressi = jdbc.queryForObject("SELECT COALESCE(SUM(f.forecast_value), 0)" + DA_PREVISIONI
                + "WHERE f.measure = 'ingressi' AND s.channel = 'STORE' AND f.forecast_date BETWEEN ? AND ?",
                BigDecimal.class, dal, al);
        BigDecimal online = jdbc.queryForObject("SELECT SUM(f.forecast_value)" + DA_PREVISIONI
                + "WHERE f.measure = 'vendite' AND s.channel = 'ONLINE' AND f.forecast_date BETWEEN ? AND ?",
                BigDecimal.class, dal, al);
        return jdbc.queryForObject("SELECT COUNT(*), "
                        + "COALESCE(SUM(f.measure = 'vendite' AND ABS(f.deviation_pct) > ?), 0), "
                        + "COALESCE(SUM(f.measure = 'ingressi' AND ABS(f.deviation_pct) > ?), 0)" + DA_PREVISIONI
                        + "WHERE f.forecast_date = ? AND f.deviation_pct IS NOT NULL AND s.channel = 'STORE'",
                (rs, i) -> new EveningBlock.Previsioni(calcoli.get(0), dal, al, giorni, vendite,
                        ingressi.setScale(0, RoundingMode.HALF_UP).longValue(), online,
                        rs.getInt(1), rs.getInt(2), rs.getInt(3)),
                EveningBlock.SOGLIA_VENDITE, EveningBlock.SOGLIA_INGRESSI, giorno);
    }

    /** L'ultima rilevazione non successiva a {@code entro}; null se non ce ne sono. */
    EveningBlock.Giacenza giacenza(LocalDate entro) {
        return jdbc.query("SELECT k.snapshot_date, SUM(k.on_hand), SUM(k.on_hand * p.unit_cost) "
                        + "FROM stock_snapshot k "
                        + "JOIN product_variant v ON v.id = k.variant_id "
                        + "JOIN product p ON p.id = v.product_id "
                        + "WHERE k.snapshot_date = (SELECT MAX(snapshot_date) FROM stock_snapshot "
                        + "WHERE snapshot_date <= ?) GROUP BY k.snapshot_date",
                (rs, i) -> new EveningBlock.Giacenza(rs.getObject(1, LocalDate.class), rs.getLong(2),
                        rs.getBigDecimal(3)), entro)
                .stream().findFirst().orElse(null);
    }

    EveningBlock.Resi resi(LocalDate dal, LocalDate al) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(quantity), 0), COALESCE(SUM(amount), 0) FROM sales_return "
                        + "WHERE return_date BETWEEN ? AND ?",
                (rs, i) -> new EveningBlock.Resi(dal, al, rs.getLong(1), rs.getBigDecimal(2)), dal, al);
    }

    /** L'ultima fotografia non successiva a {@code entro}; null se non ce ne sono. */
    EveningBlock.Assortimento assortimento(LocalDate entro) {
        LocalDate data = jdbc.queryForObject("SELECT MAX(d) FROM ("
                        + "SELECT MAX(snapshot_date) AS d FROM assortment_proposal WHERE snapshot_date <= ? "
                        + "UNION ALL SELECT MAX(snapshot_date) FROM season_balance WHERE snapshot_date <= ?) t",
                LocalDate.class, entro, entro);
        if (data == null) {
            return null;
        }
        int[] negozi = jdbc.queryForObject("SELECT COUNT(DISTINCT CASE WHEN below_threshold THEN store_id END), "
                        + "COUNT(DISTINCT store_id) FROM season_balance WHERE snapshot_date = ?",
                (rs, i) -> new int[] {rs.getInt(1), rs.getInt(2)}, data);
        return jdbc.queryForObject("SELECT COALESCE(SUM(action = 'RIASSORTIMENTO'), 0), "
                        + "COALESCE(SUM(action = 'RIASSORTIMENTO' AND priority = 'ALTA'), 0), "
                        + "COALESCE(SUM(action = 'SCONTO'), 0), "
                        + "COALESCE(SUM(CASE WHEN action = 'SCONTO' THEN tied_capital END), 0) "
                        + "FROM assortment_proposal WHERE snapshot_date = ?",
                (rs, i) -> new EveningBlock.Assortimento(data, rs.getLong(1), rs.getLong(2), rs.getLong(3),
                        rs.getBigDecimal(4), negozi[0], negozi[1]), data);
    }
}
