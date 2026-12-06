package io.github.auticad.retail.forecast;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import io.github.auticad.retail.imports.InboxImportedEvent;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Ciclo serale: finito l'import della cartella, le previsioni si ricalcolano in un thread a parte.
 * La risposta a n8n non aspetta e un errore nelle previsioni non può far fallire l'import né i report.
 */
@Component
class ForecastTrigger {

    private static final Logger log = LoggerFactory.getLogger(ForecastTrigger.class);

    private final ForecastService service;
    private final boolean enabled;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "previsioni");
        t.setDaemon(true);
        return t;
    });

    ForecastTrigger(ForecastService service, ForecastProperties properties) {
        this.service = service;
        this.enabled = properties.dopoImport();
    }

    @EventListener
    void afterImport(InboxImportedEvent event) {
        if (enabled) {
            executor.execute(this::calculate);
        }
    }

    private void calculate() {
        try {
            service.calculate("import");
        } catch (RuntimeException e) {
            log.error("Calcolo delle previsioni dopo l'import non riuscito: l'import e i report non ne risentono", e);
        }
    }

    @PreDestroy
    void stop() throws InterruptedException {
        executor.shutdown();
        if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
            executor.shutdownNow();
        }
    }
}
