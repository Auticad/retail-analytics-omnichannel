package io.github.auticad.retail.tools;

import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import org.springframework.security.crypto.factory.PasswordEncoderFactories;

import io.github.auticad.retail.security.Roles;

/**
 * Trasforma una password nella riga {@code {bcrypt}...} da incollare in config/local-secrets.properties,
 * così il file non contiene più password utilizzabili (revisione di sicurezza del 30/11).
 *
 * <p>Uso, in PowerShell dalla radice del progetto (admin, manager o cassa come argomento):
 * <pre>
 * .\mvnw.cmd -q compile exec:java "-Dexec.mainClass=io.github.auticad.retail.tools.HashPassword" "-Dexec.args=admin"
 * </pre>
 * La password si scrive due volte e non compare a schermo. L'encoder è lo stesso di
 * {@code SecurityConfig.passwordEncoder()}, quindi il risultato è sempre accettato dall'applicazione.
 */
public final class HashPassword {

    /** Lunghezza minima: con 16 caratteri casuali un attacco per tentativi su bcrypt non è praticabile. */
    static final int MIN_LENGTH = 16;

    private HashPassword() {
    }

    public static void main(String[] args) throws IOException {
        String user = args.length > 0 ? args[0].trim().toLowerCase() : "<utente>";
        if (args.length > 0 && !Roles.USERS.containsKey(user)) {
            System.err.println("Utente sconosciuto: " + user + ". Gli utenti previsti sono " + Roles.USERS.keySet());
            return;
        }
        char[] first;
        char[] second;
        Console console = System.console();
        if (console != null) {
            first = console.readPassword("Nuova password per %s (almeno %d caratteri, non viene mostrata): ", user, MIN_LENGTH);
            second = console.readPassword("Ripetila: ");
        } else {
            System.out.println("Attenzione: console non disponibile, la password resterà visibile mentre la scrivi.");
            BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
            System.out.print("Nuova password per " + user + ": ");
            first = readLine(in);
            System.out.print("Ripetila: ");
            second = readLine(in);
        }
        try {
            String problem = problem(first, second);
            if (problem != null) {
                System.err.println(problem);
                return;
            }
            System.out.println();
            System.out.println("Riga da incollare in config/local-secrets.properties:");
            System.out.println("retail.security.users." + user + "=" + hash(first));
        } finally {
            if (first != null) {
                Arrays.fill(first, '\0');
            }
            if (second != null) {
                Arrays.fill(second, '\0');
            }
        }
    }

    /** Motivo per cui la password non va bene, oppure null. */
    static String problem(char[] first, char[] second) {
        if (first == null || second == null) {
            return "Nessuna password inserita.";
        }
        if (!Arrays.equals(first, second)) {
            return "Le due password non coincidono: nessuna riga generata.";
        }
        if (first.length < MIN_LENGTH) {
            return "Password troppo corta: servono almeno " + MIN_LENGTH + " caratteri.";
        }
        if (Character.isWhitespace(first[0]) || Character.isWhitespace(first[first.length - 1])) {
            return "La password non deve iniziare o finire con uno spazio: nel file verrebbe tagliato.";
        }
        return null;
    }

    /** Stesso formato che l'applicazione produce all'avvio: {bcrypt}$2a$10$... */
    static String hash(char[] password) {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder().encode(new String(password));
    }

    private static char[] readLine(BufferedReader in) throws IOException {
        String line = in.readLine();
        return line == null ? null : line.toCharArray();
    }
}
