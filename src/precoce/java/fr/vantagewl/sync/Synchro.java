package fr.vantagewl.sync;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Aligne le dossier du jeu sur le manifeste publié par le panel (vantage-sync.json) :
 * installe ce qui manque, remplace ce qui a changé, retire ce que le serveur a retiré.
 * Ne touche qu'aux fichiers qu'il a lui-même posés (liste dans vantagesync/etat.json), et jamais à son propre .jar.
 * Sans dépendance à Minecraft ni à Gson, en Java 8 : le même code tourne sur toutes les versions (voir Banc).
 */
public final class Synchro {
    /** Hôtes d'où un fichier peut venir : CDN officiels des mods, et le serveur des packs du panel. */
    static final Set<String> HOTES = Collections.unmodifiableSet(new HashSet<String>(Arrays.asList("cdn.modrinth.com", "edge.forgecdn.net", "mediafilez.forgecdn.net")));
    /** Dossiers que le serveur peut remplir chez le joueur. */
    static final Pattern CHEMIN = Pattern.compile("^(mods|config|defaultconfigs|kubejs|resourcepacks|shaderpacks|global_packs|datapacks|emotes|scripts|openloader)/[\\w .+()\\[\\]'&,!-]+(/[\\w .+()\\[\\]'&,!-]+)*$");
    static final long MAX_FICHIER = 256L << 20;
    static final int MAX_FICHIERS = 2000;

    public static final class Resultat {
        private final String generation;
        private final int installes, remplaces, retires, modsChanges;
        private final List<String> erreurs;
        private final boolean horsLigne;
        private final List<String> poses = new ArrayList<String>();
        Resultat(String generation, int installes, int remplaces, int retires, int modsChanges, List<String> erreurs, boolean horsLigne) {
            this.generation = generation; this.installes = installes; this.remplaces = remplaces; this.retires = retires;
            this.modsChanges = modsChanges; this.erreurs = erreurs; this.horsLigne = horsLigne;
        }
        public String generation() { return generation; }
        public int installes() { return installes; }
        public int remplaces() { return remplaces; }
        public int retires() { return retires; }
        public int modsChanges() { return modsChanges; }
        public List<String> erreurs() { return erreurs; }
        public boolean horsLigne() { return horsLigne; }
        /** Fichiers installés ou remplacés par ce lancement. */
        public List<String> poses() { return poses; }
        /** Des mods ont changé (utile quand le chargeur les a déjà lus : Fabric, Quilt). */
        public boolean redemarrer() { return modsChanges > 0; }
    }

    private final Path jeu;
    private final URI manifeste;
    private final Path monJar;
    private final Consumer<String> journal;

    private final Set<String> hotes;
    private final boolean httpLocal;
    private Map<String, Object> lu;
    private String mcLance; // version de Minecraft lancée : un pack fait pour une autre n'est pas installé

    Synchro versionLancee(String mc) { this.mcLance = mc; return this; }

    /** Fichiers admis depuis Modrinth, CurseForge et l'hôte du manifeste. */
    public Synchro(Path jeu, URI manifeste, Path monJar, Consumer<String> journal) { this(jeu, manifeste, monJar, journal, avec(HOTES, manifeste.getHost()), false); }

    private static Set<String> avec(Set<String> s, String h) { Set<String> r = new HashSet<String>(s); r.add(h); return Collections.unmodifiableSet(r); }

    /** Pour le banc seulement : autres hôtes, et http sur 127.0.0.1. */
    Synchro(Path jeu, URI manifeste, Path monJar, Consumer<String> journal, Set<String> hotes, boolean httpLocal) {
        this.jeu = jeu.toAbsolutePath().normalize();
        this.manifeste = manifeste;
        this.monJar = monJar == null ? null : monJar.toAbsolutePath().normalize();
        this.journal = journal;
        this.hotes = hotes;
        this.httpLocal = httpLocal;
    }

    private boolean admis(URI u) {
        if ("https".equals(u.getScheme())) return hotes.contains(u.getHost());
        return httpLocal && "http".equals(u.getScheme()) && "127.0.0.1".equals(u.getHost());
    }

