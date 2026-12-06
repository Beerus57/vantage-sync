package fr.vantagewl.sync;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.TimeUnit;

/**
 * Remplace le .jar de Vantage Sync une fois le jeu fermé (un .jar chargé est verrouillé sous Windows).
 * Tourne dans un processus à part, lancé depuis le nouveau .jar : java -cp maj.jar fr.vantagewl.sync.MiseAJour pid maj cible
 * Java 9 et plus : attend la fin du jeu. Java 8 (pas de ProcessHandle) : réessaie jusqu'à ce que le fichier se libère
 * (sous Linux et macOS, le remplacement réussit tout de suite sans gêner le jeu lancé).
 */
public final class MiseAJour {
    public static void main(String[] a) throws Exception {
        long pid = Long.parseLong(a[0]);
        Path maj = Paths.get(a[1]), cible = Paths.get(a[2]);
        boolean attendu = attendre(pid);
        Path tmp = cible.resolveSibling(cible.getFileName() + ".vs-tmp");
        long fin = System.currentTimeMillis() + (attendu ? 30_000L : TimeUnit.HOURS.toMillis(12));
        while (System.currentTimeMillis() < fin) {
            try {
                Files.copy(maj, tmp, StandardCopyOption.REPLACE_EXISTING); // copie : maj.jar est ouvert par ce processus
                Files.move(tmp, cible, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                System.out.println("Vantage Sync mis à jour : " + cible);
                return;
            } catch (IOException e) { Thread.sleep(attendu ? 500 : 2000); }
        }
        Files.deleteIfExists(tmp);
        System.out.println("Vantage Sync : remplacement impossible, nouvel essai au prochain lancement");
    }

    /** Attend la fin du processus pid (Java 9+, par réflexion). Rend false si on ne sait pas attendre. */
    private static boolean attendre(long pid) {
        try {
            Class<?> ph = Class.forName("java.lang.ProcessHandle");
            Object opt = ph.getMethod("of", long.class).invoke(null, pid);
            Method present = opt.getClass().getMethod("isPresent");
            if (!(Boolean) present.invoke(opt)) return true; // déjà fini
            Object h = opt.getClass().getMethod("get").invoke(opt);
            Object fut = ph.getMethod("onExit").invoke(h);
            fut.getClass().getMethod("get", long.class, TimeUnit.class).invoke(fut, 12L, TimeUnit.HOURS);
            return true;
        } catch (Throwable t) { return false; }
    }

    /** Lance le remplacement en arrière-plan ; il attend la fin du processus courant. */
    static void programmer(Path maj, Path cible) throws IOException {
        new ProcessBuilder(Outils.java(true), "-cp", maj.toString(), MiseAJour.class.getName(), String.valueOf(Outils.pid()), maj.toString(), cible.toString())
            .redirectErrorStream(true).redirectOutput(maj.resolveSibling("maj.log").toFile()).start();
    }

    private MiseAJour() { }
}
