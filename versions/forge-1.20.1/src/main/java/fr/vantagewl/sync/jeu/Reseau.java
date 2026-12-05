package fr.vantagewl.sync.jeu;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.Supplier;

/**
 * Forge 1.20.1 : un seul message, juste après l'entrée du joueur (pas de phase de configuration dans cette version).
 * Le serveur envoie Bonjour(sa génération) ; Vantage Sync côté joueur répond Bonjour(la sienne).
 * Canal facultatif des deux côtés : sa seule absence ne bloque rien chez Forge, c'est Serveur qui décide et explique.
 */
public final class Reseau {
    public record Bonjour(String generation, boolean relance) {
        void ecrire(FriendlyByteBuf b) { b.writeUtf(generation, 64); b.writeBoolean(relance); }
        static Bonjour lire(FriendlyByteBuf b) { return new Bonjour(b.readUtf(64), b.readBoolean()); }
    }

    private static final String VERSION = "1";
    public static final SimpleChannel CANAL = NetworkRegistry.newSimpleChannel(new ResourceLocation(VantageSync.ID, "bonjour"),
        () -> VERSION, NetworkRegistry.acceptMissingOr(VERSION), NetworkRegistry.acceptMissingOr(VERSION));

    static void init() { CANAL.registerMessage(0, Bonjour.class, Bonjour::ecrire, Bonjour::lire, Reseau::recu); }

    private static void recu(Bonjour b, Supplier<NetworkEvent.Context> s) {
        NetworkEvent.Context ctx = s.get();
        ctx.setPacketHandled(true);
        if (ctx.getDirection().getReceptionSide().isClient()) ctx.enqueueWork(() -> Client.repondre(b));
        else if (ctx.getSender() != null) ctx.enqueueWork(() -> Serveur.reponse(ctx.getSender(), b));
    }

    private Reseau() { }
}
