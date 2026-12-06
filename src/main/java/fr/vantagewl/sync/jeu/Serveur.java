package fr.vantagewl.sync.jeu;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import net.minecraft.core.Holder;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundClearDialogPacket;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraftforge.event.network.GatherLoginConfigurationTasksEvent;
import net.minecraftforge.eventbus.api.listener.Priority;
import net.minecraftforge.network.ConnectionType;
import net.minecraftforge.network.NetworkContext;
import net.minecraftforge.network.config.ConfigurationTaskContext;

import java.lang.reflect.Field;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Côté serveur : première étape de la configuration de chaque connexion (avant les contrôles de Forge),
 * pour que le joueur sans Vantage Sync, ou avec des mods pas à jour, reçoive une explication claire dans sa langue
 * plutôt que la liste de mods manquants de Forge.
 */
final class Serveur {
    static final ConfigurationTask.Type TYPE = new ConfigurationTask.Type("vantagesync:verification");
    private static final long ATTENTE_JEU_NORMAL_MS = 1500;   // le temps de recevoir la langue du joueur
    private static final long ATTENTE_REPONSE_MS = 30_000;
    private static final long ATTENTE_FENETRE_MS = 5 * 60_000;   // fenêtre restée ouverte : on coupe avec la version texte
    private static final Map<Connection, Tache> EN_COURS = new ConcurrentHashMap<>();
    private static volatile JsonObject manifeste;
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    static void init() {
        GatherLoginConfigurationTasksEvent.BUS.addListener(Priority.HIGHEST, (e) -> e.addTask(new Tache(e.getConnection())));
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

    /** Manifeste publié par le panel : génération attendue, versions à annoncer aux joueurs. */
    private static void relire() {
        try {
            HttpResponse<String> r = HTTP.send(HttpRequest.newBuilder(VantageSync.REGLAGES.manifeste()).timeout(Duration.ofSeconds(20)).header("User-Agent", "VantageSync/1.0 (serveur)").GET().build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() == 200) manifeste = JsonParser.parseString(r.body()).getAsJsonObject();
            else VantageSync.LOG.warn("Vantage Sync : manifeste HTTP {}", r.statusCode());
        } catch (Exception e) { VantageSync.LOG.warn("Vantage Sync : manifeste injoignable ({})", e.getMessage()); }
    }

    static String generation() {
        JsonObject m = manifeste;
        return m != null && m.has("generation") ? m.get("generation").getAsString() : null;
    }

    static String champ(String k) {
        JsonObject m = manifeste;
        return m != null && m.has(k) ? m.get(k).getAsString() : null;
    }

    /** Réponse du joueur (fil du serveur). */
    static void reponse(Connection c, Reseau.Bonjour b) {
        Tache t = EN_COURS.get(c);
        if (t != null) t.reponse = b;
    }

    static final class Tache implements ConfigurationTask {
        private final Connection connexion;
        private long debut;
        private boolean jeuNormal;
        private volatile Reseau.Bonjour reponse;
        private Langues.Cas refus;
        private String langue;
        private volatile boolean quitter;
        private boolean coupe;
        private long fermeture;

        Tache(Connection c) { this.connexion = c; }

        @Override
        public void start(ConfigurationTaskContext ctx) {
            debut = System.currentTimeMillis();
            jeuNormal = NetworkContext.get(connexion).getType() == ConnectionType.VANILLA;
            EN_COURS.put(connexion, this);
            if (!jeuNormal) Reseau.CANAL.send(new Reseau.Bonjour(String.valueOf(generation()), false), connexion);
        }

        @Override
        public void start(Consumer<Packet<?>> send) { throw new IllegalStateException("start(ConfigurationTaskContext) attendu"); }

        /** Appelé à chaque tick du serveur : true = étape terminée, le joueur continue. */
        @Override
        public boolean tick() {
            try { return verifier(); }
            catch (Throwable t) { VantageSync.LOG.error("Vantage Sync : contrôle en erreur, joueur laissé passer", t); EN_COURS.remove(connexion); return true; }
        }

        private boolean verifier() {
            long ecoule = System.currentTimeMillis() - debut;
            if (refus != null) {
                if (!(connexion.getPacketListener() instanceof ServerConfigurationPacketListenerImpl l)) { EN_COURS.remove(connexion); return false; }
                if (coupe) return false;
                if (!quitter && ecoule <= ATTENTE_FENETRE_MS) return false;
                // Fenêtre fermée d'abord : pendant la configuration, seul l'écran « Connexion » du client traite la coupure.
                // Coupure un peu après, sinon le client jette la fermeture arrivée avec elle.
                if (fermeture == 0) { l.send(ClientboundClearDialogPacket.INSTANCE); fermeture = System.currentTimeMillis(); return false; }
                if (System.currentTimeMillis() - fermeture < 500) return false;
                l.disconnect(quitter ? Textes.auRevoir(langue, VantageSync.REGLAGES)
                    : Textes.message(refus, langue, VantageSync.REGLAGES, champ("mc"), champ("chargeur"), champ("chargeurVersion")));
                coupe = true;
                EN_COURS.remove(connexion);
                return false;
            }
            Reseau.Bonjour b = reponse;
            if (b != null) {
                String g = generation();
                if (!b.relance() && (g == null || g.equals(b.generation()))) { EN_COURS.remove(connexion); return true; }
                refuser("incomplete".equals(b.generation()) ? Langues.Cas.INCOMPLET : Langues.Cas.RELANCER);
                return false;
            }
            if (ecoule > (jeuNormal ? ATTENTE_JEU_NORMAL_MS : ATTENTE_REPONSE_MS)) refuser(jeuNormal ? Langues.Cas.INSTALLER : Langues.Cas.SILENCE);
            return false;
        }

        /** Affiche la fenêtre d'explication ; la connexion reste en configuration jusqu'au clic « Quitter ». */
        private void refuser(Langues.Cas cas) {
            if (!(connexion.getPacketListener() instanceof ServerConfigurationPacketListenerImpl l)) { EN_COURS.remove(connexion); return; }
            langue = langue(l);
            VantageSync.LOG.info("Vantage Sync : connexion refusée ({}, {}, langue {})", cas, jeuNormal ? "jeu sans mods" : "mods présents", langue);
            refus = cas;
            debut = System.currentTimeMillis();
            try { fenetre(l, cas); }
            catch (Throwable t) { // jamais laissé passer pour autant : refus en texte
                VantageSync.LOG.warn("Vantage Sync : fenêtre non envoyée, refus en texte", t);
                l.disconnect(Textes.message(cas, langue, VantageSync.REGLAGES, champ("mc"), champ("chargeur"), champ("chargeurVersion")));
                coupe = true;
                EN_COURS.remove(connexion);
            }
        }

        private void fenetre(ServerConfigurationPacketListenerImpl l, Langues.Cas cas) {
            var pipeline = connexion.channel() == null ? null : connexion.channel().pipeline();
            if (pipeline != null && pipeline.get("packet_handler") != null) pipeline.addBefore("packet_handler", "vantagesync_quitter", new ChannelInboundHandlerAdapter() {
                @Override
                public void channelRead(ChannelHandlerContext ctx, Object msg) {
                    if (msg instanceof ServerboundCustomClickActionPacket p && p.id().equals(Textes.QUITTER)) quitter = true;
                    ctx.fireChannelRead(msg);
                }

                @Override
                public void channelInactive(ChannelHandlerContext ctx) {
                    EN_COURS.remove(connexion);
                    ctx.fireChannelInactive();
                }
            });
            l.send(new ClientboundShowDialogPacket(Holder.direct(Textes.dialogue(cas, langue, VantageSync.REGLAGES, champ("mc"), champ("chargeur"), champ("chargeurVersion")))));
        }

        @Override
        public Type type() { return TYPE; }
    }

    private static Field champLangue;

    /** Langue choisie par le joueur dans ses options (champ privé repéré par son type, quel que soit son nom). */
    static String langue(ServerConfigurationPacketListenerImpl l) {
        try {
            if (champLangue == null) for (Field f : ServerConfigurationPacketListenerImpl.class.getDeclaredFields()) if (f.getType() == ClientInformation.class) { f.setAccessible(true); champLangue = f; }
            ClientInformation i = (ClientInformation) champLangue.get(l);
            return i == null ? "en_us" : i.language();
        } catch (Exception e) { return "en_us"; }
    }

    private Serveur() { }
}
