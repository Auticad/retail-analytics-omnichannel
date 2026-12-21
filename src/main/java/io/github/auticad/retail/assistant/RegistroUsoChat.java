package io.github.auticad.retail.assistant;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import io.github.auticad.retail.dto.AssistantMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Fase 15: registro d'uso della chat con fonti esterne (tabella assistant_usage_log, migrazione V13): chi e che cosa
 * controlla. Una riga per domanda, compresi i tentativi bloccati a flag spento. NON contiene il testo di domande e
 * risposte né contenuti esterni: solo data e ora, ruolo, nome utente (solo con consenso), modalità, fonti
 * consultate (il dominio), strumenti, numero di richieste esterne, esito e stato del flag. Un errore di scrittura
 * non fa fallire la risposta: si scrive un avviso nel log.
 */
@Repository
public class RegistroUsoChat {

    public static final String OK = "OK";
    public static final String BLOCCATO_FLAG = "BLOCCATO_FLAG";
    public static final String ERRORE = "ERRORE";

    private static final int MAX_FONTI = 200;
    private static final int MAX_STRUMENTI = 120;
    private static final Logger log = LoggerFactory.getLogger(RegistroUsoChat.class);

    private final JdbcClient jdbc;
    private final Clock clock;

    public RegistroUsoChat(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public void registra(Richiedente chi, AssistantMode modalita, List<String> fonti, List<String> strumenti,
                         String esito, int richiesteEsterne, boolean flagAttivo) {
        try {
            jdbc.sql("""
                            INSERT INTO assistant_usage_log
                                (logged_at, user_role, user_name, mode, sources, tools, external_calls, outcome, flag_active)
                            VALUES (:quando, :ruolo, :utente, :modalita, :fonti, :strumenti, :chiamate, :esito, :flag)""")
                    .param("quando", LocalDateTime.now(clock).withNano(0))
                    .param("ruolo", chi.ruolo())
                    .param("utente", chi.utente())
                    .param("modalita", modalita.name())
                    .param("fonti", tronca(String.join(",", fonti), MAX_FONTI))
                    .param("strumenti", tronca(String.join(",", strumenti), MAX_STRUMENTI))
                    .param("chiamate", richiesteEsterne)
                    .param("esito", esito)
                    .param("flag", flagAttivo)
                    .update();
        } catch (RuntimeException e) {
            log.warn("Registro d'uso della chat non scritto: {}", e.getClass().getSimpleName());
        }
    }

    static String tronca(String testo, int massimo) {
        return testo.length() <= massimo ? testo : testo.substring(0, massimo);
    }
}
