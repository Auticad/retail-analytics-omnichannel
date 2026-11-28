package io.github.auticad.retail.assistant;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;

/**
 * Il commento del giorno scritto dal modello. Nessuno strumento: i fatti arrivano già calcolati nel messaggio,
 * il modello deve solo trasformarli in poche frasi. Una chiamata, pochi token, risultato verificabile.
 */
@Component
public class OpenAiCommentWriter implements CommentWriter {

    static final String ISTRUZIONI = """
            Scrivi il commento serale ai KPI di una catena retail italiana con 12 negozi fisici e un negozio online.
            Il lettore è il direttore commerciale e lo legge su Telegram.
            Regole:
            - italiano, da 3 a 5 frasi, testo semplice: niente elenchi, titoli, emoji o grassetto;
            - al massimo 700 caratteri;
            - usa solo i numeri presenti nei dati, scritti come nei dati (per un calo puoi omettere il segno meno);
            - non calcolare numeri nuovi: niente somme, differenze o percentuali che non siano già nei dati;
            - scrivi le date come nei dati (gg/mm/aaaa);
            - non inventare cause: se un dato è insolito, segnalalo come punto da verificare;
            - apri con il fatturato del giorno e il confronto con la settimana precedente.
            """;

    private final ChatClient chat;
    private final ChiaveOpenAi chiave;
    private final AssistantProperties properties;

    public OpenAiCommentWriter(ChatClient.Builder builder, ChiaveOpenAi chiave, AssistantProperties properties) {
        this.chat = builder.defaultSystem(ISTRUZIONI).build();
        this.chiave = chiave;
        this.properties = properties;
    }

    @Override
    public String scrivi(DailyFacts fatti) {
        chiave.richiedi();
        String messaggio = "Dati del giorno:\n" + fatti.comeTesto();
        return AiCalls.conTimeout(() -> chat.prompt().user(messaggio).call().content(), properties.timeout());
    }
}
