package io.github.auticad.retail.assistant;

import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Sa se la chiave del fornitore scelto (spring.ai.model.chat: openai o anthropic) è configurata, senza mai
 * conservarla né scriverla nei log. Senza chiave l'applicazione parte lo stesso: niente chiamate a pagamento,
 * niente errori all'avvio. Ogni fornitore ha il suo controllo sul formato, così la chiave dell'altro non passa per buona.
 */
@Component
public class ChiaveModello {

    static final String OPENAI = "openai";
    static final String ANTHROPIC = "anthropic";
    static final String ASSENTE = "non-configurata";

    private static final Logger log = LoggerFactory.getLogger(ChiaveModello.class);

    private final boolean configurata;
    private final String messaggioMancante;

    public ChiaveModello(@Value("${spring.ai.model.chat:openai}") String fornitore,
                         @Value("${spring.ai.openai.api-key:}") String chiaveOpenAi,
                         @Value("${spring.ai.openai.chat.model:}") String modelloOpenAi,
                         @Value("${spring.ai.anthropic.api-key:}") String chiaveAnthropic,
                         @Value("${spring.ai.anthropic.chat.model:}") String modelloAnthropic) {
        String scelto = fornitore == null ? "" : fornitore.trim().toLowerCase(Locale.ROOT);
        boolean ok;
        String modello;
        if (ANTHROPIC.equals(scelto)) {
            // Le chiavi Anthropic iniziano con "sk-ant-"
            ok = chiaveAnthropic != null && chiaveAnthropic.startsWith("sk-ant-");
            modello = modelloAnthropic;
            messaggioMancante = "Chiave Anthropic non configurata: imposta la variabile d'ambiente "
                    + "RETAIL_ANTHROPIC_API_KEY e riavvia l'applicazione";
        } else if (OPENAI.equals(scelto)) {
            // Le chiavi OpenAI iniziano con "sk-" (anche quelle di progetto, "sk-proj-..."); "sk-ant-" è di Anthropic
            ok = chiaveOpenAi != null && chiaveOpenAi.startsWith("sk-") && !chiaveOpenAi.startsWith("sk-ant-");
            modello = modelloOpenAi;
            messaggioMancante = "Chiave OpenAI non configurata: imposta la variabile d'ambiente OPENAI_API_KEY "
                    + "e riavvia l'applicazione";
        } else {
            ok = false;
            modello = "";
            messaggioMancante = "Fornitore del modello non riconosciuto: imposta retail.ai.provider a openai "
                    + "oppure anthropic e riavvia l'applicazione";
        }
        this.configurata = ok;
        if (ok) {
            log.info("Assistente KPI attivo: fornitore {}, modello {}, chiave presente", scelto, modello);
        } else if (ANTHROPIC.equals(scelto)) {
            log.warn("Assistente KPI non attivo: fornitore anthropic senza chiave valida (variabile d'ambiente "
                    + "RETAIL_ANTHROPIC_API_KEY). Le domande rispondono 503, il commento del giorno usa il testo fisso.");
        } else if (OPENAI.equals(scelto)) {
            log.warn("Assistente KPI non attivo: manca la variabile d'ambiente OPENAI_API_KEY. "
                    + "Le domande rispondono 503, il commento del giorno usa il testo fisso.");
        } else {
            log.warn("Assistente KPI non attivo: fornitore '{}' non riconosciuto (valori ammessi: openai, anthropic)", scelto);
        }
    }

    public boolean configurata() {
        return configurata;
    }

    /** Da chiamare prima di ogni richiesta al modello. */
    public void richiedi() {
        if (!configurata) {
            throw new AssistantUnavailableException(messaggioMancante);
        }
    }
}
