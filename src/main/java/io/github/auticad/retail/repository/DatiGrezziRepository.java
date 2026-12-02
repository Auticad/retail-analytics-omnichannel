package io.github.auticad.retail.repository;

import java.util.ArrayList;
import java.util.List;

import io.github.auticad.retail.dto.RawTable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Fase 11-ter: metadati e prime righe delle tabelle per la pagina Dati grezzi.
 *
 * <p>L'elenco delle tabelle viene da information_schema, limitato allo schema dell'applicazione e allo schema
 * thelook, senza la tabella di Flyway. Il nome di una tabella entra nella query solo dopo il confronto esatto con
 * questo elenco, ed è comunque racchiuso tra apici inversi: non esiste un percorso per SQL scritto da chi chiama.
 * MySQL mostra in information_schema solo le tabelle su cui l'utente ha un permesso, quindi thelook compare solo
 * dopo il GRANT SELECT dello script di caricamento.
 */
@Repository
public class DatiGrezziRepository {

    /** Colonna: nome e tipo MySQL. */
    public record Colonna(String nome, String tipo) {
    }

    private final JdbcClient jdbc;
    private final String thelook;

    public DatiGrezziRepository(JdbcClient jdbc, @Value("${retail.thelook.schema:thelook}") String thelook) {
        this.jdbc = jdbc;
        this.thelook = thelook;
    }

    /** Tabelle consultabili: prima quelle dell'applicazione, poi thelook, in ordine alfabetico. */
    public List<RawTable> tabelle() {
        return jdbc.sql("""
                        SELECT table_schema AS schema_name, table_name, COALESCE(table_rows, 0) AS righe
                        FROM information_schema.tables
                        WHERE table_schema IN (DATABASE(), :thelook)
                          AND table_type = 'BASE TABLE'
                          AND table_name <> 'flyway_schema_history'
                        ORDER BY table_schema <> DATABASE(), table_schema, table_name""")
                .param("thelook", thelook)
                .query((rs, n) -> new RawTable(rs.getString("schema_name"), rs.getString("table_name"),
                        rs.getLong("righe")))
                .list();
    }

    public List<Colonna> colonne(String schema, String tabella) {
        return jdbc.sql("""
                        SELECT column_name, data_type
                        FROM information_schema.columns
                        WHERE table_schema = :schema AND table_name = :tabella
                        ORDER BY ordinal_position""")
                .param("schema", schema).param("tabella", tabella)
                .query((rs, n) -> new Colonna(rs.getString(1), rs.getString(2)))
                .list();
    }

    public List<String> chiavePrimaria(String schema, String tabella) {
        return jdbc.sql("""
                        SELECT column_name
                        FROM information_schema.key_column_usage
                        WHERE table_schema = :schema AND table_name = :tabella AND constraint_name = 'PRIMARY'
                        ORDER BY ordinal_position""")
                .param("schema", schema).param("tabella", tabella)
                .query(String.class)
                .list();
    }

    /**
     * Prime righe come testo, ordinate per chiave primaria. Schema, tabella e colonne devono venire
     * dall'elenco di {@link #tabelle()} e da {@link #colonne}: questo metodo non li controlla di nuovo.
     */
    public List<List<String>> righe(String schema, String tabella, List<String> colonne, List<String> chiave,
                                    int limite) {
        String elenco = String.join(", ", colonne.stream().map(DatiGrezziRepository::nome).toList());
        String ordine = chiave.isEmpty() ? ""
                : " ORDER BY " + String.join(", ", chiave.stream().map(DatiGrezziRepository::nome).toList());
        String sql = "SELECT " + elenco + " FROM " + nome(schema) + "." + nome(tabella) + ordine + " LIMIT :limite";
        return jdbc.sql(sql).param("limite", limite)
                .query((rs, n) -> {
                    List<String> riga = new ArrayList<>(colonne.size());
                    for (int i = 1; i <= colonne.size(); i++) {
                        riga.add(rs.getString(i));
                    }
                    return riga;
                })
                .list();
    }

    /** Identificatore MySQL tra apici inversi; un apice inverso nel nome si raddoppia. */
    static String nome(String identificatore) {
        return "`" + identificatore.replace("`", "``") + "`";
    }
}
