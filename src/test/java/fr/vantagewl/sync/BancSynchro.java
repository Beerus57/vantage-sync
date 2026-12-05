package fr.vantagewl.sync;

import com.sun.net.httpserver.HttpServer;

import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Banc de la synchro : faux serveur de packs sur 127.0.0.1, dossier de jeu temporaire. Lancer : java -cp gson.jar:classes fr.vantagewl.sync.BancSynchro */
public final class BancSynchro {
    static final Map<String, byte[]> servis = new ConcurrentHashMap<>();
    static final Map<String, Integer> pannes = new ConcurrentHashMap<>(), demandes = new ConcurrentHashMap<>();
    static int echecs = 0;

    public static void main(String[] a) throws Exception {
        HttpServer srv = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        srv.createContext("/", (ex) -> {
            String chemin = ex.getRequestURI().getPath();
            Integer p = pannes.computeIfPresent(chemin, (k, v) -> v - 1);
            if (p != null && p >= 0) {
                ex.getResponseHeaders().add("Retry-After", "1");
                ex.sendResponseHeaders(p % 2 == 1 ? 429 : 503, -1); ex.close(); return;
            }
            byte[] d = servis.get(chemin);
            demandes.merge(chemin, 1, Integer::sum);
            if (d == null) { ex.sendResponseHeaders(404, -1); ex.close(); return; }
            ex.sendResponseHeaders(200, d.length);
            ex.getResponseBody().write(d);
            ex.close();
        });
        srv.start();
        String base = "http://127.0.0.1:" + srv.getAddress().getPort();
        URI manifeste = URI.create(base + "/jeton/vantage-sync.json");
        Path jeu = Files.createTempDirectory("vs-banc");
        Path monJar = jeu.resolve("mods/vantagesync.jar");
        Files.createDirectories(jeu.resolve("mods"));
        Files.writeString(monJar, "moi");
        Files.writeString(jeu.resolve("mods/perso.jar"), "mod du joueur");

        byte[] a1 = "mod A v1".getBytes(), a2 = "mod A v2".getBytes(), x1 = "reglage=1".getBytes(), y1 = "autre=1".getBytes();
        servis.put("/cdn/a1.jar", a1); servis.put("/cdn/a2.jar", a2); servis.put("/jeton/config/x.toml", x1); servis.put("/jeton/config/y.toml", y1);
        servis.put("/cdn/faux.jar", "pas le bon contenu".getBytes());

        // 1. Première synchro
        publier(base, "{\"chemin\":\"mods/a.jar\",\"sha1\":\"" + sha1(a1) + "\",\"url\":\"" + base + "/cdn/a1.jar\"}", "{\"chemin\":\"config/x.toml\",\"sha1\":\"" + sha1(x1) + "\"}",
            "{\"chemin\":\"mods/vantagesync.jar\",\"sha1\":\"" + sha1(a1) + "\",\"url\":\"" + base + "/cdn/a1.jar\"}");
        var r = lancer(jeu, manifeste, monJar);
        verifier("1. deux fichiers installés", r.installes() == 2 && r.modsChanges() == 1 && r.redemarrer());
        verifier("1. mod du joueur intact", Files.readString(jeu.resolve("mods/perso.jar")).equals("mod du joueur"));
        verifier("1. jamais son propre jar", Files.readString(monJar).equals("moi"));
        verifier("1. contenu exact", Files.readString(jeu.resolve("mods/a.jar")).equals("mod A v1"));

        // 2. Rien de changé
        r = lancer(jeu, manifeste, monJar);
        verifier("2. aucun changement", r.installes() + r.remplaces() + r.retires() == 0 && !r.redemarrer());

        // 3. Réglage modifié par le joueur, serveur inchangé : gardé
        Files.writeString(jeu.resolve("config/x.toml"), "reglage=perso");
        r = lancer(jeu, manifeste, monJar);
        verifier("3. réglage du joueur gardé", Files.readString(jeu.resolve("config/x.toml")).equals("reglage=perso"));

        // 4. Le serveur change le mod et ajoute un réglage ; mod modifié à la main remis d'aplomb
        publier(base, "{\"chemin\":\"mods/a.jar\",\"sha1\":\"" + sha1(a2) + "\",\"url\":\"" + base + "/cdn/a2.jar\"}", "{\"chemin\":\"config/x.toml\",\"sha1\":\"" + sha1(x1) + "\"}",
            "{\"chemin\":\"config/y.toml\",\"sha1\":\"" + sha1(y1) + "\"}");
        r = lancer(jeu, manifeste, monJar);
        verifier("4. mod remplacé", Files.readString(jeu.resolve("mods/a.jar")).equals("mod A v2") && r.remplaces() == 1 && r.redemarrer());
        verifier("4. réglage ajouté", Files.exists(jeu.resolve("config/y.toml")));

        // 5. Le serveur retire le mod et x.toml (modifié par le joueur : gardé) et y.toml (intact : retiré)
        publier(base);
        r = lancer(jeu, manifeste, monJar);
        verifier("5. mod retiré", !Files.exists(jeu.resolve("mods/a.jar")) && r.redemarrer());
        verifier("5. réglage modifié gardé", Files.exists(jeu.resolve("config/x.toml")));
        verifier("5. réglage intact retiré", !Files.exists(jeu.resolve("config/y.toml")));
        verifier("5. mod du joueur toujours là", Files.exists(jeu.resolve("mods/perso.jar")));

        // 6. Empreinte fausse : rien posé, erreur
        publier(base, "{\"chemin\":\"mods/b.jar\",\"sha1\":\"" + sha1(a1) + "\",\"url\":\"" + base + "/cdn/faux.jar\"}");
        r = lancer(jeu, manifeste, monJar);
        verifier("6. fichier faux refusé", !Files.exists(jeu.resolve("mods/b.jar")) && !Files.exists(jeu.resolve("mods/b.jar.vs-tmp")) && r.erreurs().size() == 1);
        verifier("6. génération marquée incomplète", Synchro.generationAppliquee(jeu).equals("incomplete"));

        // 7. Chemins et hôtes piégés
        publier(base, "{\"chemin\":\"mods/../../evil.jar\",\"sha1\":\"" + sha1(a1) + "\",\"url\":\"" + base + "/cdn/a1.jar\"}",
            "{\"chemin\":\"saves/monde/level.dat\",\"sha1\":\"" + sha1(a1) + "\",\"url\":\"" + base + "/cdn/a1.jar\"}",
            "{\"chemin\":\"mods/c.jar\",\"sha1\":\"" + sha1(a1) + "\",\"url\":\"https://exemple.invalid/a.jar\"}");
        r = lancer(jeu, manifeste, monJar);
        verifier("7. trois refus", r.erreurs().size() == 3 && r.installes() == 0);
        verifier("7. rien hors du dossier", !Files.exists(jeu.getParent().resolve("evil.jar")) && !Files.exists(jeu.resolve("saves")));

        // 9. Doublon : le joueur a sa propre version d'un mod du pack → mise de côté ; un autre mod (même dépendance forge) reste
        byte[] jarPack = jar("moda"), jarVieux = jar("moda"), jarAutre = jar("autre");
        servis.put("/cdn/moda.jar", jarPack);
        Files.write(jeu.resolve("mods/moda-ancien.jar"), jarVieux);
        Files.write(jeu.resolve("mods/autre.jar"), jarAutre);
        publier(base, "{\"chemin\":\"mods/moda-2.jar\",\"sha1\":\"" + sha1(jarPack) + "\",\"url\":\"" + base + "/cdn/moda.jar\"}");
        r = lancer(jeu, manifeste, monJar);
        verifier("9. doublon mis de côté", !Files.exists(jeu.resolve("mods/moda-ancien.jar")) && Files.exists(jeu.resolve("mods-vantagesync-doublons/moda-ancien.jar")));
        verifier("9. autre mod du joueur intact", Files.exists(jeu.resolve("mods/autre.jar")) && r.redemarrer());

        // 10. Nouvelle version du mod annoncée : téléchargée à part, puis posée par MiseAJour (processus du jeu déjà fini)
        byte[] vs2 = "Vantage Sync v2".getBytes();
        servis.put("/cdn/vs2.jar", vs2);
        servis.put("/jeton/vantage-sync.json", ("{\"format\":1,\"generation\":\"g10\",\"fichiers\":[],\"mod\":{\"sha1\":\"" + sha1(vs2) + "\",\"url\":\"" + base + "/cdn/vs2.jar\"}}").getBytes(StandardCharsets.UTF_8));
        Synchro s10 = new Synchro(jeu, manifeste, monJar, (t) -> System.out.println("    " + t), Set.of(), true);
        s10.lancer(Synchro.Avancement.RIEN);
        Path maj = s10.majDuMod();
        verifier("10. nouvelle version téléchargée, ancienne intacte", maj != null && Arrays.equals(Files.readAllBytes(maj), vs2) && Files.readString(monJar).equals("moi"));
        MiseAJour.main(new String[] {"999999999", maj.toString(), monJar.toString()});
        verifier("10. ancienne remplacée après la fermeture", Arrays.equals(Files.readAllBytes(monJar), vs2));
        Synchro s10b = new Synchro(jeu, manifeste, monJar, (t) -> System.out.println("    " + t), Set.of(), true);
        s10b.lancer(Synchro.Avancement.RIEN);
        verifier("10. à jour : rien de plus, maj.jar effacé", s10b.majDuMod() == null && !Files.exists(maj));
        servis.put("/jeton/vantage-sync.json", ("{\"format\":1,\"generation\":\"g11\",\"fichiers\":[],\"mod\":{\"sha1\":\"" + sha1(a1) + "\",\"url\":\"" + base + "/cdn/vs2.jar\"}}").getBytes(StandardCharsets.UTF_8));
        Synchro s11 = new Synchro(jeu, manifeste, monJar, (t) -> System.out.println("    " + t), Set.of(), true);
        s11.lancer(Synchro.Avancement.RIEN);
        verifier("11. version à l'empreinte fausse refusée", s11.majDuMod() == null && Arrays.equals(Files.readAllBytes(monJar), vs2));

        // 12. Serveur saturé (429 avec Retry-After, puis 503) : nouvel essai, fichier posé ; un 404 n'est pas retenté
        byte[] r1 = "mod R".getBytes();
        servis.put("/cdn/r.jar", r1);
        pannes.put("/cdn/r.jar", 2);
        publier(base, "{\"chemin\":\"mods/r.jar\",\"sha1\":\"" + sha1(r1) + "\",\"url\":\"" + base + "/cdn/r.jar\"}",
            "{\"chemin\":\"mods/absent.jar\",\"sha1\":\"" + sha1(a1) + "\",\"url\":\"" + base + "/cdn/absent.jar\"}");
        long t0 = System.nanoTime();
        r = lancer(jeu, manifeste, monJar);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        verifier("12. posé après 429 puis 503 (" + ms + " ms)", Files.exists(jeu.resolve("mods/r.jar")) && ms >= 2000 && ms < 10000);
        verifier("12. 404 essayé une seule fois", demandes.getOrDefault("/cdn/absent.jar", 0) == 1 && r.erreurs().size() == 1);

        // 8. Serveur des packs injoignable : le jeu démarre tel quel
        servis.remove("/jeton/vantage-sync.json");
        r = lancer(jeu, manifeste, monJar);
        verifier("8. hors ligne sans casse", r.horsLigne() && Files.exists(jeu.resolve("mods/perso.jar")));

        srv.stop(0);
        // Choix du mod par version de Minecraft
        verifier("noyau 1.20.1", Precoce.candidats("1.20.1").equals(List.of("vantagesync/noyau-1.20.1.jar", "vantagesync/noyau-1.20.jar")));
        verifier("noyau 26.3", Precoce.candidats("26.3").equals(List.of("vantagesync/noyau-26.3.jar")));
        verifier("noyau 26.3.1 → 26.3", Precoce.candidats("26.3.1").equals(List.of("vantagesync/noyau-26.3.1.jar", "vantagesync/noyau-26.3.jar")));
        verifier("version inconnue", Precoce.candidats(null).isEmpty() && Precoce.candidats("26").isEmpty());
        // Emplacement du .jar selon le chargeur
        verifier("emplacement file:", Precoce.depuisEmplacement("file:/s/mods/A%20B.jar").equals(Path.of("/s/mods/A B.jar")));
        verifier("emplacement jar: (26.3)", Precoce.depuisEmplacement("jar:file:///s/mods/VantageSync-Essai.jar!/").equals(Path.of("/s/mods/VantageSync-Essai.jar")));
        verifier("emplacement union: (1.20.1)", Precoce.depuisEmplacement("union:/s/mods/VantageSync-Essai.jar%2394!/").equals(Path.of("/s/mods/VantageSync-Essai.jar")));
        verifier("emplacement union: avec espace", Precoce.depuisEmplacement("union:/s/mes mods/x.jar%2394!/").equals(Path.of("/s/mes mods/x.jar")));

        System.out.println(echecs == 0 ? "BANC OK" : "BANC : " + echecs + " échec(s)");
        System.exit(echecs == 0 ? 0 : 1);
    }

