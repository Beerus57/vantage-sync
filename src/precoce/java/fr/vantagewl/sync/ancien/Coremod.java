package fr.vantagewl.sync.ancien;

import fr.vantagewl.sync.Demarrage;
import fr.vantagewl.sync.Relances;
import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;

import java.io.File;
import java.util.Map;

/**
 * Forge 1.8 à 1.12.2 (LaunchWrapper) : « coremod » déclaré dans le manifeste (FMLCorePlugin). Forge le construit pendant
 * la recherche des coremods, avant la lecture des mods : la synchro a lieu là. Un coremod ajouté par la synchro ne
 * se charge qu'au démarrage suivant : le jeu est alors relancé.
 */
public final class Coremod implements IFMLLoadingPlugin {
    public Coremod() {
        try {
            ClassLoader cl = Coremod.class.getClassLoader();
            final Demarrage.Contexte c = new Demarrage.Contexte();
            Object home = champ("net.minecraft.launchwrapper.Launch", "minecraftHome", cl);
            c.jeu = (home instanceof File ? ((File) home).toPath() : Demarrage.dossierJeu()).toAbsolutePath().normalize();
            Object cote = methode("net.minecraftforge.fml.relauncher.FMLLaunchHandler", "side", cl);
            c.client = cote != null ? "CLIENT".equals(String.valueOf(cote)) : cl.getResource("net/minecraft/client/main/Main.class") != null;
            Object mc = champ("net.minecraftforge.fml.relauncher.FMLInjectionData", "mccversion", cl);
            if (!(mc instanceof String)) mc = champ("net.minecraftforge.common.ForgeVersion", "mcVersion", cl);
            c.mc = mc instanceof String ? (String) mc : null;
            c.chargeur = "forge";
            c.monJar = Demarrage.monJar(Coremod.class);
            c.relance = (r) -> {
                if (!Relances.auDemarrage(c.jeu, r)) return null;
                java.util.List<String> l = Relances.ligneExacte();
                return l == null ? new java.util.ArrayList<String>() : l;
            };
            Demarrage.lancer(c);
        } catch (Throwable t) { System.out.println("[Vantage Sync] erreur au démarrage, le jeu démarre quand même : " + t); }
    }

    private static Object champ(String classe, String nom, ClassLoader cl) {
        try { java.lang.reflect.Field f = Class.forName(classe, true, cl).getDeclaredField(nom); f.setAccessible(true); return f.get(null); }
        catch (Throwable t) { return null; }
    }

    private static Object methode(String classe, String nom, ClassLoader cl) {
        try { return Class.forName(classe, false, cl).getMethod(nom).invoke(null); } catch (Throwable t) { return null; }
    }

    @Override public String[] getASMTransformerClass() { return new String[0]; }
    @Override public String getModContainerClass() { return null; }
    @Override public String getSetupClass() { return null; }
    @Override public void injectData(Map<String, Object> data) { }
    @Override public String getAccessTransformerClass() { return null; }
}
