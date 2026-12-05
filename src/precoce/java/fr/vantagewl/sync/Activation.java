package fr.vantagewl.sync;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Packs de textures et de shaders choisis par le serveur (liste « activer » du manifeste), activés avant que le jeu
 * ne lise ses options : rien à recharger.
 *  - impose : réactivé à chaque lancement ;
 *  - choix  : activé une seule fois, à son arrivée ; ensuite le joueur fait comme il veut.
 * Textures : options.txt (resourcePacks). Shaders : config/oculus.properties (Forge) ou config/iris.properties.
 * Seuls ces réglages sont touchés ; un fichier absent ou illisible n'arrête jamais le jeu.
 */
final class Activation {
    record Pack(String chemin, boolean impose) { }

    private static final Pattern NOM = Pattern.compile("^(resourcepacks|shaderpacks)/[^/]+$");

    static List<Pack> lire(JsonObject manifeste) {
        List<Pack> l = new ArrayList<>();
        if (manifeste == null || !manifeste.has("activer") || !manifeste.get("activer").isJsonArray()) return l;
        for (JsonElement e : manifeste.getAsJsonArray("activer")) {
            if (!e.isJsonObject()) continue;
            JsonObject o = e.getAsJsonObject();
            String chemin = o.has("chemin") ? o.get("chemin").getAsString() : "";
            if (!NOM.matcher(chemin).matches() || !Synchro.CHEMIN.matcher(chemin).matches()) continue;
            l.add(new Pack(chemin, o.has("mode") && "impose".equals(o.get("mode").getAsString())));
        }
        return l;
    }

    /** Applique la liste ; dejaVus (vantagesync/actives.json) retient les packs « au choix » déjà activés une fois. */
    static void appliquer(Path jeu, List<Pack> packs, Consumer<String> journal) {
        if (packs.isEmpty()) return;
        Path vus = jeu.resolve("vantagesync").resolve("actives.json");
        Set<String> dejaVus = lireVus(vus);
        List<String> textures = new ArrayList<>();
        String shader = null;
        for (Pack p : packs) {
            if (!Files.isRegularFile(jeu.resolve(p.chemin()))) continue; // pas (encore) installé
            if (!p.impose() && dejaVus.contains(p.chemin())) continue;
            String nom = p.chemin().substring(p.chemin().indexOf('/') + 1);
            if (p.chemin().startsWith("resourcepacks/")) textures.add("file/" + nom);
            else if (shader == null) shader = nom; // un seul shader à la fois
            dejaVus.add(p.chemin());
        }
        try {
            if (!textures.isEmpty() && activerTextures(jeu.resolve("options.txt"), textures)) journal.accept("pack(s) de textures activé(s) : " + textures);
            if (shader != null) { activerShader(jeu, shader); journal.accept("shader activé : " + shader); }
            Files.createDirectories(vus.getParent());
            JsonArray a = new JsonArray();
            dejaVus.forEach(a::add);
            ecrire(vus, a.toString());
        } catch (Exception e) { journal.accept("packs non activés (" + e.getMessage() + ")"); }
    }

    /** Ajoute les packs en tête de priorité (fin de la liste resourcePacks), sans toucher aux autres lignes. Rend true si changé. */
    static boolean activerTextures(Path options, List<String> ids) throws Exception {
        List<String> avant = Files.isRegularFile(options) ? Files.readAllLines(options, StandardCharsets.UTF_8) : List.of();
        List<String> lignes = new ArrayList<>(avant);
        // Absents ajoutés en tête de priorité (fin de liste) ; déjà là : l'ordre du joueur est gardé
        LinkedHashSet<String> liste = liste(lignes, "resourcePacks:");
        if (liste.isEmpty()) liste.add("vanilla");
        liste.addAll(ids);
        poserListe(lignes, "resourcePacks:", liste);
        // Minecraft retire de la sélection un pack fait pour une autre version, sauf s'il figure aussi ici (« garder quand même ») ;
        // pour un pack compatible, cette liste ne change rien
        LinkedHashSet<String> inc = liste(lignes, "incompatibleResourcePacks:");
        inc.addAll(ids);
        poserListe(lignes, "incompatibleResourcePacks:", inc);
        if (lignes.equals(avant)) return false;
        ecrire(options, String.join("\n", lignes) + "\n");
        return true;
    }

