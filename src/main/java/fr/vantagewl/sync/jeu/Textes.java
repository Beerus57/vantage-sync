package fr.vantagewl.sync.jeu;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.CommonButtonData;
import net.minecraft.server.dialog.CommonDialogData;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.DialogAction;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.NoticeDialog;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.dialog.body.PlainMessage;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Messages de refus, composés côté serveur : le joueur sans Vantage Sync n'a pas nos traductions.
 * Langue = celle de ses options Minecraft (fr_fr, ru_ru, be_by…), anglais sinon.
 * {nom} serveur · {mc} version du jeu · {chargeur} Forge/NeoForge/Fabric et sa version · {page} instructions.
 */
final class Textes {
    enum Cas { INSTALLER, RELANCER }

    private record T(String titre, String installer, String relancer, String page, String guide, String copier, String quitter, String auRevoir) { }

    private static final Map<String, T> TEXTES = Map.of(
        "fr", new T("Bienvenue sur {nom}",
            "Ce serveur installe ses mods tout seul. Il vous faut, une seule fois :\n1. {chargeur} pour Minecraft {mc} (installateur officiel, « Install client »)\n2. le mod Vantage Sync, dans votre dossier mods\nEnsuite, à chaque lancement, les mods s’installent et se mettent à jour automatiquement.",
            "Les mods du serveur ont changé. Relancez Minecraft : ils se mettront à jour pendant le chargement.",
            "Tout est expliqué ici :",
            "Ouvrir le guide", "Copier le lien", "Quitter", "À tout de suite sur {nom} !"),
        "en", new T("Welcome to {nom}",
            "This server installs its mods by itself. You only need, once:\n1. {chargeur} for Minecraft {mc} (official installer, “Install client”)\n2. the Vantage Sync mod, in your mods folder\nAfter that, mods are installed and updated automatically every time you launch the game.",
            "The server’s mods have changed. Restart Minecraft: they will update while the game loads.",
            "Step-by-step guide:",
            "Open the guide", "Copy the link", "Leave", "See you soon on {nom}!"),
        "ru", new T("Добро пожаловать на {nom}",
            "Этот сервер сам устанавливает свои моды. Один раз нужно установить:\n1. {chargeur} для Minecraft {mc} (официальный установщик, «Install client»)\n2. мод Vantage Sync в папку mods\nДальше моды устанавливаются и обновляются автоматически при каждом запуске игры.",
            "Моды сервера изменились. Перезапустите Minecraft: они обновятся во время загрузки.",
            "Подробная инструкция:",
            "Открыть инструкцию", "Скопировать ссылку", "Выйти", "До скорой встречи на {nom}!"),
        "be", new T("Вітаем на {nom}",
            "Гэты сервер сам усталёўвае свае моды. Адзін раз трэба ўсталяваць:\n1. {chargeur} для Minecraft {mc} (афіцыйны ўсталёўшчык, «Install client»)\n2. мод Vantage Sync у папку mods\nДалей моды ўсталёўваюцца і абнаўляюцца аўтаматычна пры кожным запуску гульні.",
            "Моды сервера змяніліся. Перазапусціце Minecraft: яны абновяцца падчас загрузкі.",
            "Падрабязная інструкцыя:",
            "Адкрыць інструкцыю", "Скапіяваць спасылку", "Выйсці", "Да хуткай сустрэчы на {nom}!"),
        "uk", new T("Ласкаво просимо на {nom}",
            "Цей сервер сам встановлює свої моди. Один раз потрібно встановити:\n1. {chargeur} для Minecraft {mc} (офіційний інсталятор, «Install client»)\n2. мод Vantage Sync у папку mods\nДалі моди встановлюються й оновлюються автоматично під час кожного запуску гри.",
            "Моди сервера змінилися. Перезапустіть Minecraft: вони оновляться під час завантаження.",
            "Покрокова інструкція:",
            "Відкрити інструкцію", "Скопіювати посилання", "Вийти", "До зустрічі на {nom}!"),
        "pl", new T("Witaj na {nom}",
            "Ten serwer sam instaluje swoje mody. Wystarczy raz zainstalować:\n1. {chargeur} dla Minecrafta {mc} (oficjalny instalator, „Install client”)\n2. mod Vantage Sync w folderze mods\nPotem mody instalują się i aktualizują automatycznie przy każdym uruchomieniu gry.",
            "Mody serwera się zmieniły. Uruchom ponownie Minecrafta: zaktualizują się podczas ładowania.",
            "Instrukcja krok po kroku:",
            "Otwórz instrukcję", "Kopiuj link", "Wyjdź", "Do zobaczenia na {nom}!"),
        "de", new T("Willkommen auf {nom}",
            "Dieser Server installiert seine Mods selbst. Du brauchst einmalig:\n1. {chargeur} für Minecraft {mc} (offizieller Installer, „Install client“)\n2. den Mod Vantage Sync in deinem mods-Ordner\nDanach werden die Mods bei jedem Start automatisch installiert und aktualisiert.",
            "Die Mods des Servers haben sich geändert. Starte Minecraft neu: sie werden beim Laden aktualisiert.",
            "Schritt-für-Schritt-Anleitung:",
            "Anleitung öffnen", "Link kopieren", "Verlassen", "Bis gleich auf {nom}!"),
        "es", new T("Bienvenido a {nom}",
            "Este servidor instala sus mods solo. Solo necesitas, una vez:\n1. {chargeur} para Minecraft {mc} (instalador oficial, «Install client»)\n2. el mod Vantage Sync, en tu carpeta mods\nDespués, los mods se instalan y actualizan automáticamente cada vez que abres el juego.",
            "Los mods del servidor han cambiado. Reinicia Minecraft: se actualizarán mientras carga el juego.",
            "Guía paso a paso:",
            "Abrir la guía", "Copiar el enlace", "Salir", "¡Hasta pronto en {nom}!"),
        "pt", new T("Bem-vindo ao {nom}",
            "Este servidor instala os seus mods sozinho. Você só precisa, uma vez:\n1. {chargeur} para Minecraft {mc} (instalador oficial, “Install client”)\n2. o mod Vantage Sync, na sua pasta mods\nDepois disso, os mods são instalados e atualizados automaticamente sempre que você abre o jogo.",
            "Os mods do servidor mudaram. Reinicie o Minecraft: eles serão atualizados durante o carregamento.",
            "Guia passo a passo:",
            "Abrir o guia", "Copiar o link", "Sair", "Até já no {nom}!")
    );

