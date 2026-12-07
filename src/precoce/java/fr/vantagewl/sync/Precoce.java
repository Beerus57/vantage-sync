package fr.vantagewl.sync;

import cpw.mods.modlauncher.api.IEnvironment;
import cpw.mods.modlauncher.api.ITransformationService;
import cpw.mods.modlauncher.api.ITransformer;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Service de démarrage ModLauncher : Forge 1.13 à 26.x, NeoForge 1.20.x à 1.21.8. Lancé avant la lecture des mods :
 * un pack réparé côté serveur répare le joueur au lancement suivant, sans relance.
 * Compilé contre une interface minimale (src/stubs) : les méthodes dont la signature a changé d'une version de
 * ModLauncher à l'autre ne sont pas utilisées, ou le sont par réflexion.
 */
public final class Precoce implements ITransformationService {
    @Override public String name() { return "vantagesync"; }
    @Override public void onLoad(IEnvironment env, Set<String> autres) { }
    /** Marque « VSYNC » dans la poignée de main (voir Marque). */
    @SuppressWarnings("unchecked")
    @Override public List<ITransformer> transformers() { return Marque.transformateurs(Precoce.class.getClassLoader()); }
    /** ModLauncher 8 et avant (Minecraft ≤ 1.17) : méthode obligatoire ; plus récent : ignorée (autre signature, défaut). */
    @Override public void beginScanning(IEnvironment env) { }

    @Override
    public void initialize(IEnvironment env) {
        try {
            ClassLoader cl = Precoce.class.getClassLoader();
            final Demarrage.Contexte c = new Demarrage.Contexte();
            Path jeu = (Path) propriete(env, "GAMEDIR");
            c.jeu = (jeu != null ? jeu : Demarrage.dossierJeu()).toAbsolutePath().normalize();
            String cible = String.valueOf(propriete(env, "LAUNCHTARGET"));
            c.client = cible.toLowerCase().contains("client");
            c.chargeur = neoForge(cl) ? "neoforge" : "forge";
            c.mc = versionMc(cl);
            c.monJar = Demarrage.monJar(Precoce.class);
            c.barre = BarreFml.trouver(cl);
            c.relance = (r) -> Relances.auDemarrage(c.jeu, r) ? relance() : null;
            Demarrage.lancer(c);
        } catch (Throwable t) { Journal.erreur("erreur au démarrage, le jeu démarre quand même", t); }
    }

    /** Coremod ou service ajouté par la synchro : relance par la commande exacte (vide : impossible ici). */
    static List<String> relance() {
        List<String> l = Relances.ligneExacte();
        return l == null ? new ArrayList<String>() : l;
    }

    /** IEnvironment.Keys.&lt;nom&gt; lu par réflexion (même clé sur toutes les versions, signatures génériques variables). */
    @SuppressWarnings("unchecked")
    private static Object propriete(IEnvironment env, String nom) {
        try {
            Class<?> ienv = null;
            for (Class<?> i : interfaces(env.getClass())) if (i.getName().equals("cpw.mods.modlauncher.api.IEnvironment")) ienv = i;
            if (ienv == null) return null;
            Class<?> keys = Class.forName("cpw.mods.modlauncher.api.IEnvironment$Keys", true, ienv.getClassLoader());
            Object cle = ((Supplier<Object>) keys.getField(nom).get(null)).get();
            Method gp = null;
            for (Method m : ienv.getMethods()) if (m.getName().equals("getProperty") && m.getParameterTypes().length == 1) gp = m;
            Object v = gp == null ? null : gp.invoke(env, cle);
            return v instanceof Optional ? ((Optional<Object>) v).orElse(null) : v;
        } catch (Throwable t) { Journal.warn("propriété " + nom + " illisible", t); return null; }
    }

    private static List<Class<?>> interfaces(Class<?> c) {
        List<Class<?>> l = new ArrayList<Class<?>>();
        for (Class<?> k = c; k != null; k = k.getSuperclass()) for (Class<?> i : k.getInterfaces()) { l.add(i); l.addAll(interfaces(i)); }
        return l;
    }

    private static boolean neoForge(ClassLoader cl) {
        if (Outils.classe("net.neoforged.fml.loading.FMLLoader", cl) != null) return true;
        String cmd = System.getProperty("sun.java.command", "");
        return cmd.contains("net.neoforged") || cmd.contains("--fml.neoForgeVersion");
    }

    private static final Pattern FMLLOADER = Pattern.compile("(?:fmlloader|loader)-(\\d+\\.\\d+(?:\\.\\d+)?)-\\d+(?:\\.\\d+)*\\.jar");

    /** Version de Minecraft : FML la connaît (versionInfo), la ligne de commande la porte (--fml.mcVersion), le nom du .jar de FML aussi. */
    static String versionMc(ClassLoader cl) {
        for (String n : new String[] { "net.minecraftforge.fml.loading.FMLLoader", "net.neoforged.fml.loading.FMLLoader" }) {
            Class<?> f = Outils.classe(n, cl);
            if (f == null) continue;
            Object v = Outils.appeler(Outils.appeler(f, "versionInfo"), "mcVersion");
            if (v instanceof String) return (String) v;
            try {
                Matcher m = FMLLOADER.matcher(String.valueOf(f.getProtectionDomain().getCodeSource().getLocation()));
                if (m.find()) return m.group(1);
            } catch (Throwable ignore) { }
        }
        // Forge 1.13–1.16 : MCPVersion (chargeur de FML), puis le champ privé de FMLLoader
        Object v = Outils.appeler(Outils.classe("net.minecraftforge.versions.mcp.MCPVersion", cl), "getMCVersion");
        if (v instanceof String) return (String) v;
        String a = Demarrage.argument("--fml.mcVersion");
        if (a != null) return a;
        try {
            java.lang.reflect.Field f = Class.forName("net.minecraftforge.fml.loading.FMLLoader", true, cl).getDeclaredField("mcVersion");
            f.setAccessible(true);
            if (f.get(null) instanceof String) return (String) f.get(null);
        } catch (Throwable ignore) { }
        return null;
    }
}
