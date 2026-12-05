package fr.vantagewl.sync;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.TimeUnit;

/**
 * Remplace le .jar de Vantage Sync une fois le jeu fermé (un .jar chargé est verrouillé sous Windows).
 * Tourne dans un processus à part, lancé depuis le nouveau .jar : java -cp maj.jar fr.vantagewl.sync.MiseAJour pid maj cible
 */
public final class MiseAJour {
    public static void main(String[] a) throws Exception {
        long pid = Long.parseLong(a[0]);
        Path maj = Path.of(a[1]), cible = Path.of(a[2]);
        ProcessHandle.of(pid).ifPresent((p) -> { try { p.onExit().get(12, TimeUnit.HOURS); } catch (Exception ignore) { } });
        Path tmp = cible.resolveSibling(cible.getFileName() + ".vs-tmp");
        for (int i = 0; i < 60; i++) {
            try {
                Files.copy(maj, tmp, StandardCopyOption.REPLACE_EXISTING); // copie : maj.jar est ouvert par ce processus
                Files.move(tmp, cible, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                System.out.println("Vantage Sync mis à jour : " + cible);
                return;
            } catch (IOException e) { Thread.sleep(500); }
        }
        Files.deleteIfExists(tmp);
        System.out.println("Vantage Sync : remplacement impossible, nouvel essai au prochain lancement");
    }

    /** Lance le remplacement en arrière-plan ; il attend la fin du processus courant. */
    static void programmer(Path maj, Path cible) throws IOException {
        String java = ProcessHandle.current().info().command().orElseThrow(() -> new IOException("java introuvable"));
        new ProcessBuilder(java, "-cp", maj.toString(), MiseAJour.class.getName(), String.valueOf(ProcessHandle.current().pid()), maj.toString(), cible.toString())
            .redirectErrorStream(true).redirectOutput(maj.resolveSibling("maj.log").toFile()).start();
    }

    private MiseAJour() { }
}
