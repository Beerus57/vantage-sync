package fr.vantagewl.sync.jeu;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Côté joueur. La synchro a déjà eu lieu, avant le chargement des mods (service de démarrage fr.vantagewl.sync.Precoce) :
 * ici, serveur ajouté à la liste Multijoueur, fichiers en échec signalés, réponse au contrôle du serveur.
 */
final class Client {
    /** Résultat transmis par le service de démarrage ; null s'il n'a pas tourné (développement). */
    private record Resultat(String generation, List<String> erreurs) { }
    private static Resultat resultat;
    private static boolean montre;

    static void init() {
        resultat = lire();
        if (resultat == null) VantageSync.LOG.warn("Vantage Sync : pas de synchro au démarrage (service absent)");
        ScreenEvent.Opening.BUS.addListener(Client::ouverture);
    }

    private static Resultat lire() {
        String j = System.getProperty("vantagesync.resultat");
        if (j == null) return null;
        try {
            JsonObject o = JsonParser.parseString(j).getAsJsonObject();
            List<String> erreurs = new ArrayList<>();
            if (o.has("erreurs")) o.getAsJsonArray("erreurs").forEach((x) -> erreurs.add(x.getAsString()));
            return new Resultat(o.has("generation") && !o.get("generation").isJsonNull() ? o.get("generation").getAsString() : null, erreurs);
        } catch (Exception e) { VantageSync.LOG.warn("Vantage Sync : résultat de synchro illisible", e); return null; }
    }

    /** Premier écran du jeu (titre, ou accueil du tout premier lancement) : serveur ajouté à la liste Multijoueur, puis fichiers en échec s'il y en a. */
    private static boolean ouverture(ScreenEvent.Opening e) {
        if (montre || !(e.getNewScreen() instanceof TitleScreen || e.getNewScreen() instanceof AccessibilityOnboardingScreen)) return false;
        montre = true;
        try { return afficher(e); } catch (Throwable t) { VantageSync.LOG.error("Vantage Sync : écran non affiché", t); return false; }
    }

    private static boolean afficher(ScreenEvent.Opening e) {
        Minecraft mc = Minecraft.getInstance();
        Screen suivant = e.getNewScreen();
        ajouterServeur(mc);
        if (resultat == null || resultat.erreurs().isEmpty()) return false;
        VantageSync.Reglages r = VantageSync.REGLAGES;
        e.setNewScreen(new ConfirmScreen((quitter) -> {
            if (quitter) mc.stop();
            else mc.setScreenAndShow(suivant);
        }, Component.translatable("vantagesync.titre", r.nom()), Component.translatable("vantagesync.erreurs", resultat.erreurs().size()),
            Component.translatable("vantagesync.quitter"), Component.translatable("vantagesync.plustard")));
        return false;
    }

    private static void ajouterServeur(Minecraft mc) {
        VantageSync.Reglages r = VantageSync.REGLAGES;
        if (r.adresse() == null || r.adresse().isBlank()) return;
        try {
            ServerList liste = new ServerList(mc);
            liste.load();
            for (int i = 0; i < liste.size(); i++) if (r.adresse().equalsIgnoreCase(liste.get(i).ip)) return;
            liste.add(new ServerData(r.nom(), r.adresse(), ServerData.Type.OTHER), false);
            liste.save();
            VantageSync.LOG.info("Vantage Sync : {} ajouté à la liste Multijoueur ({})", r.nom(), r.adresse());
        } catch (Exception x) { VantageSync.LOG.warn("Vantage Sync : liste Multijoueur non modifiée", x); }
    }

    /** Réponse au Bonjour du serveur : génération installée (jamais de relance en attente : tout est chargé). */
    static void repondre(Reseau.Bonjour b, Connection c) {
        String g;
        if (resultat != null && resultat.generation() != null) g = resultat.erreurs().isEmpty() ? resultat.generation() : "incomplete";
        else g = generationAppliquee();
        Reseau.CANAL.send(new Reseau.Bonjour(g, false), c);
    }

    private static String generationAppliquee() {
        try {
            JsonObject o = JsonParser.parseString(Files.readString(FMLPaths.GAMEDIR.get().resolve("vantagesync").resolve("etat.json"))).getAsJsonObject();
            return o.get("generation").getAsString();
        } catch (Exception e) { return ""; }
    }

    private Client() { }
}
