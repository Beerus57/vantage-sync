package fr.vantagewl.sync;

import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Cœur commun à tous les chargeurs. Chaque point d'entrée (ModLauncher, NeoForge récent, Fabric/Quilt, Forge 1.8–1.12)
 * décrit le lancement (Contexte) et appelle lancer() le plus tôt possible : chez le joueur, avant que le chargeur ne lise
 * les mods quand il le permet. Rien ici ne doit empêcher le jeu de démarrer.
 */
public final class Demarrage {
    static final String NOYAU = "VantageSync-noyau.jar";
    private static final Pattern ID = Pattern.compile("(?m)^\\s*modId\\s*=\\s*\"vantagesync\"");

    /** Ce que le point d'entrée sait du lancement. */
    public static final class Contexte {
        public Path jeu;
        public boolean client;
        public String mc;          // version de Minecraft lancée (null si inconnue : pas de contrôle de version)
        public String chargeur;    // forge, neoforge, fabric, quilt
        public Path monJar;
        public Barre barre;        // barre de progression du chargeur (null : fenêtre à nous si possible)
        /** Le chargeur a déjà lu les mods (Fabric, Quilt) : si des mods changent, le jeu est relancé. */
        public Relance relance;
    }

    /** Barre de progression du chargeur. */
    public interface Barre {
        void debut(String titre, int total);
        void avance(int n, int total);
        void fin();
    }

    /**
     * Relance du jeu quand le chargeur a lu les mods avant la synchro : rend la commande complète, ou null si ce résultat
     * n'en demande pas (Fabric : tout mod changé ; Forge : seulement un jar qui se charge au démarrage, coremod ou service).
     */
    public interface Relance {
        List<String> commande(Synchro.Resultat r) throws Exception;
    }

    public static void lancer(Contexte c) {
        try { lancerSansFiltet(c); }
        catch (Throwable t) { Journal.erreur("erreur au démarrage, le jeu démarre quand même", t); }
    }

    private static void lancerSansFiltet(Contexte c) throws Exception {
        if (System.getProperty("vantagesync.fait") != null) return; // déjà passé dans ce processus (deux points d'entrée)
        System.setProperty("vantagesync.fait", c.chargeur);
        if (c.monJar == null) c.monJar = chercherMonJar(c.jeu.resolve("mods")); // Quilt : jar vu à travers un système de fichiers à lui
        boolean essai = "client".equals(System.getProperty("vantagesync.essai")); // banc : synchro sur un serveur dédié
        Journal.info(c.monJar + " · " + c.chargeur + " · Minecraft " + (c.mc == null ? "?" : c.mc) + (c.client ? " · joueur" : " · serveur"));
        Path mods = c.jeu.resolve("mods");
        String reglages = Outils.ressource("/vantagesync/serveur.json");
        if (reglages != null) System.setProperty("vantagesync.serveur", reglages);
        try { poserNoyau(mods, c); } catch (Exception e) { Journal.warn("mod non posé, la synchro continue", e); }
        if (reglages == null) { Journal.info("aucun serveur dans ce fichier (vantagesync/serveur.json absent)"); return; }
        if (!c.client && !essai) return; // serveur : pas de synchro (le mod en jeu contrôle les joueurs là où il existe)
        Map<String, Object> o = Json.lireObjet(reglages);
        URI manifeste = URI.create(String.valueOf(Json.texte(o, "manifeste")));
        if (!"https".equals(manifeste.getScheme()) || manifeste.getHost() == null) throw new IllegalArgumentException("manifeste : adresse https attendue");
        String nom = Json.texte(o, "nom") == null ? "Vantage" : Json.texte(o, "nom");
        if (c.client) try {
            if (ListeServeurs.ajouter(c.jeu, nom, Json.texte(o, "adresse"))) Journal.info(nom + " ajouté à la liste Multijoueur");
        } catch (Exception e) { Journal.warn("liste Multijoueur non modifiée", e); }
        synchroniser(c, manifeste, nom);
    }

