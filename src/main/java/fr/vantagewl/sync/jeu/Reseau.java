package fr.vantagewl.sync.jeu;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.SimpleChannel;

/**
 * Un seul message, pendant la configuration de la connexion :
 * le serveur envoie Bonjour(sa génération) ; Vantage Sync côté joueur répond Bonjour(la sienne, relance en attente ?).
 * Canal facultatif : sa seule absence ne bloque rien chez Forge, c'est Serveur qui décide et explique.
 */
public final class Reseau {
    public record Bonjour(String generation, boolean relance) {
        static final StreamCodec<FriendlyByteBuf, Bonjour> CODEC = StreamCodec.ofMember(Bonjour::ecrire, Bonjour::lire);
        void ecrire(FriendlyByteBuf b) { b.writeUtf(generation, 64); b.writeBoolean(relance); }
        static Bonjour lire(FriendlyByteBuf b) { return new Bonjour(b.readUtf(64), b.readBoolean()); }
    }

    public static final SimpleChannel CANAL = ChannelBuilder
        .named(Identifier.fromNamespaceAndPath(VantageSync.ID, "bonjour"))
        .networkProtocolVersion(1)   // avant optional() : optional() reprend la version déjà fixée
        .optional()
        .simpleChannel()
            .configuration()
                .bidirectional()
                    .add(Bonjour.class, Bonjour.CODEC, Reseau::recu)
        .build();

    static void init() { /* charge la classe : le canal est déclaré des deux côtés */ }

    private static void recu(Bonjour b, CustomPayloadEvent.Context ctx) {
        ctx.setPacketHandled(true);
        if (ctx.isClientSide()) Client.repondre(b, ctx.getConnection());
        else ctx.enqueueWork(() -> Serveur.reponse(ctx.getConnection(), b));
    }

    private Reseau() { }
}
