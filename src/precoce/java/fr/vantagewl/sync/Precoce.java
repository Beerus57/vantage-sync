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
        LOG.info("Vantage Sync : {} (Minecraft {})", monJar, versionMc());
        Path mods = jeu.resolve("mods");
        String reglages = ressource("/vantagesync/serveur.json");
        if (reglages != null) System.setProperty("vantagesync.serveur", reglages);
        try { poserNoyau(mods, monJar); } catch (Exception e) { LOG.error("Vantage Sync : mod non posé, la synchro continue", e); }
        if (reglages == null) { LOG.warn("Vantage Sync : aucun serveur dans ce fichier (vantagesync/serveur.json absent)"); return; }
        if (!cible.contains("client")) return; // serveur : le mod contrôle les joueurs, pas de synchro
        synchroniser(jeu, monJar, reglages);
    }

    private static Path monJar() {
        try { return depuisEmplacement(String.valueOf(Precoce.class.getProtectionDomain().getCodeSource().getLocation())); }
        catch (Exception e) { LOG.warn("Vantage Sync : emplacement de ce fichier inconnu", e); return null; }
    }

    /**
     * jar:file:///…/x.jar!/ (Forge 26.3), union:/…/x.jar%2394!/ (Forge 1.20.1, securejarhandler) ou file:/…/x.jar → chemin du .jar.
     * (Path.of sur l'URI jar: rendait « / » dans le .jar : jamais le fichier lui-même.)
     */
    static Path depuisEmplacement(String u) throws Exception {
        if (u.startsWith("jar:")) { u = u.substring("jar:".length()); int i = u.indexOf("!/"); if (i >= 0) u = u.substring(0, i); }
        if (u.startsWith("union:")) {
            String s = u.substring("union:".length());
            for (String fin : new String[] { "%23", "#", "!" }) { int i = s.indexOf(fin); if (i >= 0) s = s.substring(0, i); }
            return Path.of(URI.create("file://" + (s.startsWith("/") ? "" : "/") + s.replace(" ", "%20"))).toAbsolutePath().normalize();
        }
        return Path.of(URI.create(u)).toAbsolutePath().normalize();
    }

    private static String ressource(String nom) throws Exception {
        try (InputStream in = Precoce.class.getResourceAsStream(nom)) {
            return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /**
     * Pose (ou met à jour) le mod de la version de Minecraft lancée (vantagesync/noyau-&lt;version&gt;.jar), et met de côté
     * tout autre .jar qui déclare le mod vantagesync : anciennes copies, ou mod d'une autre version (il empêcherait le jeu de démarrer).
     * Version sans mod prévu : rien n'est posé, la synchro tourne quand même.
     */
    private static void poserNoyau(Path mods, Path monJar) throws Exception {
        Files.createDirectories(mods);
        Path noyau = mods.resolve(NOYAU);
        String mc = versionMc();
        String entree = choisirNoyau(mc);
        if (entree == null) LOG.warn("Vantage Sync : pas de mod prévu pour Minecraft {} ; synchro seule", mc);
        else try (InputStream in = Precoce.class.getResourceAsStream("/" + entree)) {
            if (in == null) throw new IllegalStateException(entree + " absent de ce fichier");
            byte[] octets = in.readAllBytes();
            Path tmp = mods.resolve(NOYAU + ".vs-tmp");
            Files.write(tmp, octets);
            if (Files.isRegularFile(noyau) && Synchro.sha1De(noyau).equals(Synchro.sha1De(tmp))) Files.delete(tmp);
            else { remplacer(tmp, noyau, octets); LOG.info("Vantage Sync : mod {} posé dans mods/{}", entree, NOYAU); }
        }
        try (DirectoryStream<Path> d = Files.newDirectoryStream(mods, "*.jar")) {
            for (Path p : d) {
                Path n = p.toAbsolutePath().normalize();
                if ((entree != null && n.equals(noyau.toAbsolutePath().normalize())) || n.equals(monJar) || !declareVantageSync(p)) continue;
                Path cote = mods.resolveSibling("mods-vantagesync-doublons");
                Files.createDirectories(cote);
                Files.move(p, cote.resolve(p.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                LOG.warn("Vantage Sync : copie mise de côté (ancienne ou d'une autre version) : {}", p.getFileName());
            }
        }
    }

    /**
     * Windows refuse parfois de remplacer un .jar que le lanceur ou l'antivirus tient ouvert (AccessDeniedException) :
     * on réessaie, puis on réécrit le fichier en place (droit d'écriture seulement), sinon l'ancien est mis de côté.
     */
    static void remplacer(Path tmp, Path cible, byte[] octets) throws Exception {
        Exception derniere = null;
        for (int i = 0; i < 6; i++) {
            try { Files.move(tmp, cible, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); return; }
            catch (Exception e) { derniere = e; Thread.sleep(250); }
        }
        try { Files.write(cible, octets); Files.deleteIfExists(tmp); return; } catch (Exception e) { derniere.addSuppressed(e); }
        try {
            Path cote = cible.getParent().resolveSibling("mods-vantagesync-doublons");
            Files.createDirectories(cote);
            Files.move(cible, cote.resolve(cible.getFileName() + "-" + System.currentTimeMillis()), StandardCopyOption.REPLACE_EXISTING);
            Files.move(tmp, cible, StandardCopyOption.REPLACE_EXISTING);
            return;
        } catch (Exception e) { derniere.addSuppressed(e); }
        throw derniere;
    }

    private static final Pattern FMLLOADER = Pattern.compile("fmlloader-(\\d[^/!]*?)-\\d+(?:\\.\\d+)*\\.jar");

    /** Version de Minecraft lancée : FML la connaît, et le nom de son .jar la porte (fmlloader-1.20.1-47.4.28.jar). */
    static String versionMc() {
        try {
            var v = net.minecraftforge.fml.loading.FMLLoader.versionInfo();
            if (v != null && v.mcVersion() != null) return v.mcVersion();
        } catch (Throwable ignore) { }
        try {
            var m = FMLLOADER.matcher(String.valueOf(net.minecraftforge.fml.loading.FMLLoader.class.getProtectionDomain().getCodeSource().getLocation()));
            if (m.find()) return m.group(1);
        } catch (Throwable ignore) { }
        return null;
    }

    private static String choisirNoyau(String mc) {
        for (String e : candidats(mc)) if (Precoce.class.getResource("/" + e) != null) return e;
        return null;
    }

    /** Ordre d'essai : version exacte, puis de moins en moins précise (26.3.1 → noyau-26.3.1, noyau-26.3) ; jamais la seule version majeure. */
    static List<String> candidats(String mc) {
        List<String> l = new java.util.ArrayList<>();
        for (String v = mc; v != null && v.indexOf('.') > 0; v = v.substring(0, v.lastIndexOf('.'))) l.add("vantagesync/noyau-" + v + ".jar");
        return l;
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
        Synchro synchro = new Synchro(jeu, manifeste, monJar, (t) -> LOG.info("Vantage Sync : {}", t)).versionLancee(versionMc());
        Synchro.Resultat r = synchro.lancer(new Synchro.Avancement() {
            public void debut(int total) { if (total > 0) barre[0] = StartupNotificationManager.addProgressBar("Vantage Sync · " + nom, total); }
            public void fait(int n, String chemin) { if (barre[0] != null) { barre[0].setAbsolute(n); barre[0].label("Vantage Sync · " + n + " / " + barre[0].steps()); } }
        });
        if (barre[0] != null) barre[0].complete();
        try { Activation.appliquer(jeu, Activation.lire(synchro.manifesteLu()), (t) -> LOG.info("Vantage Sync : {}", t)); }
        catch (Throwable t) { LOG.warn("Vantage Sync : packs non activés", t); }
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