    private static void synchroniser(Contexte c, URI manifeste, String nom) {
        final Barre barre = c.barre != null ? c.barre : (c.client ? Fenetre.siPossible() : null);
        final String titre = "Vantage Sync · " + nom;
        Synchro synchro = new Synchro(c.jeu, manifeste, c.monJar, (t) -> Journal.info(t)).versionLancee(c.mc);
        Synchro.Resultat r;
        try {
            r = synchro.lancer(new Synchro.Avancement() {
                int total;
                public void debut(int t) { total = t; if (t > 0 && barre != null) try { barre.debut(titre, t); } catch (Throwable x) { Journal.warn("barre de progression", x); } }
                public void fait(int n, String chemin) { if (barre != null) try { barre.avance(n, total); } catch (Throwable ignore) { } }
            });
        } finally { if (barre != null) try { barre.fin(); } catch (Throwable ignore) { } }
        try { Activation.appliquer(c.jeu, Activation.lire(synchro.manifesteLu()), (t) -> Journal.info(t)); }
        catch (Throwable t) { Journal.warn("packs non activés", t); }
        Path maj = synchro.majDuMod();
        if (maj != null) try { MiseAJour.programmer(maj, c.monJar); } catch (Exception x) { Journal.warn("mise à jour non programmée", x); }
        Map<String, Object> res = new LinkedHashMap<String, Object>();
        res.put("generation", r.generation());
        res.put("erreurs", r.erreurs());
        System.setProperty("vantagesync.resultat", Json.ecrire(res));
        Journal.info((r.installes() + r.remplaces() + r.retires()) + " changement(s) avant le chargement des mods");
        if (c.relance != null) relancer(c.relance, r);
    }

    /**
     * Le chargeur avait déjà lu les mods : le jeu est relancé à l'identique, ce processus attend la fin du nouveau et rend
     * son code de sortie (le lanceur voit un seul jeu, du début à la fin). Une seule relance : jamais de boucle.
     */
    private static void relancer(Relance relance, Synchro.Resultat r) {
        List<String> cmd;
        try { cmd = relance.commande(r); } catch (Throwable t) { Journal.warn("relance impossible : nouveaux mods au prochain lancement", t); return; }
        if (cmd == null) return; // pas nécessaire
        if (System.getProperty("vantagesync.relance") != null) { Journal.info("mods changés après relance : pris en compte au prochain lancement"); return; }
        if (cmd.isEmpty()) { Journal.info("relance impossible avec ce lanceur : nouveaux mods au prochain lancement"); return; }
        List<String> l = new ArrayList<String>(cmd);
        l.add(1, "-Dvantagesync.relance=1");
        Journal.info("mods mis à jour : relance du jeu pour les charger");
        try {
            Process p = new ProcessBuilder(l).inheritIO().start();
            int code = p.waitFor();
            System.exit(code);
        } catch (Throwable t) { Journal.warn("relance échouée : nouveaux mods au prochain lancement", t); }
    }

