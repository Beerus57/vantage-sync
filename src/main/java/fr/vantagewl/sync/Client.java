package fr.vantagewl.sync;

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
import net.minecraftforge.fml.loading.progress.ProgressMeter;
import net.minecraftforge.fml.loading.progress.StartupNotificationManager;

import java.nio.file.Path;

/** Côté joueur : synchro au lancement (barre de progression de l'écran de chargement), puis écran titre. */
final class Client {
    private static Synchro.Resultat resultat;
    private static boolean montre;

    static void init(Path monJar) {
        VantageSync.Reglages r = VantageSync.REGLAGES;
        Path jeu = FMLPaths.GAMEDIR.get();
        ProgressMeter[] barre = {null};
        Synchro synchro = new Synchro(jeu, r.manifeste(), monJar, (t) -> VantageSync.LOG.info("Vantage Sync : {}", t));
        resultat = synchro.lancer(new Synchro.Avancement() {
            public void debut(int total) { if (total > 0) barre[0] = StartupNotificationManager.addProgressBar("Vantage Sync · " + r.nom(), total); }
            public void fait(int n, String chemin) { if (barre[0] != null) { barre[0].setAbsolute(n); barre[0].label("Vantage Sync · " + n + " / " + barre[0].steps()); } }
        });
        if (barre[0] != null) barre[0].complete();
        Path maj = synchro.majDuMod();
        if (maj != null) try { MiseAJour.programmer(maj, monJar); } catch (Exception x) { VantageSync.LOG.warn("Vantage Sync : mise à jour non programmée", x); }
        VantageSync.LOG.info("Vantage Sync : {} changement(s), relance {}", resultat.installes() + resultat.remplaces() + resultat.retires(), resultat.redemarrer() ? "nécessaire" : "inutile");
        ScreenEvent.Opening.BUS.addListener(Client::ouverture);
    }

    /** Premier écran du jeu (titre, ou accueil du tout premier lancement) : serveur ajouté à la liste Multijoueur, puis « relancez le jeu » si des mods ont changé. */
    private static boolean ouverture(ScreenEvent.Opening e) {
        if (montre || resultat == null || !(e.getNewScreen() instanceof TitleScreen || e.getNewScreen() instanceof AccessibilityOnboardingScreen)) return false;
        montre = true;
        try { return afficher(e); } catch (Throwable t) { VantageSync.LOG.error("Vantage Sync : écran non affiché", t); return false; }
    }

    private static boolean afficher(ScreenEvent.Opening e) {
        Minecraft mc = Minecraft.getInstance();
        Screen suivant = e.getNewScreen();
        ajouterServeur(mc);
        int changes = resultat.installes() + resultat.remplaces() + resultat.retires();
        if (!resultat.redemarrer() && resultat.erreurs().isEmpty()) return false;
        VantageSync.Reglages r = VantageSync.REGLAGES;
        Component message = resultat.redemarrer() ? Component.translatable("vantagesync.redemarrer", changes) : Component.translatable("vantagesync.erreurs", resultat.erreurs().size());
        if (resultat.redemarrer() && !resultat.erreurs().isEmpty()) message = message.copy().append("\n\n").append(Component.translatable("vantagesync.erreurs", resultat.erreurs().size()));
        VantageSync.LOG.info("Vantage Sync : écran « relancer le jeu » affiché");
        if (Boolean.getBoolean("vantagesync.capture")) capture(mc); // banc seulement (-Dvantagesync.capture=true)
        e.setNewScreen(new ConfirmScreen((quitter) -> {
            if (quitter) mc.stop();
            else mc.setScreenAndShow(suivant);
        }, Component.translatable("vantagesync.titre", r.nom()), message, Component.translatable("vantagesync.quitter"), Component.translatable("vantagesync.plustard")));
        return false;
    }

    /** Banc : capture d'écran 4 s après l'affichage (dossier screenshots du jeu). */
    private static void capture(Minecraft mc) {
        Thread t = new Thread(() -> {
            try { Thread.sleep(4000); } catch (InterruptedException x) { return; }
            mc.execute(() -> net.minecraft.client.Screenshot.grab(mc, false));
        });
        t.setDaemon(true);
        t.start();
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

    /** Réponse au Bonjour du serveur : génération installée, et relance en attente ou non. */
    static void repondre(Reseau.Bonjour b, Connection c) {
        String g = resultat != null && resultat.generation() != null ? resultat.generation() : Synchro.generationAppliquee(FMLPaths.GAMEDIR.get());
        if (resultat != null && !resultat.erreurs().isEmpty()) g = "incomplete";
        Reseau.CANAL.send(new Reseau.Bonjour(g, resultat != null && resultat.redemarrer()), c);
    }

    private Client() { }
}
