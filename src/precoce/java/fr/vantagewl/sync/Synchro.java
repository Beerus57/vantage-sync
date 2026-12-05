package fr.vantagewl.sync;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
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
 * Sans dépendance à Minecraft : testable seul (voir Banc).
 */
public final class Synchro {
    /** Hôtes d'où un fichier peut venir : CDN officiels des mods, et le serveur des packs du panel. */
    static final Set<String> HOTES = Set.of("cdn.modrinth.com", "edge.forgecdn.net", "mediafilez.forgecdn.net");
    /** Dossiers que le serveur peut remplir chez le joueur. */
    static final Pattern CHEMIN = Pattern.compile("^(mods|config|defaultconfigs|kubejs|resourcepacks|shaderpacks|global_packs|datapacks|emotes|scripts|openloader)/[\\w .+()\\[\\]'&,!-]+(/[\\w .+()\\[\\]'&,!-]+)*$");
    static final long MAX_FICHIER = 256L << 20;
    static final int MAX_FICHIERS = 2000;

    public record Resultat(String generation, int installes, int remplaces, int retires, int modsChanges, List<String> erreurs, boolean horsLigne) {
        public boolean redemarrer() { return modsChanges > 0; }
    }

    private final Path jeu;
    private final URI manifeste;
    private final Path monJar;
    private final Consumer<String> journal;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build();

    private final Set<String> hotes;
    private final boolean httpLocal;
    private JsonObject lu;
    private String mcLance; // version de Minecraft lancée : un pack fait pour une autre n'est pas installé

    Synchro versionLancee(String mc) { this.mcLance = mc; return this; }

    /** Fichiers admis depuis Modrinth, CurseForge et l'hôte du manifeste. */
    public Synchro(Path jeu, URI manifeste, Path monJar, Consumer<String> journal) { this(jeu, manifeste, monJar, journal, avec(HOTES, manifeste.getHost()), false); }

    private static Set<String> avec(Set<String> s, String h) { Set<String> r = new java.util.HashSet<>(s); r.add(h); return Set.copyOf(r); }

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
        JsonObject m;
        try {
            m = JsonParser.parseString(new String(telecharger(manifeste, 8L << 20), StandardCharsets.UTF_8)).getAsJsonObject();
            lu = m;
        } catch (Exception e) {
            journal.accept("manifeste injoignable (" + e.getMessage() + ") : le jeu démarre avec les mods déjà installés");
            return new Resultat(null, 0, 0, 0, 0, List.of(), true);
        }
        if (!m.has("format") || m.get("format").getAsInt() != 1) {
            erreurs.add("format de manifeste inconnu");
            return new Resultat(null, 0, 0, 0, 0, erreurs, false);
        }
        // Pack d'une autre version de Minecraft (serveur changé de version, pas encore republié, ou mauvais profil lancé) :
        // ses mods ne chargeraient pas et empêcheraient le jeu de démarrer. Rien n'est installé, et les mods que nous avions
        // installés pour une autre version sont mis de côté (jamais supprimés) : le pack de la bonne version les remplacera.
        String mcPack = m.has("mc") && !m.get("mc").isJsonNull() ? m.get("mc").getAsString() : null;
        if (mcLance != null && mcPack != null && !mcLance.equals(mcPack)) {
            journal.accept("pack prévu pour Minecraft " + mcPack + ", jeu lancé en " + mcLance + " : rien n'est installé");
            erreurs.add("pack prévu pour Minecraft " + mcPack);
            int ranges = rangerAutreVersion(mcPack, erreurs);
            return new Resultat(null, 0, 0, ranges, ranges, erreurs, false);
        }
        String generation = m.get("generation").getAsString();
        Path dossierEtat = jeu.resolve("vantagesync");
        Path fichierEtat = dossierEtat.resolve("etat.json");
        Map<String, String> etat = lireEtat(fichierEtat);
        Map<String, Fichier> voulus = new LinkedHashMap<>();
        JsonArray liste = m.getAsJsonArray("fichiers");
        if (liste.size() > MAX_FICHIERS) { erreurs.add("manifeste trop grand"); return new Resultat(generation, 0, 0, 0, 0, erreurs, false); }
        for (JsonElement el : liste) {
            JsonObject o = el.getAsJsonObject();
            String chemin = o.get("chemin").getAsString();
            String sha1 = o.get("sha1").getAsString().toLowerCase();
            if (!CHEMIN.matcher(chemin).matches() || chemin.contains("..") || !sha1.matches("[0-9a-f]{40}")) { erreurs.add("refusé : " + chemin); continue; }
            URI url;
            try { url = o.has("url") ? new URI(o.get("url").getAsString()) : manifeste.resolve(encoder(chemin)); } catch (Exception e) { erreurs.add("adresse invalide : " + chemin); continue; }
            if (!admis(url)) { erreurs.add("hôte refusé : " + chemin); continue; }
            voulus.put(chemin, new Fichier(chemin, sha1, url));
        }

