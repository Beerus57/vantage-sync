package fr.vantagewl.sync.jeu;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.slf4j.Logger;

import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/**
 * Vantage Sync, partie mod (posée dans mods/ par le service de démarrage fr.vantagewl.sync.Precoce, qui a déjà synchronisé).
 *  - joueur : ajoute le serveur à la liste Multijoueur, signale les fichiers en échec (Client) ;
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
            if (FMLEnvironment.dist == Dist.CLIENT) Client.init();
            else Serveur.init();
        } catch (Throwable t) { LOG.error("Vantage Sync : erreur, le jeu démarre quand même", t); }
    }

    /** serveur.json : transmis par le service de démarrage (propriété système), ou dans ce .jar (développement). */
    private static Reglages lireReglages() {
        try (InputStream in = VantageSync.class.getResourceAsStream("/vantagesync/serveur.json")) {
            String texte = System.getProperty("vantagesync.serveur");
            if (texte == null && in != null) texte = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            if (texte == null) return null;
            JsonObject o = JsonParser.parseString(texte).getAsJsonObject();
            URI m = URI.create(o.get("manifeste").getAsString());
            if (!"https".equals(m.getScheme()) || m.getHost() == null) throw new IllegalArgumentException("manifeste : adresse https attendue");
            return new Reglages(o.get("nom").getAsString(), o.has("adresse") ? o.get("adresse").getAsString() : null, m, o.has("page") ? o.get("page").getAsString() : null);
        } catch (Exception e) {
            LOG.error("Vantage Sync : réglages illisibles", e);
            return null;
        }
    }
}
