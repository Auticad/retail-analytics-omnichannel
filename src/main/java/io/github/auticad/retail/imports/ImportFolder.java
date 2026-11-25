package io.github.auticad.retail.imports;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Fase 8: cartelle dei file dei negozi, sotto {@code retail.import.dir}.
 * <ul>
 *   <li>{@code da-importare}: i file in arrivo (dal simulatore dei negozi o copiati a mano);</li>
 *   <li>{@code importati}: i file elaborati, anche con qualche riga scartata;</li>
 *   <li>{@code scartati}: i file rifiutati per intero (nome, intestazione o negozio non validi).</li>
 * </ul>
 * Il percorso predefinito {@code ../dati/csv} è relativo alla cartella da cui si avvia l'applicazione, la radice
 * del progetto: i file finiscono quindi in {@code C:\dev\spring-boot-retail-analytics\dati\csv}, fuori dal
 * repository, e non possono finire in un commit.
 */
@Component
public class ImportFolder {

    private final Path root;

    public ImportFolder(@Value("${retail.import.dir:../dati/csv}") String dir) {
        this.root = Path.of(dir).toAbsolutePath().normalize();
    }

    public Path root() {
        return root;
    }

    public Path inbox() {
        return directory("da-importare");
    }

    /** File .csv in attesa, in ordine di nome. */
    public List<Path> pendingFiles() {
        try (Stream<Path> files = Files.list(inbox())) {
            return files.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase().endsWith(".csv"))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Scrive un file nella cartella da importare. Prima un file temporaneo, poi lo spostamento: chi legge
     * la cartella (l'import o n8n) non vede mai un file scritto a metà.
     */
    public void write(String fileName, String content) {
        Path target = inbox().resolve(fileName);
        Path temp = inbox().resolve(fileName + ".tmp");
        try {
            Files.writeString(temp, content, StandardCharsets.UTF_8);
            move(temp, target);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Sposta un file elaborato: in "scartati" se rifiutato per intero, altrimenti in "importati". */
    public Path archive(Path file, String status) {
        Path target = directory("REJECTED".equals(status) ? "scartati" : "importati").resolve(file.getFileName());
        try {
            move(file, target);
            return target;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Path directory(String name) {
        Path dir = root.resolve(name);
        try {
            return Files.createDirectories(dir);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void move(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
