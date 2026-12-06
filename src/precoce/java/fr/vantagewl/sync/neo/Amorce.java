package fr.vantagewl.sync.neo;

import fr.vantagewl.sync.Demarrage;
import net.neoforged.fml.loading.ProgramArgs;
import net.neoforged.neoforgespi.EarlyBootstrapper;

import java.nio.file.Path;

/**
 * NeoForge 1.21.9 et plus (FancyModLoader sans ModLauncher) : service « early bootstrap », lu dans mods/ et lancé
 * avant la découverte des mods. Rien ici ne doit empêcher le jeu de démarrer.
 */
public final class Amorce implements EarlyBootstrapper {
    @Override public String name() { return "vantagesync"; }

    @Override
    public void bootstrap(ProgramArgs args) {
        try {
            ClassLoader cl = Amorce.class.getClassLoader();
            Object fml = appeler(Class.forName("net.neoforged.fml.loading.FMLLoader", true, cl), "getCurrentOrNull");
            Demarrage.Contexte c = new Demarrage.Contexte();
            Object jeu = appeler(fml, "getGameDir");
            c.jeu = (jeu instanceof Path ? (Path) jeu : Demarrage.dossierJeu()).toAbsolutePath().normalize();
            Object dist = appeler(fml, "getDist");
            c.client = dist != null ? "CLIENT".equals(String.valueOf(dist)) : System.getProperty("sun.java.command", "").contains("Client");
            Object v = appeler(appeler(fml, "getVersionInfo"), "mcVersion");
            c.mc = v instanceof String ? (String) v : Demarrage.argument("--fml.mcVersion");
            c.chargeur = "neoforge";
            c.monJar = Demarrage.monJar(Amorce.class);
            c.barre = null; // l'écran de chargement n'est pas encore ouvert : fenêtre à nous
            Demarrage.lancer(c);
        } catch (Throwable t) { System.out.println("[Vantage Sync] erreur au démarrage, le jeu démarre quand même : " + t); }
    }

    private static Object appeler(Object o, String nom) {
        if (o == null) return null;
        try { return (o instanceof Class ? (Class<?>) o : o.getClass()).getMethod(nom).invoke(o instanceof Class ? null : o); }
        catch (Throwable t) { return null; }
    }
}