    /**
     * Forge : pose (ou met à jour) le mod de la version lancée (vantagesync/noyau-&lt;version&gt;.jar), et met de côté
     * tout autre .jar qui déclare le mod vantagesync (ancienne copie, autre version, autre chargeur : il empêcherait le jeu
     * de démarrer). Ailleurs, ou version sans mod prévu : rien n'est posé, la synchro tourne quand même.
     */
    private static void poserNoyau(Path mods, Contexte c) throws Exception {
        Files.createDirectories(mods);
        Path noyau = mods.resolve(NOYAU);
        String entree = "forge".equals(c.chargeur) ? choisirNoyau(c.mc) : null;
        if (entree == null) Journal.info("pas de mod en jeu pour " + c.chargeur + " " + c.mc + " : synchro seule");
        else try (InputStream in = Demarrage.class.getResourceAsStream("/" + entree)) {
            if (in == null) throw new IllegalStateException(entree + " absent de ce fichier");
            byte[] octets = Outils.lire(in, 64L << 20);
            Path tmp = mods.resolve(NOYAU + ".vs-tmp");
            Files.write(tmp, octets);
            if (Files.isRegularFile(noyau) && Synchro.sha1De(noyau).equals(Synchro.sha1De(tmp))) Files.delete(tmp);
            else { remplacer(tmp, noyau, octets); Journal.info("mod " + entree + " posé dans mods/" + NOYAU); }
        }
        Path moi = c.monJar == null ? null : c.monJar.toAbsolutePath().normalize();
        List<Path> jars = new ArrayList<Path>();
        try (DirectoryStream<Path> d = Files.newDirectoryStream(mods, "*.jar")) { for (Path p : d) jars.add(p); }
        for (Path p : jars) {
            Path n = p.toAbsolutePath().normalize();
            if ((entree != null && n.equals(noyau.toAbsolutePath().normalize())) || n.equals(moi) || !declareVantageSync(p)) continue;
            Path cote = mods.resolveSibling("mods-vantagesync-doublons");
            Files.createDirectories(cote);
            Files.move(p, cote.resolve(p.getFileName()), StandardCopyOption.REPLACE_EXISTING);
            Journal.info("copie mise de côté (ancienne, ou d'une autre version) : " + p.getFileName());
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

    static String choisirNoyau(String mc) {
        for (String e : candidats(mc)) if (Demarrage.class.getResource("/" + e) != null) return e;
        return null;
    }

    /** Ordre d'essai : version exacte, puis de moins en moins précise (26.3.1 → noyau-26.3.1, noyau-26.3) ; jamais la seule version majeure. */
    static List<String> candidats(String mc) {
        List<String> l = new ArrayList<String>();
        for (String v = mc; v != null && v.indexOf('.') > 0; v = v.substring(0, v.lastIndexOf('.'))) l.add("vantagesync/noyau-" + v + ".jar");
        return l;
    }

    /** Un mod Forge/NeoForge « vantagesync » (mods.toml) : le nôtre, d'une autre version. */
    private static boolean declareVantageSync(Path jar) {
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(jar.toFile())) {
            for (String nom : new String[] { "META-INF/mods.toml", "META-INF/neoforge.mods.toml" }) {
                java.util.zip.ZipEntry e = z.getEntry(nom);
                if (e != null && ID.matcher(new String(Outils.lire(z.getInputStream(e), 1 << 20), StandardCharsets.UTF_8)).find()) return true;
            }
            return false;
        } catch (Exception e) { return false; }
    }

    /**
     * jar:file:///…/x.jar!/ (Forge 26.3), union:/…/x.jar%2394!/ (Forge 1.17–1.20, securejarhandler), file:/…/x.jar → chemin du .jar.
     */
    public static Path depuisEmplacement(String u) throws Exception {
        if (u.startsWith("jar:")) { u = u.substring("jar:".length()); int i = u.indexOf("!/"); if (i >= 0) u = u.substring(0, i); }
        if (u.startsWith("union:")) {
            String s = u.substring("union:".length());
            for (String fin : new String[] { "%23", "#", "!" }) { int i = s.indexOf(fin); if (i >= 0) s = s.substring(0, i); }
            return Paths.get(URI.create("file://" + (s.startsWith("/") ? "" : "/") + s.replace(" ", "%20"))).toAbsolutePath().normalize();
        }
        return Paths.get(URI.create(u)).toAbsolutePath().normalize();
    }

    /** Le .jar de mods/ qui contient ce service (notre propre classe), le plus récent s'il y en a plusieurs. */
    static Path chercherMonJar(Path mods) {
        Path trouve = null;
        try (DirectoryStream<Path> d = Files.newDirectoryStream(mods, "*.jar")) {
            for (Path p : d) try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(p.toFile())) {
                if (z.getEntry("fr/vantagewl/sync/Demarrage.class") == null) continue;
                if (trouve == null || Files.getLastModifiedTime(p).compareTo(Files.getLastModifiedTime(trouve)) > 0) trouve = p;
            } catch (Exception ignore) { }
        } catch (Exception ignore) { }
        return trouve == null ? null : trouve.toAbsolutePath().normalize();
    }

    /** Emplacement du .jar d'une de nos classes ; null s'il est inconnu (développement). */
    public static Path monJar(Class<?> c) {
        try {
            Path p = depuisEmplacement(String.valueOf(c.getProtectionDomain().getCodeSource().getLocation()));
            return Files.isRegularFile(p) ? p : null;
        } catch (Exception e) { Journal.warn("emplacement de ce fichier inconnu", e); return null; }
    }

    /** Arguments du programme Java en cours (sun.java.command : classe principale puis arguments). */
    public static String[] argumentsLancement() {
        String cmd = System.getProperty("sun.java.command", "");
        return cmd.isEmpty() ? new String[0] : cmd.split(" ");
    }

    /** Valeur d'une option --nom valeur de la ligne de commande ; null si absente. */
    public static String argument(String nom) {
        String[] a = argumentsLancement();
        for (int i = 0; i + 1 < a.length; i++) if (a[i].equals(nom)) return a[i + 1];
        return null;
    }

    /** Dossier du jeu : --gameDir de la ligne de commande, sinon le dossier courant. */
    public static Path dossierJeu() {
        String g = argument("--gameDir");
        return (g != null ? Paths.get(g) : Paths.get("")).toAbsolutePath().normalize();
    }

    private Demarrage() { }
}