        // 1. Ce qu'il faut poser : absent ou différent ; un fichier modifié par le joueur n'est remplacé que si le serveur a changé le sien
        List<Fichier> aPoser = new ArrayList<>();
        Map<String, String> actuels = new java.util.HashMap<>(); // un seul hachage par fichier et par lancement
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
        int[] faits = {0}, installes = {0}, remplaces = {0}, modsChanges = {0};
        avancement.debut(aPoser.size());
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<?>> taches = new ArrayList<>();
            for (Fichier f : aPoser) taches.add(pool.submit(() -> {
                Path cible = cible(f.chemin);
                boolean existait = Files.exists(cible);
                Path tmp = cible.resolveSibling(cible.getFileName() + ".vs-tmp");
                try {
                    Files.createDirectories(cible.getParent());
                    if (!f.sha1.equals(telechargerVers(f.url, tmp, MAX_FICHIER))) throw new IOException("empreinte incorrecte");
                    Files.move(tmp, cible, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                    synchronized (faits) {
                        actuels.put(f.chemin, f.sha1);
                        if (existait) remplaces[0]++; else installes[0]++;
                        if (f.chemin.startsWith("mods/")) modsChanges[0]++;
                    }
                } catch (Exception e) {
                    try { Files.deleteIfExists(tmp); } catch (IOException ignore) { }
                    synchronized (erreurs) { erreurs.add(f.chemin + " : " + e.getMessage()); }
                } finally {
                    synchronized (faits) { avancement.fait(++faits[0], f.chemin); }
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
        Map<String, String> nouveau = new LinkedHashMap<>();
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
            JsonObject o = new JsonObject();
            o.addProperty("generation", erreurs.isEmpty() ? generation : "incomplete");
            if (mcPack != null) o.addProperty("mc", mcPack);
            JsonObject fs = new JsonObject();
            nouveau.forEach(fs::addProperty);
            o.add("fichiers", fs);
            Path tmp = fichierEtat.resolveSibling("etat.json.tmp");
            Files.writeString(tmp, new Gson().toJson(o));
            Files.move(tmp, fichierEtat, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) { erreurs.add("état non enregistré : " + e.getMessage()); }
        journal.accept("synchro " + generation.substring(0, Math.min(8, generation.length())) + " : " + installes[0] + " installé(s), " + remplaces[0] + " remplacé(s), " + retires + " retiré(s), " + erreurs.size() + " erreur(s)");
        for (String err : erreurs) journal.accept("  " + err);
        return new Resultat(generation, installes[0], remplaces[0], retires, modsChanges[0], erreurs, false);
    }

    /**
     * Mods installés par nous pour une autre version que celle lancée (etat.json : « mc », ou celle du pack pour un état
     * d'avant 1.3.0) → mods-vantagesync-&lt;version&gt;/. Les réglages restent. Rend le nombre de mods rangés.
     */
    int rangerAutreVersion(String mcPack, List<String> erreurs) {
        Path fichierEtat = jeu.resolve("vantagesync").resolve("etat.json");
        String mcEtat = mcPack;
        try { JsonObject o = JsonParser.parseString(Files.readString(fichierEtat)).getAsJsonObject(); if (o.has("mc")) mcEtat = o.get("mc").getAsString(); }
        catch (Exception e) { return 0; } // rien installé par nous
        if (mcEtat.equals(mcLance) || !mcEtat.matches("[0-9][0-9a-z.+-]{0,30}")) return 0;
        Map<String, String> etat = lireEtat(fichierEtat), reste = new LinkedHashMap<>();
        Path cote = jeu.resolve("mods-vantagesync-" + mcEtat);
        int n = 0;
        for (Map.Entry<String, String> e : etat.entrySet()) {
            Path c = cible(e.getKey());
            if (!e.getKey().startsWith("mods/") || c == null || !Files.exists(c)) { reste.put(e.getKey(), e.getValue()); continue; }
            try { Files.createDirectories(cote); Files.move(c, cote.resolve(c.getFileName()), StandardCopyOption.REPLACE_EXISTING); n++; }
            catch (IOException x) { erreurs.add("mise de côté impossible : " + e.getKey()); reste.put(e.getKey(), e.getValue()); }
        }
        try {
            JsonObject o = new JsonObject();
            o.addProperty("generation", "autre-version");
            o.addProperty("mc", mcEtat);
            JsonObject fs = new JsonObject();
            reste.forEach(fs::addProperty);
            o.add("fichiers", fs);
            Path tmp = fichierEtat.resolveSibling("etat.json.tmp");
            Files.writeString(tmp, new Gson().toJson(o));
            Files.move(tmp, fichierEtat, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) { erreurs.add("état non enregistré : " + e.getMessage()); }
        if (n > 0) journal.accept(n + " mod(s) de Minecraft " + mcEtat + " mis de côté dans " + cote.getFileName() + "/");
        return n;
    }

    private int ecarterDoublons(Set<String> nos, List<String> erreurs) {
        Path mods = jeu.resolve("mods");
        Set<String> nosIds = new java.util.HashSet<>();
        for (String c : nos) if (c.startsWith("mods/") && c.endsWith(".jar")) nosIds.addAll(idsDuJar(jeu.resolve(c)));
        if (nosIds.isEmpty() || !Files.isDirectory(mods)) return 0;
        int n = 0;
        try (var liste = Files.list(mods)) {
            for (Path p : liste.toList()) {
                String rel = "mods/" + p.getFileName();
                if (!rel.endsWith(".jar") || nos.contains(rel) || p.toAbsolutePath().normalize().equals(monJar)) continue;
                List<String> ids = idsDuJar(p);
                if (ids.stream().noneMatch(nosIds::contains)) continue;
                Path cote = jeu.resolve("mods-vantagesync-doublons");
                try {
                    Files.createDirectories(cote);
                    Files.move(p, cote.resolve(p.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                    journal.accept("doublon mis de côté : " + p.getFileName() + " (" + String.join(", ", ids) + ")");
                    n++;
                } catch (IOException e) { erreurs.add("doublon non déplacé : " + p.getFileName()); }
            }
        } catch (IOException ignore) { }
        return n;
    }

    private static final Pattern MOD_ID = Pattern.compile("(?m)^\\s*modId\\s*=\\s*\"([a-z0-9_.-]+)\"");

    /** Identifiants de mod déclarés par un .jar (Forge/NeoForge : mods.toml, Fabric/Quilt : fabric.mod.json). */
    static List<String> idsDuJar(Path jar) {
        List<String> ids = new ArrayList<>();
        try (var z = new java.util.zip.ZipFile(jar.toFile())) {
            for (String n : List.of("META-INF/mods.toml", "META-INF/neoforge.mods.toml")) {
                var e = z.getEntry(n);
                if (e == null) continue;
                // modId figure aussi dans [[dependencies.x]] (forge, minecraft…) : seule la section [[mods]] compte
                String section = "";
                for (String l : new String(z.getInputStream(e).readNBytes(1 << 20), StandardCharsets.UTF_8).split("\\R")) {
                    String t = l.strip();
                    if (t.startsWith("[")) { section = t.replaceAll("\\s", ""); continue; }
                    var m = MOD_ID.matcher(t);
                    if (section.startsWith("[[mods]]") && m.find() && !m.group(1).equals("vantagesync")) ids.add(m.group(1));
                }
            }
            var f = z.getEntry("fabric.mod.json");
            if (f != null) {
                JsonObject o = JsonParser.parseString(new String(z.getInputStream(f).readNBytes(1 << 20), StandardCharsets.UTF_8)).getAsJsonObject();
                if (o.has("id")) ids.add(o.get("id").getAsString());
            }
        } catch (Exception ignore) { }
        return ids;
    }

    /** Manifeste lu par le dernier lancer() ; null hors ligne. */
    JsonObject manifesteLu() { return lu; }

    /**
     * Nouvelle version de Vantage Sync annoncée par le manifeste (champ "mod") : téléchargée dans vantagesync/maj.jar,
     * empreinte vérifiée. Rend ce fichier, ou null si le mod est à jour (après lancer()).
     */
    public Path majDuMod() {
        Path maj = jeu.resolve("vantagesync").resolve("maj.jar");
        try {
            if (lu == null || !lu.has("mod") || monJar == null || !Files.isRegularFile(monJar)) return null; // pas de .jar en développement
            JsonObject o = lu.getAsJsonObject("mod");
            String sha1 = o.get("sha1").getAsString().toLowerCase();
            if (!sha1.matches("[0-9a-f]{40}") || sha1.equals(sha1De(monJar))) { Files.deleteIfExists(maj); return null; }
            URI url = new URI(o.get("url").getAsString());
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
            JsonObject o = JsonParser.parseString(Files.readString(jeu.resolve("vantagesync").resolve("etat.json"))).getAsJsonObject();
            return o.get("generation").getAsString();
        } catch (Exception e) { return ""; }
    }

    private record Fichier(String chemin, String sha1, URI url) { }

    public interface Avancement {
        void debut(int total);
        void fait(int n, String chemin);
        Avancement RIEN = new Avancement() { public void debut(int t) { } public void fait(int n, String c) { } };
    }

    private Path cible(String chemin) {
        Path c = jeu.resolve(chemin).normalize();
        if (!c.startsWith(jeu)) return null;
        if (monJar != null && c.equals(monJar)) return null; // jamais son propre fichier
        if (c.equals(jeu.resolve("mods").resolve(Precoce.NOYAU))) return null; // ni le mod qu'il pose
        return c;
    }

    private static String encoder(String chemin) {
        StringBuilder b = new StringBuilder();
        for (String p : chemin.split("/")) { if (b.length() > 0) b.append('/'); b.append(java.net.URLEncoder.encode(p, StandardCharsets.UTF_8).replace("+", "%20")); }
        return b.toString();
    }

    private Map<String, String> lireEtat(Path f) {
        Map<String, String> r = new LinkedHashMap<>();
        try {
            JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject().getAsJsonObject("fichiers");
            for (Map.Entry<String, JsonElement> e : o.entrySet()) if (CHEMIN.matcher(e.getKey()).matches() && !e.getKey().contains("..")) r.put(e.getKey(), e.getValue().getAsString());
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
                long attente = x instanceof Temporaire t && t.attenteMs >= 0 ? t.attenteMs : 1000L * (n == 1 ? 1 : 3);
                Thread.sleep(attente + ThreadLocalRandom.current().nextLong(500)); // décalé : les 4 téléchargements ne repartent pas ensemble
            }
        }
    }

    private InputStream ouvrir(URI url) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(url).timeout(Duration.ofMinutes(5)).header("User-Agent", "VantageSync/1.0 (vantagewl.com)").GET().build();
        HttpResponse<InputStream> r = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
        int s = r.statusCode();
        if (s != 200) {
            r.body().close();
            if (s == 429 || s >= 500) throw new Temporaire("HTTP " + s, r.headers().firstValue("Retry-After").map(Synchro::secondes).orElse(-1L));
            throw new Definitif("HTTP " + s);
        }
        // Après redirection, l'hôte final doit rester autorisé
        if (!admis(r.uri())) { r.body().close(); throw new Definitif("redirigé vers " + r.uri().getHost()); }
        return r.body();
    }

    /** Retry-After en secondes, plafonné à 30 s (la date HTTP n'est pas suivie : délai par défaut). */
    private static long secondes(String v) {
        try { return Math.min(30, Math.max(0, Long.parseLong(v.trim()))) * 1000; } catch (NumberFormatException e) { return -1; }
    }

    private byte[] telecharger(URI url, long max) throws Exception {
        return reprises(() -> {
            try (InputStream in = ouvrir(url)) {
                byte[] data = in.readNBytes((int) max + 1);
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
            return HexFormat.of().formatHex(md.digest());
        });
    }

    static String sha1De(Path p) {
        if (!Files.isRegularFile(p)) return null;
        try (InputStream in = Files.newInputStream(p)) {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) md.update(b, 0, n);
            return HexFormat.of().formatHex(md.digest());
        } catch (Exception e) { return null; }
    }
}
