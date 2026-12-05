package fr.vantagewl.sync;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.slf4j.Logger;

import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * Vantage Sync : le même fichier chez le joueur et sur le serveur.
 *  - joueur : au lancement, aligne ses mods sur ceux du serveur (Synchro), ajoute le serveur à la liste Multijoueur,
 *    demande de relancer le jeu si des mods ont changé (Client) ;
 *  - serveur : à la connexion, vérifie que le joueur a Vantage Sync et des mods à jour, sinon lui explique quoi faire,
 *    dans sa langue (Serveur, Textes).
 * Le panel écrit dans le .jar de chaque serveur le fichier vantagesync/serveur.json (nom, adresse, manifeste, page).
 */
@Mod(VantageSync.ID)
public final class VantageSync {
    public static final String ID = "vantagesync";
    public static final Logger LOG = LogUtils.getLogger();

    /** Réglages écrits par le panel dans le .jar ; null pour le .jar générique (rien n'est fait). */
    public record Reglages(String nom, String adresse, URI manifeste, String page) { }
    public static final Reglages REGLAGES = lireReglages();

    public VantageSync(FMLJavaModLoadingContext ctx) {
        Reseau.init();
        if (REGLAGES == null) { LOG.warn("Vantage Sync : aucun serveur dans ce fichier (vantagesync/serveur.json absent) : rien à faire"); return; }
        // Garde-fou : quoi qu'il arrive ici, le jeu (ou le serveur) démarre quand même
        try {
            if (FMLEnvironment.dist == Dist.CLIENT) Client.init(monJar());
            else Serveur.init();
        } catch (Throwable t) { LOG.error("Vantage Sync : erreur, le jeu démarre sans synchro", t); }
    }

    static Path monJar() {
        try { return ModList.getModFileById(ID).getFile().getFilePath(); } catch (Exception e) { return null; }
    }

    private static Reglages lireReglages() {
        try (InputStream in = VantageSync.class.getResourceAsStream("/vantagesync/serveur.json")) {
            if (in == null) return null;
            JsonObject o = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            URI m = URI.create(o.get("manifeste").getAsString());
            if (!"https".equals(m.getScheme()) || m.getHost() == null) throw new IllegalArgumentException("manifeste : adresse https attendue");
            return new Reglages(o.get("nom").getAsString(), o.has("adresse") ? o.get("adresse").getAsString() : null, m, o.has("page") ? o.get("page").getAsString() : null);
        } catch (Exception e) {
            LOG.error("Vantage Sync : réglages illisibles", e);
            return null;
        }
    }
}
