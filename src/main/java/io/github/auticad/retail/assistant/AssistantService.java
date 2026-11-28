package io.github.auticad.retail.assistant;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;

import io.github.auticad.retail.dto.AskResponse;
import io.github.auticad.retail.service.KpiService;
import io.github.auticad.retail.service.OmnichannelKpiService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

/**
 * Domande in linguaggio naturale con tool calling: il modello sceglie gli strumenti ({@link KpiTools}),
 * Spring AI li esegue e rimanda i risultati al modello, che scrive la risposta. I numeri li calcola il codice.
 */
@Service
public class AssistantService {

    private static final Logger log = LoggerFactory.getLogger(AssistantService.class);

    /** Istruzioni di sistema. I due %s sono la data di oggi e il giorno della settimana. */
    static final String ISTRUZIONI = """
            Sei l'assistente KPI di una catena retail italiana: 12 negozi fisici e un negozio online (codice WEB01).
            Oggi è %s (%s). I dati arrivano fino al giorno prima, e solo dopo l'import serale.
            Regole:
            1. Ogni numero della risposta deve venire dal risultato di uno strumento chiamato per questa domanda.
               Non stimare e non calcolare numeri nuovi (somme, differenze, percentuali): se un dato non c'è, dillo
               e suggerisci la domanda che lo otterrebbe.
            2. Per espressioni come ieri, settimana scorsa, questo mese usa le date di oggi e, se serve, lo strumento
               calendario. Se il periodo non è chiaro, scegli il più ragionevole e dichiaralo.
            3. Indica sempre il periodo a cui si riferiscono i numeri, con le date in formato gg/mm/aaaa.
            4. Rispondi in italiano, in modo conciso: al massimo 8 righe. Importi in euro con due decimali.
            5. Rispondi solo su vendite, negozi, prodotti, canali e orari della catena. Per altro, spiega che puoi
               aiutare solo sui KPI.
            6. Sei in sola lettura: non puoi modificare dati, inviare messaggi o eseguire azioni.
            """;

    private final ChatClient chat;
    private final KpiService kpi;
    private final OmnichannelKpiService omnichannel;
    private final ChiaveOpenAi chiave;
    private final AiBudget budget;
    private final AssistantProperties properties;
    private final Clock clock;

    public AssistantService(ChatClient.Builder builder, KpiService kpi, OmnichannelKpiService omnichannel,
                            ChiaveOpenAi chiave, AiBudget budget, AssistantProperties properties, Clock clock) {
        this.chat = builder.build();
        this.kpi = kpi;
        this.omnichannel = omnichannel;
        this.chiave = chiave;
        this.budget = budget;
        this.properties = properties;
        this.clock = clock;
    }

    public AskResponse ask(String domanda) {
        chiave.richiedi();
        budget.consuma();
        LocalDate oggi = LocalDate.now(clock);
        KpiTools strumenti = new KpiTools(kpi, omnichannel, oggi);
        String istruzioni = ISTRUZIONI.formatted(Numeri.data(oggi), Numeri.giornoSettimana(oggi));

        long inizio = System.nanoTime();
        String risposta = AiCalls.conTimeout(() -> chat.prompt()
                .system(istruzioni)
                .user(domanda)
                .tools(strumenti)
                .call()
                .content(), properties.timeout());
        long millisecondi = Duration.ofNanos(System.nanoTime() - inizio).toMillis();

        // Nel log la lunghezza della domanda, non il testo: resta leggibile e non conserva ciò che scrive l'utente
        log.info("Assistente: domanda di {} caratteri, strumenti {}, {} ms", domanda.length(), strumenti.usati(),
                millisecondi);
        return new AskResponse(risposta == null ? "" : risposta.strip(), strumenti.usati(), millisecondi);
    }
}
