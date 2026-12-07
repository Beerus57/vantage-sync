package fr.vantagewl.sync.jeu;

import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.LiteralContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.handshake.ClientIntentionPacket;
import net.minecraft.network.protocol.login.ClientboundCustomQueryPacket;
import net.minecraft.network.protocol.login.ClientboundGameProfilePacket;
import net.minecraft.network.protocol.login.ClientboundLoginDisconnectPacket;
import net.minecraft.network.protocol.login.ServerboundCustomQueryPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerConnectionListener;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.network.HandshakeMessages;
import net.minecraftforge.network.NetworkConstants;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.versions.forge.ForgeVersion;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;

/**
 * Forge 1.20.1, côté serveur : un jeu sans Forge, ou d'une autre version de Minecraft, est refusé pendant la poignée de
 * main, avant que Serveur ne voie le joueur. Le motif envoyé (texte anglais de Forge, ou « client incompatible » de
 * Minecraft) est remplacé par le nôtre :
 *   nom du serveur
 *   « Client incompatible ! Veuillez utiliser Minecraft 1.20.1 + Forge 47.4.28 + Vantage Sync » (traduit par le jeu)
 *   ✘ Minecraft 1.21.4 → 1.20.1 / ✔ Minecraft 1.20.1      (lisible dans toutes les langues)
 *   ✘ Forge → 47.4.28
 *   lien du guide
 * La langue du jeu n'est pas encore connue à ce moment : la phrase vient des traductions du jeu lui-même
 * (multiplayer.disconnect.outdated_client) ; le reste n'a que des noms, des versions et des symboles.
 * Ce que le jeu a annoncé (protocole, marqueur Forge « FML3 ») est lu au passage dans son paquet de poignée de main.
 * Branché sur les canaux d'écoute du serveur : chaque nouvelle connexion reçoit un gestionnaire, retiré dès l'entrée.
 * Toute erreur ici laisse passer le motif d'origine.
 *
 * Jeu Forge 1.20.1 auquel manquent des mods (sans Vantage Sync, ou Vantage Sync qui n'a pas fini) : le jeu se couperait
 * tout seul en lisant la liste de Forge (« registres de datapack requis manquants »), sans que le serveur puisse rien dire.
 * Ces registres sont donc retirés de la liste envoyée (S2CModList), et le même contrôle est refait ici sur la réponse du
 * jeu (C2SModListReply, mods + canaux) : s'il manque quelque chose, notre message part à la place de celui de Forge.
 */
final class Accueil {
    private static final String NOM = "vantagesync_accueil";
    /** Refus de Forge pour un jeu sans Forge ou d'un autre Forge (ServerLifecycleHooks.handleServerLogin), en anglais. */
    private static final String[] FORGE = { "require Forge to be installed", "not impl compatible", "not network compatible" };
    private static final String DEMARRAGE = "Server is still starting";
    /** Première version dont les traductions ont multiplayer.disconnect.outdated_client (vérifié : absente en 1.11.2, présente en 1.12). */
    private static final int PROTOCOLE_1_12 = 335;
    private static final ResourceLocation ENVELOPPE = new ResourceLocation("fml", "loginwrapper");
    private static final ResourceLocation POIGNEE = new ResourceLocation("fml", "handshake");
    private static final int S2C_MOD_LIST = 1, C2S_MOD_LIST_REPLY = 2;   // index des messages de fml:handshake (NetworkInitialization)
    private static volatile Method validerCanaux;
    /** Refus de Minecraft pour une autre version (ServerHandshakePacketListenerImpl). */
    private static final Set<String> MINECRAFT = Set.of("multiplayer.disconnect.outdated_client", "multiplayer.disconnect.outdated_server", "multiplayer.disconnect.incompatible");

    static void init() {
        MinecraftForge.EVENT_BUS.addListener((ServerAboutToStartEvent e) -> brancher(e.getServer(), false));
        MinecraftForge.EVENT_BUS.addListener((ServerStartingEvent e) -> brancher(e.getServer(), false));
        MinecraftForge.EVENT_BUS.addListener((ServerStartedEvent e) -> brancher(e.getServer(), true));
    }

