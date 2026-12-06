package fr.vantagewl.sync;

import java.lang.reflect.Method;

/**
 * Journal « Vantage Sync » : Log4j du jeu quand il est là (toutes les versions de Minecraft l'ont), sinon la sortie standard.
 * Par réflexion : selon le chargeur, Log4j n'est pas visible depuis le même chargeur de classes.
 */
final class Journal {
    private static Object log;
    private static Method info, warn, error;

    static {
        try {
            ClassLoader[] cls = { Journal.class.getClassLoader(), Thread.currentThread().getContextClassLoader(), ClassLoader.getSystemClassLoader() };
            for (ClassLoader cl : cls) {
                Class<?> lm = Outils.classe("org.apache.logging.log4j.LogManager", cl);
                if (lm == null) continue;
                log = lm.getMethod("getLogger", String.class).invoke(null, "Vantage Sync");
                Class<?> l = Class.forName("org.apache.logging.log4j.Logger", false, lm.getClassLoader());
                info = l.getMethod("info", String.class);
                warn = l.getMethod("warn", String.class, Throwable.class);
                error = l.getMethod("error", String.class, Throwable.class);
                break;
            }
        } catch (Throwable t) { log = null; }
    }

    static void info(String m) {
        if (log != null) try { info.invoke(log, "Vantage Sync : " + m); return; } catch (Throwable ignore) { }
        System.out.println("[Vantage Sync] " + m);
    }

    static void warn(String m, Throwable t) {
        if (log != null) try { warn.invoke(log, "Vantage Sync : " + m, t); return; } catch (Throwable ignore) { }
        System.out.println("[Vantage Sync] " + m + (t == null ? "" : " : " + t));
    }

    static void erreur(String m, Throwable t) {
        if (log != null) try { error.invoke(log, "Vantage Sync : " + m, t); return; } catch (Throwable ignore) { }
        System.out.println("[Vantage Sync] ERREUR " + m);
        if (t != null) t.printStackTrace(System.out);
    }

    private Journal() { }
}
