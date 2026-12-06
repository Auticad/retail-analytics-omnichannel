package io.github.auticad.retail.api;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import io.github.auticad.retail.dto.ImportReport;
import io.github.auticad.retail.dto.SampleFilesResponse;
import io.github.auticad.retail.generator.StoreFileGenerator;
import io.github.auticad.retail.imports.ImportFolder;
import io.github.auticad.retail.imports.ImportService;
import io.github.auticad.retail.imports.InboxImportedEvent;
import io.github.auticad.retail.service.BadRequestException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Fase 8: import dei file serali dei negozi (vendite, ingressi, funnel online).
 * Scrivono ADMIN e la chiave tecnica di n8n (SYSTEM_IMPORT); consultano anche i MANAGER.
 */
@RestController
@RequestMapping("/api/v1/imports")
@Tag(name = "Import", description = "File serali dei negozi: caricamento, registro e scarti")
public class ImportApiController {

    private static final Logger log = LoggerFactory.getLogger(ImportApiController.class);
    static final int MAX_FILES = 100;

    private final ImportService imports;
    private final ImportFolder folder;
    private final StoreFileGenerator generator;

    private final ApplicationEventPublisher events;

    public ImportApiController(ImportService imports, ImportFolder folder, StoreFileGenerator generator,
                               ApplicationEventPublisher events) {
        this.imports = imports;
        this.folder = folder;
        this.generator = generator;
        this.events = events;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Importa uno o più file caricati (campo files): un report per file")
    public List<ImportReport> upload(@RequestPart("files") List<MultipartFile> files) {
        if (files.isEmpty() || files.size() > MAX_FILES) {
            throw new BadRequestException("Servono da 1 a " + MAX_FILES + " file nel campo files");
        }
        String user = currentUser();
        List<ImportReport> reports = new ArrayList<>();
        for (MultipartFile file : files) {
            try {
                // del nome conta solo l'ultima parte: un percorso inviato dal client non viene mai usato
                String name = baseName(file.getOriginalFilename());
                reports.add(imports.importFile(name, file.getBytes(), user));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return reports;
    }

    @PostMapping("/inbox")
    @Operation(summary = "Importa i file presenti nella cartella da importare e li sposta in importati o scartati")
    public List<ImportReport> importInbox() {
        String user = currentUser();
        List<ImportReport> reports = new ArrayList<>();
        for (Path file : folder.pendingFiles()) {
            String name = file.getFileName().toString();
            try {
                ImportReport report = imports.importFile(name, Files.readAllBytes(file), user);
                folder.archive(file, report.status());
                reports.add(report);
            } catch (IOException | RuntimeException e) {
                // il file resta nella cartella per un nuovo tentativo; gli altri proseguono
                log.error("Import di {} non riuscito", name, e);
                reports.add(new ImportReport(null, name, null, null, null, "ERROR", 0, 0, 0, 0, 0, 0, 0, null, user,
                        "Errore imprevisto, file lasciato in da-importare: " + e.getMessage(), List.of()));
            }
        }
        if (!reports.isEmpty()) {
            events.publishEvent(new InboxImportedEvent(reports.size()));
        }
        return reports;
    }

    @PostMapping("/sample-files")
    @Operation(summary = "Simulatore dei negozi: scrive nella cartella da importare i file dei giorni indicati")
    public SampleFilesResponse sampleFiles(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return generator.generate(from, to == null ? from : to);
    }

    @GetMapping
    @Operation(summary = "Registro degli ultimi import, dal più recente")
    public List<ImportReport> recent(@RequestParam(defaultValue = "50") int limit) {
        return imports.recent(limit);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Dettaglio di un import con le righe scartate e il motivo")
    public ImportReport detail(@PathVariable long id) {
        return imports.detail(id);
    }

    static String baseName(String original) {
        if (original == null) {
            return "";
        }
        int slash = Math.max(original.lastIndexOf('/'), original.lastIndexOf('\\'));
        return original.substring(slash + 1);
    }

    /** Utente o sistema che esegue l'import, per il registro: "admin" oppure "system:n8n". */
    private static String currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null ? null : auth.getName();
    }
}