    /** Appelé à chaque étape du démarrage : le canal d'écoute existe à l'une d'elles (le plus tôt possible : « démarre encore »). */
    private static void brancher(MinecraftServer serveur, boolean dernier) {
        try {
            int n = 0, deja = 0;
            for (ChannelFuture f : ecoutes(serveur.getConnection())) {
                ChannelPipeline p = f.channel().pipeline();
                if (p.get(NOM) != null) { deja++; continue; }
                p.addFirst(NOM, new Ecoute());
                n++;
            }
            if (n > 0) VantageSync.LOG.info("Vantage Sync : message d'accueil prêt pour les jeux sans Forge ou d'une autre version");
            else if (dernier && deja == 0) VantageSync.LOG.warn("Vantage Sync : aucun canal d'écoute trouvé, les jeux sans Forge verront le message de Forge");
        } catch (Throwable t) {
            if (dernier) VantageSync.LOG.warn("Vantage Sync : message d'accueil non branché, les jeux sans Forge verront le message de Forge", t);
        }
    }

    /** Champ privé List&lt;ChannelFuture&gt; de ServerConnectionListener, trouvé par son contenu (noms obfusqués en jeu). */
    private static List<ChannelFuture> ecoutes(ServerConnectionListener l) throws IllegalAccessException {
        List<ChannelFuture> r = new ArrayList<>();
        if (l == null) return r;
        for (Field f : ServerConnectionListener.class.getDeclaredFields()) {
            if (!List.class.isAssignableFrom(f.getType())) continue;
            f.setAccessible(true);
            Object v = f.get(l);
            if (!(v instanceof List<?> liste)) continue;
            synchronized (liste) { for (Object o : liste) if (o instanceof ChannelFuture c) r.add(c); }
        }
        return r;
    }

    /** Sur le canal d'écoute : chaque connexion acceptée passe ici (avant ServerBootstrapAcceptor). */
    @ChannelHandler.Sharable
    private static final class Ecoute extends ChannelInboundHandlerAdapter {
        @Override public void channelRead(ChannelHandlerContext ctx, Object msg) {
            ctx.fireChannelRead(msg);
            // Après l'accepteur : la connexion est enregistrée (tâche déjà dans sa boucle), son pipeline sera prêt.
            if (msg instanceof Channel c) try { c.eventLoop().execute(() -> poser(c, 3)); } catch (Throwable ignore) { }
        }
    }

    private static void poser(Channel c, int essais) {
        try {
            ChannelPipeline p = c.pipeline();
            if (p.get("packet_handler") != null) { if (p.get(NOM) == null) p.addBefore("packet_handler", NOM, new Message()); }
            else if (essais > 0 && c.isOpen()) c.eventLoop().execute(() -> poser(c, essais - 1));
        } catch (Throwable ignore) { }
    }

    /** Sur la connexion : note la poignée de main, remplace le motif d'un refus à l'entrée ; se retire une fois le joueur entré. */
    private static final class Message extends ChannelDuplexHandler {
        private int protocole = -1;
        private String fml;
        /** Registres de datapack retirés de la liste envoyée au jeu : à contrôler ici à sa réponse. */
        private List<ResourceLocation> registres;
        /** Réponses vides (canal de connexion d'un mod que le jeu n'a pas, ex. tacz:handshake) : Forge couperait aussitôt
         *  avec « Unexpected custom data from client » ; gardées jusqu'à la liste des mods du jeu, pour expliquer d'abord. */
        private final List<Object> retenus = new ArrayList<>();
        /** Suite de la poignée de main de Forge (registres, réglages), gardée tant que la liste des mods du jeu n'est pas
         *  contrôlée : sinon le jeu se coupe tout seul sur un registre inconnu (« Failed to synchronize registry data »). */
        private final List<Object[]> tenus = new ArrayList<>();
        private boolean attente;
        /** Questions de Forge (enveloppe fml:loginwrapper) : seules leurs réponses sont lues ici, pas celles des autres mods. */
        private final Set<Integer> enveloppes = new java.util.HashSet<>();

