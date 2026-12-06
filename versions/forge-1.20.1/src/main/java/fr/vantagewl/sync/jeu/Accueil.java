package fr.vantagewl.sync.jeu;

import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.LiteralContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.login.ClientboundGameProfilePacket;
import net.minecraft.network.protocol.login.ClientboundLoginDisconnectPacket;
import net.minecraft.server.network.ServerConnectionListener;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.versions.forge.ForgeVersion;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Forge 1.20.1, côté serveur : un jeu sans Forge, ou d'une autre version de Minecraft, est refusé pendant la poignée de
 * main, avant que Serveur ne voie le joueur. Le motif envoyé (texte anglais de Forge, ou « client incompatible » de
 * Minecraft) est remplacé par le nôtre : nom du serveur, ce qu'il faut exactement, lien vers le guide.
 * La langue du jeu n'est pas encore connue à ce moment : la phrase vient des traductions du jeu lui-même
 * (multiplayer.disconnect.outdated_client), elle s'affiche donc dans sa langue.
 * Branché sur les canaux d'écoute du serveur : chaque nouvelle connexion reçoit un gestionnaire, retiré dès l'entrée.
 */
final class Accueil {
    private static final String NOM = "vantagesync_accueil";
    /** Refus de Forge (ServerLifecycleHooks.handleServerLogin), en anglais et sans traduction. */
    private static final String[] FORGE = { "require Forge to be installed", "not impl compatible", "not network compatible" };
    /** Refus de Minecraft pour une autre version (ServerHandshakePacketListenerImpl). */
    private static final Set<String> MINECRAFT = Set.of("multiplayer.disconnect.outdated_client", "multiplayer.disconnect.outdated_server", "multiplayer.disconnect.incompatible");

    static void init() { MinecraftForge.EVENT_BUS.addListener(Accueil::demarre); }

    private static void demarre(ServerStartedEvent e) {
        try {
            int n = 0;
            for (ChannelFuture f : ecoutes(e.getServer().getConnection())) {
                ChannelPipeline p = f.channel().pipeline();
                if (p.get(NOM) == null) { p.addFirst(NOM, new Ecoute()); n++; }
            }
            if (n > 0) VantageSync.LOG.info("Vantage Sync : message d'accueil prêt pour les jeux sans Forge ou d'une autre version");
            else VantageSync.LOG.warn("Vantage Sync : aucun canal d'écoute trouvé, les jeux sans Forge verront le message de Forge");
        } catch (Throwable t) { VantageSync.LOG.warn("Vantage Sync : message d'accueil non branché, les jeux sans Forge verront le message de Forge", t); }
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

    /** Sur la connexion : remplace le motif d'un refus à l'entrée ; se retire une fois le joueur entré. */
    private static final class Message extends ChannelOutboundHandlerAdapter {
        @Override public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
            if (msg instanceof ClientboundLoginDisconnectPacket d) {
                try { if (concerne(d.getReason())) msg = new ClientboundLoginDisconnectPacket(texte()); }
                catch (Throwable t) { VantageSync.LOG.warn("Vantage Sync : message d'accueil en erreur, motif d'origine envoyé", t); }
                super.write(ctx, msg, promise);
            } else if (msg instanceof ClientboundGameProfilePacket) {
                super.write(ctx, msg, promise);
                ctx.pipeline().remove(this);
            } else super.write(ctx, msg, promise);
        }
    }

    static boolean concerne(Component motif) {
        ComponentContents c = motif == null ? null : motif.getContents();
        if (c instanceof TranslatableContents t) return MINECRAFT.contains(t.getKey());
        if (c instanceof LiteralContents l) { for (String s : FORGE) if (l.text().contains(s)) return true; }
        return false;
    }

    /**
     * Nom du serveur
     * « Client incompatible ! Veuillez utiliser Minecraft 1.20.1 + Forge 47.4.x + Vantage Sync » (langue du jeu)
     * lien du guide
     */
    static Component texte() {
        VantageSync.Reglages r = VantageSync.REGLAGES;
        String attendu = "Minecraft " + SharedConstants.getCurrentVersion().getName() + " + Forge " + ForgeVersion.getVersion() + " + Vantage Sync";
        MutableComponent m = Component.literal(r.nom()).withStyle(ChatFormatting.BOLD, ChatFormatting.WHITE)
            .append(Component.literal("\n\n").withStyle(s -> s.withBold(false)))
            .append(Component.translatableWithFallback("multiplayer.disconnect.outdated_client", "Incompatible client! Please use %s", attendu)
                .withStyle(s -> s.withBold(false).withColor(ChatFormatting.GRAY)));
        if (r.page() != null)
            m.append(Component.literal("\n\n" + r.page()).withStyle(s -> s.withBold(false).withColor(ChatFormatting.AQUA)));
        return m;
    }

    private Accueil() { }
}
