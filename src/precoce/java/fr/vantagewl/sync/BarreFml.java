package fr.vantagewl.sync;

import java.lang.reflect.Method;

/**
 * Barre de l'écran de chargement de Forge (1.17+) ou NeoForge (StartupNotificationManager), par réflexion : son paquet
 * change selon le chargeur. Forge 1.15–1.16 : simple message (StartupMessageManager). null si rien n'est disponible.
 */
final class BarreFml implements Demarrage.Barre {
    private final Class<?> snm;
    private final Method messageMod;
    private Object meter;

    private BarreFml(Class<?> snm, Method messageMod) { this.snm = snm; this.messageMod = messageMod; }

    static Demarrage.Barre trouver(ClassLoader cl) {
        for (String p : new String[] { "net.minecraftforge.fml.loading.progress.", "net.neoforged.fml.loading.progress." }) {
            Class<?> c = Outils.classe(p + "StartupNotificationManager", cl);
            if (c == null) c = Outils.classe(p + "StartupNotificationManager", BarreFml.class.getClassLoader());
            if (c != null) try { c.getMethod("addProgressBar", String.class, int.class); return new BarreFml(c, null); } catch (Throwable ignore) { }
            Class<?> m = Outils.classe(p + "StartupMessageManager", cl);
            if (m != null) try { return new BarreFml(null, m.getMethod("addModMessage", String.class)); } catch (Throwable ignore) { }
        }
        return null;
    }

    public void debut(String titre, int total) {
        try {
            if (snm != null) meter = snm.getMethod("addProgressBar", String.class, int.class).invoke(null, titre, total);
            else messageMod.invoke(null, titre + " : " + total + " fichier(s)");
        } catch (Throwable ignore) { }
    }

    public void avance(int n, int total) {
        try {
            if (meter != null) {
                meter.getClass().getMethod("setAbsolute", int.class).invoke(meter, n);
                meter.getClass().getMethod("label", String.class).invoke(meter, "Vantage Sync · " + n + " / " + total);
            } else if (messageMod != null && (n == total || n % 10 == 0)) messageMod.invoke(null, "Vantage Sync · " + n + " / " + total);
        } catch (Throwable ignore) { }
    }

    public void fin() {
        try { if (meter != null) meter.getClass().getMethod("complete").invoke(meter); } catch (Throwable ignore) { }
    }
}