        @Override public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
            if (msg instanceof ClientIntentionPacket i) {
                try { protocole = i.getProtocolVersion(); fml = i.getFMLVersion(); } catch (Throwable ignore) { }
            } else if (msg instanceof ServerboundCustomQueryPacket q && enveloppes.remove(q.getTransactionId())) {
                try {
                    if (reponseVide(q)) {
                        retenus.add(q);
                        ctx.executor().schedule(() -> relacher(ctx), 5, TimeUnit.SECONDS);   // filet : jamais bloqué
                        return;
                    }
                    if (registres != null) {
                        Component refus = controler(q, registres);
                        if (refus != null) {
                            registres = null;
                            retenus.clear();
                            lacher();
                            couper(ctx, refus);
                            return;   // réponse gardée : Forge ne coupe pas avec sa propre liste
                        }
                        if (estReponseListe(q)) { registres = null; envoyer(ctx); }
                    }
                } catch (Throwable t) { VantageSync.LOG.warn("Vantage Sync : contrôle des mods à l'entrée en erreur, laissé à Forge", t); envoyer(ctx); }
                relacher(ctx);
            }
            super.channelRead(ctx, msg);
        }

        /** Comme ServerLoginPacketListenerImpl.disconnect : motif envoyé par la connexion du jeu, puis fermeture. */
        private static void couper(ChannelHandlerContext ctx, Component refus) {
            if (ctx.pipeline().get("packet_handler") instanceof Connection c) {
                // Fermeture un peu après : le jeu ferme lui-même en lisant le motif ; s'il voit la fin du flux d'abord, il perd le motif
                c.send(new ClientboundLoginDisconnectPacket(refus), PacketSendListener.thenRun(() -> ctx.executor().schedule(() -> c.disconnect(refus), 2, TimeUnit.SECONDS)));
            } else ctx.writeAndFlush(new ClientboundLoginDisconnectPacket(refus)).addListener(ChannelFutureListener.CLOSE);
        }

        /** Envoie au jeu, dans l'ordre, la suite gardée de la poignée de main. */
        private void envoyer(ChannelHandlerContext ctx) {
            attente = false;
            if (tenus.isEmpty()) return;
            List<Object[]> l = new ArrayList<>(tenus);
            tenus.clear();
            for (Object[] o : l) ctx.write(o[0], (ChannelPromise) o[1]);
            ctx.flush();
        }

        /** Jeu refusé : la suite gardée ne part pas. */
        private void lacher() {
            attente = false;
            for (Object[] o : tenus) ((ChannelPromise) o[1]).trySuccess();
            tenus.clear();
        }

        /** Rend à Forge, dans l'ordre, les réponses gardées. */
        private void relacher(ChannelHandlerContext ctx) {
            if (retenus.isEmpty()) return;
            List<Object> l = new ArrayList<>(retenus);
            retenus.clear();
            if (ctx.channel().isOpen()) for (Object o : l) ctx.fireChannelRead(o);
        }