    public Resultat lancer(Avancement avancement) {
        List<String> erreurs = new ArrayList<>();
        Map<String, Object> m;
        try {
            m = Json.lireObjet(new String(telecharger(manifeste, 8L << 20), StandardCharsets.UTF_8));
            lu = m;
        } catch (Exception e) {
            journal.accept("manifeste injoignable (" + e.getMessage() + ") : le jeu démarre avec les mods déjà installés");
            return new Resultat(null, 0, 0, 0, 0, new ArrayList<String>(), true);
        }
        if (!(m.get("format") instanceof Number) || ((Number) m.get("format")).intValue() != 1) {
            erreurs.add("format de manifeste inconnu");
            return new Resultat(null, 0, 0, 0, 0, erreurs, false);
        }
        // Pack d'une autre version de Minecraft (serveur changé de version, pas encore republié, ou mauvais profil lancé) :
        // ses mods ne chargeraient pas et empêcheraient le jeu de démarrer. Rien n'est installé, et les mods que nous avions
        // installés pour une autre version sont mis de côté (jamais supprimés) : le pack de la bonne version les remplacera.
        String mcPack = Json.texte(m, "mc");
        if (mcLance != null && mcPack != null && !mcLance.equals(mcPack)) {
            journal.accept("pack prévu pour Minecraft " + mcPack + ", jeu lancé en " + mcLance + " : rien n'est installé");
            erreurs.add("pack prévu pour Minecraft " + mcPack);
            int ranges = rangerAutreVersion(mcPack, erreurs);
            return new Resultat(null, 0, 0, ranges, ranges, erreurs, false);
        }
        String generation = Json.texte(m, "generation");
        if (generation == null) { erreurs.add("manifeste sans génération"); return new Resultat(null, 0, 0, 0, 0, erreurs, false); }
        Path dossierEtat = jeu.resolve("vantagesync");
        Path fichierEtat = dossierEtat.resolve("etat.json");
        Map<String, String> etat = lireEtat(fichierEtat);
        Map<String, Fichier> voulus = new LinkedHashMap<String, Fichier>();
        List<Object> liste = m.get("fichiers") instanceof List ? Json.tableau(m.get("fichiers")) : new ArrayList<Object>();
        if (liste.size() > MAX_FICHIERS) { erreurs.add("manifeste trop grand"); return new Resultat(generation, 0, 0, 0, 0, erreurs, false); }
        for (Object el : liste) {
            if (!(el instanceof Map)) continue;
            Map<String, Object> o = Json.objet(el);
            String chemin = Json.texte(o, "chemin"), sha1 = Json.texte(o, "sha1");
            if (chemin == null || sha1 == null) { erreurs.add("entrée incomplète"); continue; }
            sha1 = sha1.toLowerCase();
            if (!CHEMIN.matcher(chemin).matches() || chemin.contains("..") || !sha1.matches("[0-9a-f]{40}")) { erreurs.add("refusé : " + chemin); continue; }
            URI url;
            try { url = Json.texte(o, "url") != null ? new URI(Json.texte(o, "url")) : manifeste.resolve(encoder(chemin)); } catch (Exception e) { erreurs.add("adresse invalide : " + chemin); continue; }
            if (!admis(url)) { erreurs.add("hôte refusé : " + chemin); continue; }
            voulus.put(chemin, new Fichier(chemin, sha1, url));
        }

        // 1. Ce qu'il faut poser : absent ou différent ; un fichier modifié par le joueur n'est remplacé que si le serveur a changé le sien
        List<Fichier> aPoser = new ArrayList<Fichier>();
        final Map<String, String> actuels = new HashMap<String, String>(); // un seul hachage par fichier et par lancement
        for (Fichier f : voulus.values()) {
            Path cible = cible(f.chemin);
            if (cible == null) continue;
            String actuel = sha1De(cible);
            actuels.put(f.chemin, actuel);
            if (f.sha1.equals(actuel)) continue;
            boolean mod = f.chemin.startsWith("mods/");
            if (!mod && actuel != null && f.sha1.equals(etat.get(f.chemin))) continue; // réglage modifié par le joueur, inchangé côté serveur
            aPoser.add(f);
        }
        final int[] faits = {0}, installes = {0}, remplaces = {0}, modsChanges = {0};
        final List<String> erreursF = erreurs;
        final List<String> poses = new ArrayList<String>();
        final Avancement av = avancement;
        avancement.debut(aPoser.size());
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<?>> taches = new ArrayList<Future<?>>();
            for (final Fichier f : aPoser) taches.add(pool.submit(() -> {
                Path cible = cible(f.chemin);
                boolean existait = Files.exists(cible);
                Path tmp = cible.resolveSibling(cible.getFileName() + ".vs-tmp");
                try {
                    Files.createDirectories(cible.getParent());
                    if (!f.sha1.equals(telechargerVers(f.url, tmp, MAX_FICHIER))) throw new IOException("empreinte incorrecte");
                    Files.move(tmp, cible, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                    synchronized (faits) {
                        actuels.put(f.chemin, f.sha1);
                        poses.add(f.chemin);
                        if (existait) remplaces[0]++; else installes[0]++;
                        if (f.chemin.startsWith("mods/")) modsChanges[0]++;
                    }
                } catch (Exception e) {
                    try { Files.deleteIfExists(tmp); } catch (IOException ignore) { }
                    synchronized (erreursF) { erreursF.add(f.chemin + " : " + e.getMessage()); }
                } finally {
                    synchronized (faits) { av.fait(++faits[0], f.chemin); }
                }
            }));
            for (Future<?> t : taches) try { t.get(); } catch (Exception ignore) { }
        } finally { pool.shutdownNow(); }

        // 2. Ce que le serveur a retiré : seulement nos fichiers, et pour les réglages seulement s'ils sont restés tels quels
        int retires = 0;
        for (Map.Entry<String, String> e : etat.entrySet()) {
            if (voulus.containsKey(e.getKey())) continue;
            Path c = cible(e.getKey());
            if (c == null || !Files.exists(c)) continue;
            boolean mod = e.getKey().startsWith("mods/");
            if (!mod && !e.getValue().equals(sha1De(c))) continue;
            try { Files.delete(c); retires++; if (mod) modsChanges[0]++; } catch (IOException x) { erreurs.add("retrait impossible : " + e.getKey()); }
        }

        // 3. Nouvel état : ce qui est en place et conforme
        Map<String, String> nouveau = new LinkedHashMap<String, String>();
        for (Fichier f : voulus.values()) {
            if (!actuels.containsKey(f.chemin)) continue; // hors du dossier du jeu
            String actuel = actuels.get(f.chemin);
            if (f.sha1.equals(actuel)) nouveau.put(f.chemin, f.sha1);
            else if (actuel != null && f.sha1.equals(etat.get(f.chemin)) && !f.chemin.startsWith("mods/")) nouveau.put(f.chemin, f.sha1); // réglage du joueur : on se souvient de la version serveur
        }
        for (Map.Entry<String, String> e : etat.entrySet()) if (!voulus.containsKey(e.getKey()) && Files.exists(jeu.resolve(e.getKey()))) nouveau.put(e.getKey(), e.getValue()); // gardé : modifié par le joueur

        // 4. Doublons : un .jar du joueur qui porte le même mod qu'un des nôtres ferait planter le démarrage → mis de côté, jamais supprimé
        int doublons = ecarterDoublons(nouveau.keySet(), erreurs);
        modsChanges[0] += doublons;
        try {
            Files.createDirectories(dossierEtat);
            Map<String, Object> o = new LinkedHashMap<String, Object>();
            o.put("generation", erreurs.isEmpty() ? generation : "incomplete");
            if (mcPack != null) o.put("mc", mcPack);
            o.put("fichiers", nouveau);
            Outils.ecrireAtomique(fichierEtat, Json.ecrire(o).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) { erreurs.add("état non enregistré : " + e.getMessage()); }
        journal.accept("synchro " + generation.substring(0, Math.min(8, generation.length())) + " : " + installes[0] + " installé(s), " + remplaces[0] + " remplacé(s), " + retires + " retiré(s), " + erreurs.size() + " erreur(s)");
        for (String err : erreurs) journal.accept("  " + err);
        Resultat res = new Resultat(generation, installes[0], remplaces[0], retires, modsChanges[0], erreurs, false);
        res.poses.addAll(poses);
        return res;
    }

    /**
     * Mods installés par nous pour une autre version que celle lancée (etat.json : « mc », ou celle du pack pour un état
     * d'avant 1.3.0) → mods-vantagesync-&lt;version&gt;/. Les réglages restent. Rend le nombre de mods rangés.
     */
    int rangerAutreVersion(String mcPack, List<String> erreurs) {
        Path fichierEtat = jeu.resolve("vantagesync").resolve("etat.json");
        String mcEtat = mcPack;
        try { Map<String, Object> o = Json.lireObjet(Outils.lireTexte(fichierEtat)); if (Json.texte(o, "mc") != null) mcEtat = Json.texte(o, "mc"); }
        catch (Exception e) { return 0; } // rien installé par nous
        if (mcEtat.equals(mcLance) || !mcEtat.matches("[0-9][0-9a-z.+-]{0,30}")) return 0;
        Map<String, String> etat = lireEtat(fichierEtat), reste = new LinkedHashMap<String, String>();
        Path cote = jeu.resolve("mods-vantagesync-" + mcEtat);
        int n = 0;
        for (Map.Entry<String, String> e : etat.entrySet()) {
            Path c = cible(e.getKey());
            if (!e.getKey().startsWith("mods/") || c == null || !Files.exists(c)) { reste.put(e.getKey(), e.getValue()); continue; }
            try { Files.createDirectories(cote); Files.move(c, cote.resolve(c.getFileName()), StandardCopyOption.REPLACE_EXISTING); n++; }
            catch (IOException x) { erreurs.add("mise de côté impossible : " + e.getKey()); reste.put(e.getKey(), e.getValue()); }
        }
        try {
            Map<String, Object> o = new LinkedHashMap<String, Object>();
            o.put("generation", "autre-version");
            o.put("mc", mcEtat);
            o.put("fichiers", reste);
            Outils.ecrireAtomique(fichierEtat, Json.ecrire(o).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) { erreurs.add("état non enregistré : " + e.getMessage()); }
        if (n > 0) journal.accept(n + " mod(s) de Minecraft " + mcEtat + " mis de côté dans " + cote.getFileName() + "/");
        return n;
    }

    private int ecarterDoublons(Set<String> nos, List<String> erreurs) {
        Path mods = jeu.resolve("mods");
        final Set<String> nosIds = new HashSet<String>();
        for (String c : nos) if (c.startsWith("mods/") && c.endsWith(".jar")) nosIds.addAll(idsDuJar(jeu.resolve(c)));
        if (nosIds.isEmpty() || !Files.isDirectory(mods)) return 0;
        int n = 0;
        List<Path> liste = new ArrayList<Path>();
        try (java.nio.file.DirectoryStream<Path> d = Files.newDirectoryStream(mods)) { for (Path p : d) liste.add(p); } catch (IOException ignore) { }
        {
            for (Path p : liste) {
                String rel = "mods/" + p.getFileName();
                if (!rel.endsWith(".jar") || nos.contains(rel) || p.toAbsolutePath().normalize().equals(monJar)) continue;
                List<String> ids = idsDuJar(p);
                boolean commun = false;
                for (String id : ids) commun |= nosIds.contains(id);
                if (!commun) continue;
                Path cote = jeu.resolve("mods-vantagesync-doublons");
                try {
                    Files.createDirectories(cote);
                    Files.move(p, cote.resolve(p.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                    journal.accept("doublon mis de côté : " + p.getFileName() + " (" + String.join(", ", ids) + ")");
                    n++;
                } catch (IOException e) { erreurs.add("doublon non déplacé : " + p.getFileName()); }
            }
        }
        return n;
    }

    private static final Pattern MOD_ID = Pattern.compile("(?m)^\\s*modId\\s*=\\s*\"([a-z0-9_.-]+)\"");

    /** Identifiants de mod déclarés par un .jar (Forge/NeoForge : mods.toml, Fabric/Quilt : fabric.mod.json). */
    static List<String> idsDuJar(Path jar) {
        List<String> ids = new ArrayList<String>();
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(jar.toFile())) {
            for (String n : Arrays.asList("META-INF/mods.toml", "META-INF/neoforge.mods.toml")) {
                java.util.zip.ZipEntry e = z.getEntry(n);
                if (e == null) continue;
                // modId figure aussi dans [[dependencies.x]] (forge, minecraft…) : seule la section [[mods]] compte
                String section = "";
                for (String l : new String(Outils.lire(z.getInputStream(e), 1 << 20), StandardCharsets.UTF_8).split("\\r?\\n")) {
                    String t = l.trim();
                    if (t.startsWith("[")) { section = t.replaceAll("\\s", ""); continue; }
                    java.util.regex.Matcher m = MOD_ID.matcher(t);
                    if (section.startsWith("[[mods]]") && m.find() && !m.group(1).equals("vantagesync")) ids.add(m.group(1));
                }
            }
            java.util.zip.ZipEntry f = z.getEntry("fabric.mod.json");
            if (f != null) {
                String id = Json.texte(Json.lireObjet(new String(Outils.lire(z.getInputStream(f), 1 << 20), StandardCharsets.UTF_8)), "id");
                if (id != null && !id.equals("vantagesync")) ids.add(id);
            }
            // mcmod.info (Forge 1.12.2 et avant) : tableau de mods, ou objet {modList: [...]}
            java.util.zip.ZipEntry i = z.getEntry("mcmod.info");
            if (i != null && ids.isEmpty()) try {
                Object v = Json.lire(new String(Outils.lire(z.getInputStream(i), 1 << 20), StandardCharsets.UTF_8));
                if (v instanceof Map) v = Json.objet(v).get("modList");
                if (v instanceof List) for (Object x : Json.tableau(v)) {
                    String id = x instanceof Map ? Json.texte(Json.objet(x), "modid") : null;
                    if (id != null && !id.equals("vantagesync")) ids.add(id);
                }
            } catch (Exception ignore) { }
        } catch (Exception ignore) { }
        return ids;
    }

    /** Manifeste lu par le dernier lancer() ; null hors ligne. */
    Map<String, Object> manifesteLu() { return lu; }

    /**
     * Nouvelle version de Vantage Sync annoncée par le manifeste (champ "mod") : téléchargée dans vantagesync/maj.jar,
     * empreinte vérifiée. Rend ce fichier, ou null si le mod est à jour (après lancer()).
     */
    public Path majDuMod() {
        Path maj = jeu.resolve("vantagesync").resolve("maj.jar");
        try {
            if (lu == null || !(lu.get("mod") instanceof Map) || monJar == null || !Files.isRegularFile(monJar)) return null; // pas de .jar en développement
            Map<String, Object> o = Json.objet(lu.get("mod"));
            String sha1 = String.valueOf(Json.texte(o, "sha1")).toLowerCase();
            if (!sha1.matches("[0-9a-f]{40}") || sha1.equals(sha1De(monJar))) { Files.deleteIfExists(maj); return null; }
            URI url = new URI(String.valueOf(Json.texte(o, "url")));
            if (!admis(url)) throw new IOException("hôte refusé : " + url.getHost());
            if (!sha1.equals(sha1De(maj))) {
                Files.createDirectories(maj.getParent());
                Path tmp = maj.resolveSibling("maj.jar.vs-tmp");
                if (!sha1.equals(telechargerVers(url, tmp, 16L << 20))) { Files.deleteIfExists(tmp); throw new IOException("empreinte incorrecte"); }
                Files.move(tmp, maj, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }
            journal.accept("nouvelle version de Vantage Sync prête (" + sha1.substring(0, 8) + "), installée à la fermeture du jeu");
            return maj;
        } catch (Exception e) {
            journal.accept("mise à jour de Vantage Sync impossible : " + e.getMessage());
            return null;
        }
    }

    public static String generationAppliquee(Path jeu) {
        try {
            String g = Json.texte(Json.lireObjet(Outils.lireTexte(jeu.resolve("vantagesync").resolve("etat.json"))), "generation");
            return g == null ? "" : g;
        } catch (Exception e) { return ""; }
    }

    private static final class Fichier {
        final String chemin, sha1;
        final URI url;
        Fichier(String chemin, String sha1, URI url) { this.chemin = chemin; this.sha1 = sha1; this.url = url; }
    }

    public interface Avancement {
        void debut(int total);
        void fait(int n, String chemin);
        Avancement RIEN = new Avancement() { public void debut(int t) { } public void fait(int n, String c) { } };
    }

    private Path cible(String chemin) {
        Path c = jeu.resolve(chemin).normalize();
        if (!c.startsWith(jeu)) return null;
        if (monJar != null && c.equals(monJar)) return null; // jamais son propre fichier
        if (c.equals(jeu.resolve("mods").resolve(Demarrage.NOYAU))) return null; // ni le mod qu'il pose
        return c;
    }

    private static String encoder(String chemin) {
        StringBuilder b = new StringBuilder();
        for (String p : chemin.split("/")) { if (b.length() > 0) b.append('/'); try { b.append(java.net.URLEncoder.encode(p, "UTF-8").replace("+", "%20")); } catch (java.io.UnsupportedEncodingException e) { throw new IllegalStateException(e); } }
        return b.toString();
    }

    private Map<String, String> lireEtat(Path f) {
        Map<String, String> r = new LinkedHashMap<String, String>();
        try {
            Map<String, Object> o = Json.objet(Json.lireObjet(Outils.lireTexte(f)).get("fichiers"));
            for (Map.Entry<String, Object> e : o.entrySet()) if (e.getValue() instanceof String && CHEMIN.matcher(e.getKey()).matches() && !e.getKey().contains("..")) r.put(e.getKey(), (String) e.getValue());
        } catch (Exception ignore) { }
        return r;
    }

    /** Erreur qu'un nouvel essai ne changerait pas (404, taille, hôte). */
    static final class Definitif extends IOException { Definitif(String m) { super(m); } }
    /** 429 et 5xx : à retenter, après le délai demandé par le serveur s'il en donne un (-1 sinon). */
    static final class Temporaire extends IOException { final long attenteMs; Temporaire(String m, long a) { super(m); attenteMs = a; } }

    static final int ESSAIS = 3;
    private interface Essai<T> { T faire() throws Exception; }

    /** Coupure réseau, 429 ou 5xx (CDN, limite par IP du serveur des packs) : nouvel essai plutôt qu'un fichier manquant. */
    static <T> T reprises(Essai<T> e) throws Exception {
        for (int n = 1; ; n++) {
            try { return e.faire(); }
            catch (Definitif x) { throw x; }
            catch (IOException x) {
                if (n >= ESSAIS) throw x;
                long attente = x instanceof Temporaire && ((Temporaire) x).attenteMs >= 0 ? ((Temporaire) x).attenteMs : 1000L * (n == 1 ? 1 : 3);
                Thread.sleep(attente + ThreadLocalRandom.current().nextLong(500)); // décalé : les 4 téléchargements ne repartent pas ensemble
            }
        }
    }

    /**
     * GET avec redirections suivies à la main (5 au plus) : chaque hôte de la chaîne doit être autorisé, pas seulement le dernier.
     * HttpURLConnection : présent en Java 8, contrairement à java.net.http.
     */
    private InputStream ouvrir(URI url) throws IOException {
        URI u = url;
        for (int saut = 0; saut <= 5; saut++) {
            if (!admis(u)) throw new Definitif((saut == 0 ? "hôte refusé : " : "redirigé vers ") + u.getHost());
            HttpURLConnection c = (HttpURLConnection) new URL(u.toASCIIString()).openConnection();
            if (c instanceof javax.net.ssl.HttpsURLConnection) ((javax.net.ssl.HttpsURLConnection) c).setSSLSocketFactory(Tls.usine());
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(10_000);
            c.setReadTimeout(60_000);
            c.setRequestProperty("User-Agent", "VantageSync/2 (vantagewl.com)");
            int s;
            try { s = c.getResponseCode(); } catch (IOException e) { c.disconnect(); throw e; }
            if (s == 200) return c.getInputStream();
            String lieu = c.getHeaderField("Location");
            String retry = c.getHeaderField("Retry-After");
            c.disconnect();
            if (s >= 300 && s < 400 && lieu != null) {
                try { u = u.resolve(new URI(lieu.replace(" ", "%20"))); } catch (Exception e) { throw new Definitif("redirection invalide"); }
                continue;
            }
            if (s == 429 || s >= 500) throw new Temporaire("HTTP " + s, retry == null ? -1L : secondes(retry));
            throw new Definitif("HTTP " + s);
        }
        throw new Definitif("trop de redirections");
    }

    /** Retry-After en secondes, plafonné à 30 s (la date HTTP n'est pas suivie : délai par défaut). */
    private static long secondes(String v) {
        try { return Math.min(30, Math.max(0, Long.parseLong(v.trim()))) * 1000; } catch (NumberFormatException e) { return -1; }
    }

    private byte[] telecharger(URI url, long max) throws Exception {
        return reprises(() -> {
            try (InputStream in = ouvrir(url)) {
                byte[] data = Outils.lire(in, max);
                if (data.length > max) throw new Definitif("fichier trop gros");
                return data;
            }
        });
    }

    /** Écrit en flux dans dest et rend le SHA-1 (rien de gros en mémoire). */
    private String telechargerVers(URI url, Path dest, long max) throws Exception {
        return reprises(() -> {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            long total = 0;
            try (InputStream in = ouvrir(url); OutputStream out = Files.newOutputStream(dest)) {
                byte[] b = new byte[65536];
                for (int n; (n = in.read(b)) > 0; ) {
                    total += n;
                    if (total > max) throw new Definitif("fichier trop gros");
                    md.update(b, 0, n);
                    out.write(b, 0, n);
                }
            }
            return Outils.hex(md.digest());
        });
    }

    static String sha1De(Path p) {
        if (!Files.isRegularFile(p)) return null;
        try (InputStream in = Files.newInputStream(p)) {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) md.update(b, 0, n);
            return Outils.hex(md.digest());
        } catch (Exception e) { return null; }
    }
}
