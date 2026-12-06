package fr.vantagewl.sync;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Petits outils Java 8 (le service tourne aussi sous Minecraft 1.8 à 1.16, en Java 8). */
final class Outils {
    static String lireTexte(Path p) throws IOException { return new String(Files.readAllBytes(p), StandardCharsets.UTF_8); }

    static void ecrireTexte(Path p, String t) throws IOException { Files.write(p, t.getBytes(StandardCharsets.UTF_8)); }

    /** Écrit à côté puis remplace d'un coup : jamais de fichier à moitié écrit. */
    static void ecrireAtomique(Path p, byte[] octets) throws IOException {
        Path tmp = p.resolveSibling(p.getFileName() + ".vs-tmp");
        Files.write(tmp, octets);
        try { Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        catch (IOException e) { Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING); }
    }

    /** Au plus max octets (max + 1 lus pour savoir si le flux dépasse). */
    static byte[] lire(InputStream in, long max) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[65536];
        long total = 0;
        for (int n; (n = in.read(b)) > 0; ) {
            total += n;
            o.write(b, 0, n);
            if (total > max) break;
        }
        return o.toByteArray();
    }

    static String hex(byte[] d) {
        StringBuilder b = new StringBuilder(d.length * 2);
        for (byte x : d) { b.append(Character.forDigit((x >> 4) & 15, 16)); b.append(Character.forDigit(x & 15, 16)); }
        return b.toString();
    }

    static String ressource(String nom) {
        try (InputStream in = Outils.class.getResourceAsStream(nom)) {
            return in == null ? null : new String(lire(in, 1 << 20), StandardCharsets.UTF_8);
        } catch (IOException e) { return null; }
    }

    /** Appelle une méthode sans argument par réflexion ; null si elle n'existe pas ou échoue. */
    static Object appeler(Object cible, String nom) {
        if (cible == null) return null;
        try {
            Method m = (cible instanceof Class ? (Class<?>) cible : cible.getClass()).getMethod(nom);
            m.setAccessible(true);
            return m.invoke(cible instanceof Class ? null : cible);
        } catch (Throwable t) { return null; }
    }

    static Class<?> classe(String nom, ClassLoader cl) {
        try { return Class.forName(nom, false, cl); } catch (Throwable t) { return null; }
    }

    static boolean windows() { return System.getProperty("os.name", "").toLowerCase().contains("win"); }

    static boolean mac() { return System.getProperty("os.name", "").toLowerCase().contains("mac"); }

    /** Exécutable java du jeu en cours (javaw sous Windows : pas de console). */
    static String java(boolean sansConsole) {
        Path bin = java.nio.file.Paths.get(System.getProperty("java.home"), "bin");
        if (windows()) {
            Path w = bin.resolve(sansConsole ? "javaw.exe" : "java.exe");
            return Files.isRegularFile(w) ? w.toString() : bin.resolve("java.exe").toString();
        }
        return bin.resolve("java").toString();
    }

    /** Identifiant du processus courant (Java 8 : nom de la JVM « pid@hôte »). */
    static long pid() {
        Object h = appeler(classe("java.lang.ProcessHandle", null), "current");
        Object p = appeler(h, "pid");
        if (p instanceof Long) return (Long) p;
        try {
            String n = java.lang.management.ManagementFactory.getRuntimeMXBean().getName();
            return Long.parseLong(n.substring(0, n.indexOf('@')));
        } catch (Exception e) { return -1; }
    }

    private Outils() { }
}