        @Override public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
            if (msg instanceof ClientboundLoginDisconnectPacket d) {
                lacher();
                try {
                    Component nouveau = remplacer(d.getReason(), protocole, fml);
                    if (nouveau != null) {
                        msg = new ClientboundLoginDisconnectPacket(nouveau);
                        VantageSync.LOG.info("Vantage Sync : refus à l'entrée expliqué (jeu : Minecraft {}, {})", Versions.nom(protocole), fml == null || fml.isEmpty() || !fml.startsWith(NetworkConstants.FMLNETMARKER) ? "sans Forge" : fml);
                    }
                } catch (Throwable t) { VantageSync.LOG.warn("Vantage Sync : message d'accueil en erreur, motif d'origine envoyé", t); }
                super.write(ctx, msg, promise);
            } else if (msg instanceof ClientboundCustomQueryPacket q && ENVELOPPE.equals(q.getIdentifier())) {
                enveloppes.add(q.getTransactionId());
                if (attente) { tenus.add(new Object[] { msg, promise }); return; }
                try {
                    ClientboundCustomQueryPacket allege = alleger(q, this);
                    if (allege != null) msg = allege;
                    if (registres != null) {
                        attente = true;
                        ctx.executor().schedule(() -> { if (attente) envoyer(ctx); }, 15, TimeUnit.SECONDS);   // filet : jamais bloqué
                    }
                } catch (Throwable t) { registres = null; VantageSync.LOG.warn("Vantage Sync : liste de Forge laissée telle quelle", t); }
                super.write(ctx, msg, promise);
            } else if (msg instanceof ClientboundGameProfilePacket) {
                envoyer(ctx);
                super.write(ctx, msg, promise);
                ctx.pipeline().remove(this);
            } else super.write(ctx, msg, promise);
        }
    }

    /**
     * S2CModList enveloppé : rend la même liste sans ses registres de datapack (notés dans h.registres).
     * null = paquet à laisser tel quel (autre message, format inattendu, aucun registre).
     */
    static ClientboundCustomQueryPacket alleger(ClientboundCustomQueryPacket q, Message h) {
        FriendlyByteBuf in = new FriendlyByteBuf(q.getData().slice());
        if (!POIGNEE.equals(in.readResourceLocation())) return null;
        int taille = in.readVarInt();
        if (taille != in.readableBytes()) return null;
        int debut = in.readerIndex();
        if (in.readUnsignedByte() != S2C_MOD_LIST) return null;
        for (int k = in.readVarInt(); k > 0; k--) in.readUtf(0x100);                                  // mods
        for (int k = in.readVarInt(); k > 0; k--) { in.readResourceLocation(); in.readUtf(0x100); }   // canaux
        for (int k = in.readVarInt(); k > 0; k--) in.readResourceLocation();                          // registres Forge
        int coupe = in.readerIndex();
        List<ResourceLocation> dp = new ArrayList<>();
        for (int k = in.readVarInt(); k > 0; k--) dp.add(in.readResourceLocation());                  // registres de datapack
        if (in.readableBytes() != 0) return null;
        h.registres = dp;
        if (dp.isEmpty()) return null;   // rien à retirer, contrôle quand même à la réponse
        FriendlyByteBuf corps = new FriendlyByteBuf(Unpooled.buffer());
        corps.writeBytes(in, debut, coupe - debut);
        corps.writeVarInt(0);
        FriendlyByteBuf out = new FriendlyByteBuf(Unpooled.buffer());
        out.writeResourceLocation(POIGNEE);
        out.writeVarInt(corps.readableBytes());
        out.writeBytes(corps);
        return new ClientboundCustomQueryPacket(q.getTransactionId(), q.getIdentifier(), out);
    }

    /** Réponse sans contenu : le jeu ne connaît pas le canal de la question (le jeu de base répond sans données). */
    static boolean reponseVide(ServerboundCustomQueryPacket q) {
        if (q.getData() == null) return true;
        FriendlyByteBuf in = new FriendlyByteBuf(q.getData().slice());
        return POIGNEE.equals(in.readResourceLocation()) && in.readVarInt() == 0 && in.readableBytes() == 0;
    }

    static boolean estReponseListe(ServerboundCustomQueryPacket q) {
        if (q.getData() == null) return false;
        FriendlyByteBuf in = new FriendlyByteBuf(q.getData().slice());
        return POIGNEE.equals(in.readResourceLocation()) && in.readVarInt() == in.readableBytes() && in.readableBytes() > 0 && in.readUnsignedByte() == C2S_MOD_LIST_REPLY;
    }

    /** C2SModListReply : null si le jeu a tout ce qu'il faut (Forge poursuit), sinon notre motif de refus. */
    static Component controler(ServerboundCustomQueryPacket q, List<ResourceLocation> registres) throws Exception {
        if (q.getData() == null) return null;
        FriendlyByteBuf in = new FriendlyByteBuf(q.getData().slice());
        if (!POIGNEE.equals(in.readResourceLocation())) return null;
        int taille = in.readVarInt();
        if (taille != in.readableBytes() || in.readUnsignedByte() != C2S_MOD_LIST_REPLY) return null;
        HandshakeMessages.C2SModListReply r = HandshakeMessages.C2SModListReply.decode(in);
        Set<String> mods = new java.util.HashSet<>(r.getModList());
        Set<String> manquants = new TreeSet<>();
        for (ResourceLocation c : canauxRefuses(r.getChannels())) manquants.add(c.getNamespace());
        for (ResourceLocation d : registres)   // le registre d'un mod chargé ici, que le jeu n'a pas
            if (ModList.get().isLoaded(d.getNamespace()) && !mods.contains(d.getNamespace())) manquants.add(d.getNamespace());
        if (manquants.isEmpty()) return null;
        boolean avecVs = mods.contains(VantageSync.ID) && !manquants.contains(VantageSync.ID);
        VantageSync.LOG.info("Vantage Sync : entrée refusée avant Forge ({}, {} mod(s) manquant(s) : {})", avecVs ? "Vantage Sync présent" : "sans Vantage Sync", manquants.size(), String.join(", ", manquants));
        return avecVs ? modsManquants(manquants) : sansVantageSync();
    }

    /** Canaux du serveur que le jeu n'a pas (ou pas dans une version acceptée) : le contrôle même de Forge. */
    @SuppressWarnings("unchecked")
    private static Set<ResourceLocation> canauxRefuses(Map<ResourceLocation, String> canaux) throws Exception {
        Method m = validerCanaux;
        if (m == null) {
            m = NetworkRegistry.class.getDeclaredMethod("validateServerChannels", Map.class);
            m.setAccessible(true);
            validerCanaux = m;
        }
        return ((Map<ResourceLocation, String>) m.invoke(null, canaux)).keySet();
    }

    /** Forge 1.20.1 sans Vantage Sync (ou d'une version que ce serveur refuse) : même liste que pour un autre jeu. */
    static Component sansVantageSync() {
        VantageSync.Reglages r = VantageSync.REGLAGES;
        String mc = SharedConstants.getCurrentVersion().getName(), forge = ForgeVersion.getVersion();
        MutableComponent m = titre(r).append(Component.translatableWithFallback("multiplayer.disconnect.outdated_client", "Incompatible client! Please use %s", "Minecraft " + mc + " + Forge " + forge + " + Vantage Sync")
            .withStyle(s -> s.withBold(false).withColor(ChatFormatting.GRAY)));
        m.append(Component.literal("\n"));
        m.append(ligne(true, "Minecraft " + mc, null));
        m.append(ligne(true, "Forge " + forge, null));
        m.append(ligne(false, "Vantage Sync", null));
        return lien(m, r);
    }

    /** Vantage Sync présent mais mods pas encore chargés (« Plus tard » au lieu de relancer, installation coupée) : ses traductions sont là. */
    static Component modsManquants(Set<String> manquants) {
        VantageSync.Reglages r = VantageSync.REGLAGES;
        List<String> l = new ArrayList<>(manquants);
        String liste = String.join(", ", l.subList(0, Math.min(6, l.size()))) + (l.size() > 6 ? " (+" + (l.size() - 6) + ")" : "");
        return titre(r).append(Component.translatableWithFallback("vantagesync.refus.mods", "Some of the server's mods are missing. Restart Minecraft: Vantage Sync will install them.")
                .withStyle(s -> s.withBold(false).withColor(ChatFormatting.GRAY)))
            .append(Component.literal("\n"))
            .append(ligne(false, "Mods : " + liste, null));
    }

    /** null = motif laissé tel quel (refus qui ne nous concerne pas : liste blanche, bannissement, serveur plein…). */
    static Component remplacer(Component motif, int protocole, String fml) {
        ComponentContents c = motif == null ? null : motif.getContents();
        if (c instanceof TranslatableContents t && MINECRAFT.contains(t.getKey())) return incompatible(protocole, fml);
        if (c instanceof LiteralContents l) {
            for (String s : FORGE) if (l.text().contains(s)) return incompatible(protocole, fml);
            if (l.text().contains(DEMARRAGE)) return demarrage();
        }
        return null;
    }

    static Component incompatible(int protocole, String fml) {
        VantageSync.Reglages r = VantageSync.REGLAGES;
        String mc = SharedConstants.getCurrentVersion().getName(), forge = ForgeVersion.getVersion();
        String attendu = "Minecraft " + mc + " + Forge " + forge + " + Vantage Sync";
        // La phrase traduite existe dans le jeu depuis 1.12 (protocole 335) ; avant, la clé s'afficherait brute : anglais en clair
        Component phrase = protocole >= 0 && protocole < PROTOCOLE_1_12
            ? Component.literal("Incompatible client! Please use " + attendu)
            : Component.translatableWithFallback("multiplayer.disconnect.outdated_client", "Incompatible client! Please use %s", attendu);
        MutableComponent m = titre(r).append(phrase.copy().withStyle(s -> s.withBold(false).withColor(ChatFormatting.GRAY)));
        // Liste de contrôle, seulement si la poignée de main a été lue
        if (protocole >= 0) {
            boolean bonneVersion = protocole == SharedConstants.getCurrentVersion().getProtocolVersion();
            boolean avecForge = fml != null && fml.startsWith(NetworkConstants.FMLNETMARKER);
            m.append(Component.literal("\n"));
            m.append(ligne(bonneVersion, "Minecraft " + (bonneVersion ? mc : Versions.nom(protocole)), bonneVersion ? null : mc));
            // Forge : bon seulement s'il parle le même réseau ET pour la même version du jeu
            boolean bonForge = avecForge && NetworkConstants.NETVERSION.equals(fml) && bonneVersion;
            m.append(ligne(bonForge, "Forge", bonForge ? null : forge));
        }
        return lien(m, r);
    }

    /** Forge refuse tout le monde tant que le serveur démarre : aucune traduction dans le jeu, donc français et anglais. */
    static Component demarrage() {
        VantageSync.Reglages r = VantageSync.REGLAGES;
        return titre(r).append(Component.literal("⏳ Le serveur démarre, réessayez dans une minute.\n⏳ The server is starting, try again in a minute.")
            .withStyle(s -> s.withBold(false).withColor(ChatFormatting.GRAY)));
    }

    private static MutableComponent titre(VantageSync.Reglages r) {
        return Component.literal(r.nom()).withStyle(ChatFormatting.BOLD, ChatFormatting.WHITE)
            .append(Component.literal("\n\n").withStyle(s -> s.withBold(false)));
    }

    /** « ✔ Minecraft 1.20.1 » ou « ✘ Minecraft 1.21.4  →  1.20.1 » */
    private static MutableComponent ligne(boolean bon, String quoi, String attendu) {
        MutableComponent l = Component.literal("\n").withStyle(s -> s.withBold(false))
            .append(Component.literal(bon ? "✔ " : "✘ ").withStyle(bon ? ChatFormatting.GREEN : ChatFormatting.RED))
            .append(Component.literal(quoi).withStyle(ChatFormatting.WHITE));
        if (attendu != null) l.append(Component.literal("  →  ").withStyle(ChatFormatting.DARK_GRAY)).append(Component.literal(attendu).withStyle(ChatFormatting.GREEN));
        return l;
    }

    private static Component lien(MutableComponent m, VantageSync.Reglages r) {
        if (r.page() != null) m.append(Component.literal("\n\n" + Langues.aTaper(r.page())).withStyle(s -> s.withBold(false).withColor(ChatFormatting.AQUA)));
        return m;
    }

    private Accueil() { }
}
