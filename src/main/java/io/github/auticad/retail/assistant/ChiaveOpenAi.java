package io.github.auticad.retail.assistant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Sa se la chiave OpenAI è configurata, senza mai conservarla né scriverla nei log.
 * Senza chiave l'applicazione parte lo stesso: niente chiamate a pagamento, niente errori all'avvio.
 */
@Component
public class ChiaveOpenAi {

    private static final Logger log = LoggerFactory.getLogger(ChiaveOpenAi.class);

    private final boolean configurata;

    public ChiaveOpenAi(@Value("${spring.ai.openai.api-key:}") String chiave) {
        // Le chiavi OpenAI iniziano con "sk-" (anche quelle di progetto, "sk-proj-...")
        this.configurata = chiave != null && chiave.startsWith("sk-");
        if (configurata) {
            log.info("Assistente KPI attivo: chiave OpenAI presente");
        } else {
            log.warn("Assistente KPI non attivo: manca la variabile d'ambiente OPENAI_API_KEY. "
                    + "Le domande rispondono 503, il commento del giorno usa il testo fisso.");
        }
    }

    public boolean configurata() {
        return configurata;
    }

    /** Da chiamare prima di ogni richiesta al modello. */
    public void richiedi() {
        if (!configurata) {
            throw new AssistantUnavailableException(
                    "Chiave OpenAI non configurata: imposta la variabile d'ambiente OPENAI_API_KEY e riavvia l'applicazione");
        }
    }
}