    private static LinkedHashSet<String> liste(List<String> lignes, String cle) {
        LinkedHashSet<String> l = new LinkedHashSet<>();
        for (String x : lignes) if (x.startsWith(cle)) {
            try { for (JsonElement e : JsonParser.parseString(x.substring(cle.length())).getAsJsonArray()) l.add(e.getAsString()); } catch (Exception ignore) { l.clear(); }
            break;
        }
        return l;
    }

    private static void poserListe(List<String> lignes, String cle, Set<String> valeurs) {
        JsonArray a = new JsonArray();
        valeurs.forEach((x) -> a.add(new JsonPrimitive(x)));
        for (int k = 0; k < lignes.size(); k++) if (lignes.get(k).startsWith(cle)) { lignes.set(k, cle + a); return; }
        lignes.add(cle + a);
    }

    /** shaderPack + enableShaders dans le réglage du mod de shaders présent (Oculus sous Forge, Iris ailleurs ; les deux si on ne sait pas). */
    static void activerShader(Path jeu, String nom) throws Exception {
        boolean oculus = false, iris = false;
        Path mods = jeu.resolve("mods");
        if (Files.isDirectory(mods)) try (DirectoryStream<Path> d = Files.newDirectoryStream(mods, "*.jar")) {
            for (Path p : d) { String n = p.getFileName().toString().toLowerCase(); oculus |= n.contains("oculus"); iris |= n.startsWith("iris"); }
        }
        if (!oculus && !iris) oculus = iris = true;
        if (oculus) proprietes(jeu.resolve("config").resolve("oculus.properties"), nom);
        if (iris) proprietes(jeu.resolve("config").resolve("iris.properties"), nom);
    }

    private static void proprietes(Path f, String nom) throws Exception {
        List<String> lignes = Files.isRegularFile(f) ? new ArrayList<>(Files.readAllLines(f, StandardCharsets.ISO_8859_1)) : new ArrayList<>();
        poser(lignes, "shaderPack", echapper(nom));
        poser(lignes, "enableShaders", "true");
        Files.createDirectories(f.getParent());
        Path tmp = f.resolveSibling(f.getFileName() + ".vs-tmp");
        Files.write(tmp, (String.join("\n", lignes) + "\n").getBytes(StandardCharsets.ISO_8859_1));
        Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private static void poser(List<String> lignes, String cle, String valeur) {
        for (int k = 0; k < lignes.size(); k++) if (lignes.get(k).matches("\\s*" + cle + "\\s*[=:].*")) { lignes.set(k, cle + "=" + valeur); return; }
        lignes.add(cle + "=" + valeur);
    }

    /** Valeur de fichier .properties : antislash, deux-points, égal et espace de tête échappés. */
    static String echapper(String v) {
        StringBuilder b = new StringBuilder();
        for (int k = 0; k < v.length(); k++) {
            char c = v.charAt(k);
            if (c == '\\' || c == ':' || c == '=' || c == '#' || c == '!' || (c == ' ' && k == 0)) b.append('\\');
            if (c > 0x7e) b.append(String.format("\\u%04x", (int) c)); else b.append(c);
        }
        return b.toString();
    }

    private static Set<String> lireVus(Path f) {
        Set<String> s = new LinkedHashSet<>();
        try { for (JsonElement e : JsonParser.parseString(Files.readString(f)).getAsJsonArray()) s.add(e.getAsString()); } catch (Exception ignore) { }
        return s;
    }

    private static void ecrire(Path f, String texte) throws Exception {
        Path tmp = f.resolveSibling(f.getFileName() + ".vs-tmp");
        Files.writeString(tmp, texte, StandardCharsets.UTF_8);
        Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private Activation() { }
}
