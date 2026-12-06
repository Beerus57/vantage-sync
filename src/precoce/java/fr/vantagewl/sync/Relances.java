package fr.vantagewl.sync;

import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.Manifest;

/** Ligne de commande du jeu en cours, pour le relancer à l'identique ; et jars qui ne se chargent qu'au démarrage. */
public final class Relances {
    /** Lanceurs qui passent les réglages du jeu par l'entrée standard (Prism, MultiMC) : leur commande seule ne relance rien. */
    private static final List<String> PAR_ENTREE = Arrays.asList("org.prismlauncher.EntryPoint", "org.multimc.EntryPoint", "org.polymc.EntryPoint");

    /** Commande exacte du processus courant, ou null si on ne sait pas la retrouver sans ambiguïté. */
    public static List<String> ligneExacte() {
        List<String> l = null;
        try {
            Path p = Paths.get("/proc/self/cmdline"); // Linux : exact, séparé par des zéros
            if (Files.isReadable(p)) {
                String s = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
                l = new ArrayList<String>(Arrays.asList(s.split("\u0000")));
                while (!l.isEmpty() && l.get(l.size() - 1).isEmpty()) l.remove(l.size() - 1);
            }
        } catch (Throwable ignore) { l = null; }
        if (l == null || l.isEmpty()) l = processHandle();
        if ((l == null || l.isEmpty()) && Outils.windows()) l = windows();
        if (l == null || l.isEmpty()) return null;
        for (String x : l) if (PAR_ENTREE.contains(x)) return null;
        return l;
    }

    /** Java 9+ : ProcessHandle.Info (exact sous macOS ; souvent vide sous Windows). */
    @SuppressWarnings("unchecked")
    private static List<String> processHandle() {
        try {
            Object info = Outils.appeler(Outils.appeler(Outils.classe("java.lang.ProcessHandle", null), "current"), "info");
            Object cmd = Outils.appeler(info, "command"), args = Outils.appeler(info, "arguments");
            if (!(cmd instanceof java.util.Optional) || !(args instanceof java.util.Optional)) return null;
            java.util.Optional<String> c = (java.util.Optional<String>) cmd;
            java.util.Optional<String[]> a = (java.util.Optional<String[]>) args;
            if (!c.isPresent() || !a.isPresent()) return null;
            List<String> l = new ArrayList<String>();
            l.add(c.get());
            l.addAll(Arrays.asList(a.get()));
            return l;
        } catch (Throwable t) { return null; }
    }

    /** Windows : ligne de commande du processus (CIM) découpée selon les règles de Windows. */
    private static List<String> windows() {
        try {
            Process p = new ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-Command",
                "[Console]::OutputEncoding=[Text.Encoding]::UTF8; (Get-CimInstance Win32_Process -Filter 'ProcessId=" + Outils.pid() + "').CommandLine")
                .redirectErrorStream(true).start();
            p.getOutputStream().close();
            byte[] o;
            try (InputStream in = p.getInputStream()) { o = Outils.lire(in, 1 << 20); }
            if (p.waitFor() != 0) return null;
            String s = new String(o, StandardCharsets.UTF_8).trim();
            return s.isEmpty() ? null : decouperWindows(s);
        } catch (Throwable t) { return null; }
    }

    /** Règles de CommandLineToArgvW : guillemets, et antislashs devant un guillemet. */
    static List<String> decouperWindows(String s) {
        List<String> l = new ArrayList<String>();
        StringBuilder b = new StringBuilder();
        boolean dans = false, mot = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\') {
                int n = 0;
                while (i < s.length() && s.charAt(i) == '\\') { n++; i++; }
                if (i < s.length() && s.charAt(i) == '"') {
                    for (int k = 0; k < n / 2; k++) b.append('\\');
                    if (n % 2 == 1) b.append('"'); else dans = !dans;
                } else { for (int k = 0; k < n; k++) b.append('\\'); i--; }
                mot = true;
            } else if (c == '"') { dans = !dans; mot = true; }
            else if ((c == ' ' || c == '\t') && !dans) { if (mot) { l.add(b.toString()); b.setLength(0); mot = false; } }
            else { b.append(c); mot = true; }
        }
        if (mot) l.add(b.toString());
        return l;
    }

    /** java + options de la JVM + classpath : début de commande pour relancer une classe principale connue. */
    public static List<String> debutJava() {
        List<String> l = new ArrayList<String>();
        l.add(Outils.java(false));
        for (String a : ManagementFactory.getRuntimeMXBean().getInputArguments()) if (!a.startsWith("-Dvantagesync.relance")) l.add(a);
        l.add("-cp");
        l.add(System.getProperty("java.class.path"));
        return l;
    }

    /**
     * Le jar ne sert qu'au démarrage du chargeur (coremod ou tweaker Forge 1.12, service ModLauncher, service précoce NeoForge) :
     * posé après ce moment, il n'est pris en compte qu'au lancement suivant.
     */
    static boolean auDemarrage(Path jar) {
        try (JarFile j = new JarFile(jar.toFile())) {
            Manifest m = j.getManifest();
            if (m != null) {
                Attributes a = m.getMainAttributes();
                if (a.getValue("FMLCorePlugin") != null || a.getValue("TweakClass") != null) return true;
            }
            for (String s : new String[] { "cpw.mods.modlauncher.api.ITransformationService", "net.neoforged.neoforgespi.EarlyBootstrapper",
                "net.neoforged.neoforgespi.earlywindow.GraphicsBootstrapper" })
                if (j.getEntry("META-INF/services/" + s) != null) return true;
            return false;
        } catch (Exception e) { return false; }
    }

    public static boolean auDemarrage(Path jeu, Synchro.Resultat r) {
        for (String c : r.poses()) if (c.startsWith("mods/") && c.endsWith(".jar") && auDemarrage(jeu.resolve(c))) return true;
        return false;
    }

    private Relances() { }
}