    static Synchro.Resultat lancer(Path jeu, URI m, Path monJar) {
        return new Synchro(jeu, m, monJar, (t) -> System.out.println("    " + t), Set.of(), true).lancer(Synchro.Avancement.RIEN);
    }

    static void publier(String base, String... fichiers) {
        String j = "{\"format\":1,\"nom\":\"Banc\",\"mc\":\"26.3\",\"chargeur\":\"forge\",\"chargeurVersion\":\"66.1.9\",\"generation\":\"" + sha1(String.join(",", fichiers).getBytes()) + "\",\"fichiers\":[" + String.join(",", fichiers) + "]}";
        servis.put("/jeton/vantage-sync.json", j.getBytes(StandardCharsets.UTF_8));
    }

    static byte[] jar(String modId) throws java.io.IOException {
        var b = new java.io.ByteArrayOutputStream();
        try (var z = new java.util.zip.ZipOutputStream(b)) {
            z.putNextEntry(new java.util.zip.ZipEntry("META-INF/mods.toml"));
            z.write(("modLoader=\"javafml\"\n[[mods]]\nmodId=\"" + modId + "\"\nversion=\"" + System.nanoTime() + "\"\n[[dependencies." + modId + "]]\n    modId=\"forge\"\n    mandatory=true\n").getBytes());
        }
        return b.toByteArray();
    }

    static void verifier(String nom, boolean ok) {
        System.out.println((ok ? "  ok   " : "  ÉCHEC ") + nom);
        if (!ok) echecs++;
    }

    static String sha1(byte[] d) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(d)); } catch (Exception e) { throw new IllegalStateException(e); }
    }
}
