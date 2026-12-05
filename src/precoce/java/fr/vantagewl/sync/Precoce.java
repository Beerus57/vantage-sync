package fr.vantagewl.sync;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import cpw.mods.modlauncher.api.IEnvironment;
import cpw.mods.modlauncher.api.ITransformationService;
import cpw.mods.modlauncher.api.ITransformer;
import net.minecraftforge.fml.loading.progress.ProgressMeter;
import net.minecraftforge.fml.loading.progress.StartupNotificationManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Service de démarrage : Forge le lance avant de lire les mods. Chez le joueur, la synchro a donc lieu avant que
 * Forge ne vérifie les mods et leurs dépendances : un pack réparé côté serveur répare le joueur au lancement suivant,
 * sans relance. Ce .jar n'est pas un mod : il pose le mod (vantagesync/noyau.jar) dans mods/VantageSync-noyau.jar.
 * Rien ici ne doit empêcher le jeu de démarrer.
 */
public final class Precoce implements ITransformationService {
    private static final Logger LOG = LogManager.getLogger("Vantage Sync");
    static final String NOYAU = "VantageSync-noyau.jar";
    private static final Pattern ID = Pattern.compile("(?m)^\\s*modId\\s*=\\s*\"vantagesync\"");

    @Override public String name() { return "vantagesync"; }
    @Override public void onLoad(IEnvironment env, Set<String> autres) { }
    @Override public List<ITransformer> transformers() { return List.of(); }

    @Override
    public void initialize(IEnvironment env) {
        try { demarrer(env); } catch (Throwable t) { LOG.error("Vantage Sync : erreur au démarrage, le jeu démarre quand même", t); }
    }

    private void demarrer(IEnvironment env) throws Exception {
        Path jeu = env.getProperty(IEnvironment.Keys.GAMEDIR.get()).orElse(Path.of(".")).toAbsolutePath().normalize();
        String cible = env.getProperty(IEnvironment.Keys.LAUNCHTARGET.get()).orElse("");
        Path monJar = monJar();
        Path mods = jeu.resolve("mods");
        String reglages = ressource("/vantagesync/serveur.json");
        if (reglages != null) System.setProperty("vantagesync.serveur", reglages);
        poserNoyau(mods, monJar);
        if (reglages == null) { LOG.warn("Vantage Sync : aucun serveur dans ce fichier (vantagesync/serveur.json absent)"); return; }
        if (!cible.contains("client")) return; // serveur : le mod contrôle les joueurs, pas de synchro
        synchroniser(jeu, monJar, reglages);
    }

    private static Path monJar() {
        try { return Path.of(Precoce.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toAbsolutePath().normalize(); }
        catch (Exception e) { return null; }
    }

    private static String ressource(String nom) throws Exception {
        try (InputStream in = Precoce.class.getResourceAsStream(nom)) {
            return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** Pose (ou met à jour) le mod, et met de côté tout autre .jar qui déclare le mod vantagesync (anciennes versions). */
    private static void poserNoyau(Path mods, Path monJar) throws Exception {
        Files.createDirectories(mods);
        Path noyau = mods.resolve(NOYAU);
        try (InputStream in = Precoce.class.getResourceAsStream("/vantagesync/noyau.jar")) {
            if (in == null) throw new IllegalStateException("vantagesync/noyau.jar absent de ce fichier");
            byte[] octets = in.readAllBytes();
            Path tmp = mods.resolve(NOYAU + ".vs-tmp");
            Files.write(tmp, octets);
            if (Files.isRegularFile(noyau) && Synchro.sha1De(noyau).equals(Synchro.sha1De(tmp))) Files.delete(tmp);
            else { Files.move(tmp, noyau, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); LOG.info("Vantage Sync : mod posé dans mods/{}", NOYAU); }
        }
        try (DirectoryStream<Path> d = Files.newDirectoryStream(mods, "*.jar")) {
            for (Path p : d) {
                Path n = p.toAbsolutePath().normalize();
                if (n.equals(noyau.toAbsolutePath().normalize()) || n.equals(monJar) || !declareVantageSync(p)) continue;
                Path cote = mods.resolveSibling("mods-vantagesync-doublons");
                Files.createDirectories(cote);
                Files.move(p, cote.resolve(p.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                LOG.warn("Vantage Sync : ancienne copie mise de côté : {}", p.getFileName());
            }
        }
    }

    private static boolean declareVantageSync(Path jar) {
        try (var z = new java.util.zip.ZipFile(jar.toFile())) {
            var e = z.getEntry("META-INF/mods.toml");
            return e != null && ID.matcher(new String(z.getInputStream(e).readNBytes(1 << 20), StandardCharsets.UTF_8)).find();
        } catch (Exception e) { return false; }
    }

    private static void synchroniser(Path jeu, Path monJar, String reglages) {
        JsonObject o = JsonParser.parseString(reglages).getAsJsonObject();
        URI manifeste = URI.create(o.get("manifeste").getAsString());
        if (!"https".equals(manifeste.getScheme()) || manifeste.getHost() == null) throw new IllegalArgumentException("manifeste : adresse https attendue");
        String nom = o.get("nom").getAsString();
        ProgressMeter[] barre = {null};
        Synchro synchro = new Synchro(jeu, manifeste, monJar, (t) -> LOG.info("Vantage Sync : {}", t));
        Synchro.Resultat r = synchro.lancer(new Synchro.Avancement() {
            public void debut(int total) { if (total > 0) barre[0] = StartupNotificationManager.addProgressBar("Vantage Sync · " + nom, total); }
            public void fait(int n, String chemin) { if (barre[0] != null) { barre[0].setAbsolute(n); barre[0].label("Vantage Sync · " + n + " / " + barre[0].steps()); } }
        });
        if (barre[0] != null) barre[0].complete();
        Path maj = synchro.majDuMod();
        if (maj != null) try { MiseAJour.programmer(maj, monJar); } catch (Exception x) { LOG.warn("Vantage Sync : mise à jour non programmée", x); }
        JsonObject res = new JsonObject();
        res.addProperty("generation", r.generation());
        JsonArray erreurs = new JsonArray();
        r.erreurs().forEach(erreurs::add);
        res.add("erreurs", erreurs);
        System.setProperty("vantagesync.resultat", res.toString());
        LOG.info("Vantage Sync : {} changement(s) avant le chargement des mods", r.installes() + r.remplaces() + r.retires());
    }
}