    private static final Map<String, String> CHARGEURS = Map.of("forge", "Forge", "neoforge", "NeoForge", "fabric", "Fabric", "quilt", "Quilt");

    static final Identifier QUITTER = Identifier.fromNamespaceAndPath(VantageSync.ID, "quitter");

    private static String court(String langue) {
        String code = langue == null ? "en" : langue.toLowerCase(Locale.ROOT);
        String court = code.length() >= 2 ? code.substring(0, 2) : code;
        return TEXTES.containsKey(court) ? court : "en";
    }

    private static String corps(Cas cas, T t, VantageSync.Reglages r, String mc, String chargeur, String version) {
        String nomChargeur = CHARGEURS.getOrDefault(chargeur == null ? "forge" : chargeur, "Forge") + (version == null ? "" : " " + version);
        return (cas == Cas.INSTALLER ? t.installer() : t.relancer())
            .replace("{nom}", r.nom()).replace("{mc}", mc == null ? "" : mc).replace("{chargeur}", nomChargeur);
    }

    /** Fenêtre affichée pendant la connexion : liens cliquables (confirmation du jeu), copie, sortie. */
    static Dialog dialogue(Cas cas, String langue, VantageSync.Reglages r, String mc, String chargeur, String version) {
        String court = court(langue);
        T t = TEXTES.get(court);
        CommonDialogData commun = new CommonDialogData(
            Component.literal(t.titre().replace("{nom}", r.nom())), Optional.empty(), true, false, DialogAction.NONE,
            corps(cas, t, r, mc, chargeur, version).lines().filter(l -> !l.isBlank())   // une ligne par bloc : les étapes ne se coupent pas au milieu
                .map(l -> (DialogBody) new PlainMessage(Component.literal(l).withStyle(Character.isDigit(l.charAt(0)) ? ChatFormatting.WHITE : ChatFormatting.GRAY), 420)).toList(),
            List.of());
        ActionButton quitter = new ActionButton(new CommonButtonData(Component.literal(t.quitter()), 150),
            Optional.of(new StaticAction(new ClickEvent.Custom(QUITTER, Optional.empty()))));
        if (cas != Cas.INSTALLER || r.page() == null) return new NoticeDialog(commun, quitter);
        String lien = r.page() + "#" + court;
        Optional<Component> infobulle = Optional.of(Component.literal(lien));
        return new MultiActionDialog(commun, List.of(
            new ActionButton(new CommonButtonData(Component.literal(t.guide()), infobulle, 150), Optional.of(new StaticAction(new ClickEvent.OpenUrl(URI.create(lien))))),
            new ActionButton(new CommonButtonData(Component.literal(t.copier()), infobulle, 150), Optional.of(new StaticAction(new ClickEvent.CopyToClipboard(lien))))),
            Optional.of(quitter), 2);
    }

    static Component auRevoir(String langue, VantageSync.Reglages r) {
        return Component.literal(TEXTES.get(court(langue)).auRevoir().replace("{nom}", r.nom()));
    }

    /** Version texte, si la fenêtre n'a pas pu servir (délai dépassé). */
    static Component message(Cas cas, String langue, VantageSync.Reglages r, String mc, String chargeur, String version) {
        String court = court(langue);
        T t = TEXTES.get(court);
        String corps = corps(cas, t, r, mc, chargeur, version);
        MutableComponent m = Component.literal(t.titre().replace("{nom}", r.nom())).withStyle(ChatFormatting.BOLD, ChatFormatting.WHITE)
            .append(Component.literal("\n\n" + corps).withStyle(s -> s.withBold(false).withColor(ChatFormatting.GRAY)));
        // Lien vers la page dans la même langue (sections #fr, #ru…)
        if (cas == Cas.INSTALLER && r.page() != null)
            m.append(Component.literal("\n\n" + t.page() + "\n").withStyle(s -> s.withBold(false).withColor(ChatFormatting.GRAY)))
             .append(Component.literal(r.page() + "#" + court).withStyle(s -> s.withBold(false).withColor(ChatFormatting.AQUA)));
        return m;
    }

    private Textes() { }
}
