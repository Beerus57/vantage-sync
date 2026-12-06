package fr.vantagewl.sync.fabric;

import fr.vantagewl.sync.Demarrage;
import fr.vantagewl.sync.Relances;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Fabric et Quilt : point « preLaunch », le plus tôt qu'ils offrent, mais après la lecture des mods. Si des mods changent,
 * le jeu est relancé aussitôt (avant l'ouverture de sa fenêtre) : le joueur n'a rien à faire.
 */
public final class Avant implements PreLaunchEntrypoint {
    private static final String[] KNOT = { "net.fabricmc.loader.impl.launch.knot.KnotClient", "net.fabricmc.loader.launch.knot.KnotClient",
        "org.quiltmc.loader.impl.launch.knot.KnotClient" };

    @Override
    public void onPreLaunch() {
        try {
            ClassLoader cl = Avant.class.getClassLoader();
            final Object loader = Class.forName("net.fabricmc.loader.api.FabricLoader", true, cl).getMethod("getInstance").invoke(null);
            final Demarrage.Contexte c = new Demarrage.Contexte();
            Object jeu = appeler(loader, "getGameDir");
            c.jeu = (jeu instanceof Path ? (Path) jeu : Demarrage.dossierJeu()).toAbsolutePath().normalize();
            c.client = "CLIENT".equals(String.valueOf(appeler(loader, "getEnvironmentType")));
            c.chargeur = Boolean.TRUE.equals(loader.getClass().getMethod("isModLoaded", String.class).invoke(loader, "quilt_loader")) ? "quilt" : "fabric";
            c.mc = versionMc(loader);
            c.monJar = Demarrage.monJar(Avant.class);
            c.relance = (r) -> r.redemarrer() ? commande(loader, c.client) : null;
            Demarrage.lancer(c);
        } catch (Throwable t) { System.out.println("[Vantage Sync] erreur au démarrage, le jeu démarre quand même : " + t); }
    }

    private static String versionMc(Object loader) {
        try {
            java.lang.reflect.Method gm = loader.getClass().getMethod("getModContainer", String.class);
            gm.setAccessible(true);
            Object opt = gm.invoke(loader, "minecraft");
            Object mod = ((java.util.Optional<?>) opt).orElse(null);
            Object v = appeler(appeler(appeler(mod, "getMetadata"), "getVersion"), "getFriendlyString");
            return v instanceof String ? (String) v : null;
        } catch (Throwable t) { return null; }
    }

    /**
     * Même JVM, mêmes options, même classpath, classe principale du chargeur et arguments du jeu tels que Fabric les a reçus
     * (marche aussi avec les lanceurs qui passent les réglages par l'entrée standard, Prism ou MultiMC).
     */
    private static List<String> commande(Object loader, boolean client) throws Exception {
        String[] args = (String[]) loader.getClass().getMethod("getLaunchArguments", boolean.class).invoke(loader, false);
        String[] cmd = System.getProperty("sun.java.command", "").split(" ");
        List<String> l;
        if (!client && cmd.length > 0 && cmd[0].endsWith(".jar")) { // serveur lancé par -jar
            l = Relances.debutJava();
            int i = l.indexOf("-cp");
            if (i >= 0) { l.remove(i + 1); l.remove(i); }
            l.add("-jar");
            l.add(cmd[0]);
        } else {
            String principale = null;
            if (cmd.length > 0 && (cmd[0].contains("knot") || cmd[0].contains("Knot") || cmd[0].startsWith("net.fabricmc") || cmd[0].startsWith("org.quiltmc"))) principale = cmd[0];
            for (String k : KNOT) if (principale == null && trouve(k)) principale = client ? k : k.replace("KnotClient", "KnotServer");
            if (principale == null) return new ArrayList<String>();
            l = Relances.debutJava();
            l.add(principale);
        }
        l.addAll(Arrays.asList(args));
        return l;
    }

    private static boolean trouve(String classe) {
        return ClassLoader.getSystemClassLoader().getResource(classe.replace('.', '/') + ".class") != null;
    }

    /** Méthode publique sans argument ; classes d'implémentation souvent non publiques : rendue accessible. */
    private static Object appeler(Object o, String nom) {
        if (o == null) return null;
        try { java.lang.reflect.Method m = o.getClass().getMethod(nom); m.setAccessible(true); return m.invoke(o); } catch (Throwable t) { return null; }
    }
}
