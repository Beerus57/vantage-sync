package fr.vantagewl.sync.jeu;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.network.PacketDistributor;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Forge 1.20.1, côté serveur : juste après l'entrée de chaque joueur, vérifie qu'il a Vantage Sync et des mods à jour,
 * sinon le déconnecte avec une explication dans sa langue. (Pas de phase de configuration dans cette version :
 * un joueur à qui manquent des mods obligatoires reçoit d'abord la liste de Forge.)
 */
final class Serveur {
    private static final long ATTENTE_JEU_NORMAL_MS = 1500;   // le temps de recevoir la langue du joueur
    // Vantage Sync présent : le jeu ne traite le contrôle qu’après le chargement du terrain (24 s mesurées au banc avec
    // 76 mods) ; un joueur en règle ne doit jamais être renvoyé faute d’avoir répondu à temps.
    private static final long ATTENTE_REPONSE_MS = 120_000;
    private static volatile JsonObject manifeste;
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private static final class Tache {
        final ServerPlayer joueur;
        final long debut = System.currentTimeMillis();
        final boolean jeuNormal;
        volatile Reseau.Bonjour reponse;
        Tache(ServerPlayer j, boolean normal) { joueur = j; jeuNormal = normal; }
    }
    private static final Map<UUID, Tache> EN_COURS = new ConcurrentHashMap<>();

    static void init() {
        MinecraftForge.EVENT_BUS.addListener(Serveur::entree);
        MinecraftForge.EVENT_BUS.addListener(Serveur::sortie);
        MinecraftForge.EVENT_BUS.addListener(Serveur::tick);
        Accueil.init();
        Thread t = new Thread(() -> {
            for (;;) {
                relire();
                try { Thread.sleep(60_000); } catch (InterruptedException x) { return; }
            }
        }, "Vantage Sync manifeste");
        t.setDaemon(true);
        t.start();
        VantageSync.LOG.info("Vantage Sync : contrôle des joueurs actif pour {}", VantageSync.REGLAGES.nom());
    }

    private static void relire() {
        try {
            HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(VantageSync.REGLAGES.manifeste()).timeout(Duration.ofSeconds(20)).header("User-Agent", "VantageSync/1.0 (serveur)").GET().build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() == 200) manifeste = JsonParser.parseString(r.body()).getAsJsonObject();
            else VantageSync.LOG.warn("Vantage Sync : manifeste HTTP {}", r.statusCode());
        } catch (Exception e) { VantageSync.LOG.warn("Vantage Sync : manifeste injoignable ({})", e.getMessage()); }
    }

    static String generation() { return champ("generation"); }

    static String champ(String k) {
        JsonObject m = manifeste;
        return m != null && m.has(k) ? m.get(k).getAsString() : null;
    }

    private static void entree(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        try {
            boolean normal = !Reseau.CANAL.isRemotePresent(p.connection.connection);
            EN_COURS.put(p.getUUID(), new Tache(p, normal));
            if (!normal) Reseau.CANAL.send(PacketDistributor.PLAYER.with(() -> p), new Reseau.Bonjour(String.valueOf(generation()), false));
        } catch (Throwable t) { VantageSync.LOG.error("Vantage Sync : contrôle en erreur, joueur laissé passer", t); }
    }

    private static void sortie(PlayerEvent.PlayerLoggedOutEvent e) { EN_COURS.remove(e.getEntity().getUUID()); }

    /** Réponse du joueur (fil du serveur). */
    static void reponse(ServerPlayer p, Reseau.Bonjour b) {
        Tache t = EN_COURS.get(p.getUUID());
        if (t != null) t.reponse = b;
        VantageSync.LOG.info("Vantage Sync : réponse de {} après {} ms (génération {}, relance {})", p.getGameProfile().getName(), t == null ? -1 : System.currentTimeMillis() - t.debut, b.generation(), b.relance());
    }

    private static void tick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || EN_COURS.isEmpty()) return;
        for (Iterator<Tache> it = EN_COURS.values().iterator(); it.hasNext(); ) {
            Tache t = it.next();
            try {
                Langues.Cas refus = verifier(t);
                if (refus == null) continue;
                it.remove();
                if (t.joueur.hasDisconnected()) continue;
                String langue = t.joueur.getLanguage();
                VantageSync.LOG.info("Vantage Sync : connexion refusée ({}, {}, langue {})", refus, t.jeuNormal ? "sans Vantage Sync" : "Vantage Sync présent", langue);
                t.joueur.connection.disconnect(Textes.message(refus, langue, VantageSync.REGLAGES, champ("mc"), champ("chargeur"), champ("chargeurVersion")));
            } catch (Throwable x) { it.remove(); VantageSync.LOG.error("Vantage Sync : contrôle en erreur, joueur laissé passer", x); }
        }
    }

    /** null = rien à faire pour l'instant (ou joueur accepté, retiré ici) ; sinon le motif du refus. */
    private static Langues.Cas verifier(Tache t) {
        Reseau.Bonjour b = t.reponse;
        if (b != null) {
            String g = generation();
            if (!b.relance() && (g == null || g.equals(b.generation()))) { EN_COURS.remove(t.joueur.getUUID()); return null; }
            return "incomplete".equals(b.generation()) ? Langues.Cas.INCOMPLET : Langues.Cas.RELANCER;
        }
        if (System.currentTimeMillis() - t.debut > (t.jeuNormal ? ATTENTE_JEU_NORMAL_MS : ATTENTE_REPONSE_MS))
            return t.jeuNormal ? Langues.Cas.INSTALLER : Langues.Cas.SILENCE;   // canal présent mais muet : ne pas lui dire d’installer ce qu’il a
        return null;
    }

    private Serveur() { }
}
