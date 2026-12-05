package fr.vantagewl.sync;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.Locale;
import java.util.Map;

/**
 * Messages de refus, composés côté serveur : le joueur sans Vantage Sync n'a pas nos traductions.
 * Langue = celle de ses options Minecraft (fr_fr, ru_ru, be_by…), anglais sinon.
 * {nom} serveur · {mc} version du jeu · {chargeur} Forge/NeoForge/Fabric et sa version · {page} instructions.
 */
final class Textes {
    enum Cas { INSTALLER, RELANCER }

    private record T(String titre, String installer, String relancer, String page) { }

    private static final Map<String, T> TEXTES = Map.of(
        "fr", new T("Bienvenue sur {nom}",
            "Ce serveur installe ses mods tout seul. Il vous faut, une seule fois :\n1. {chargeur} pour Minecraft {mc} (installateur officiel, « Install client »)\n2. le mod Vantage Sync, dans votre dossier mods\nEnsuite, à chaque lancement, les mods s’installent et se mettent à jour automatiquement.",
            "Les mods du serveur ont changé. Relancez Minecraft : ils se mettront à jour pendant le chargement.",
            "Tout est expliqué ici :"),
        "en", new T("Welcome to {nom}",
            "This server installs its mods by itself. You only need, once:\n1. {chargeur} for Minecraft {mc} (official installer, “Install client”)\n2. the Vantage Sync mod, in your mods folder\nAfter that, mods are installed and updated automatically every time you launch the game.",
            "The server’s mods have changed. Restart Minecraft: they will update while the game loads.",
            "Step-by-step guide:"),
        "ru", new T("Добро пожаловать на {nom}",
            "Этот сервер сам устанавливает свои моды. Один раз нужно установить:\n1. {chargeur} для Minecraft {mc} (официальный установщик, «Install client»)\n2. мод Vantage Sync в папку mods\nДальше моды устанавливаются и обновляются автоматически при каждом запуске игры.",
            "Моды сервера изменились. Перезапустите Minecraft: они обновятся во время загрузки.",
            "Подробная инструкция:"),
        "be", new T("Вітаем на {nom}",
            "Гэты сервер сам усталёўвае свае моды. Адзін раз трэба ўсталяваць:\n1. {chargeur} для Minecraft {mc} (афіцыйны ўсталёўшчык, «Install client»)\n2. мод Vantage Sync у папку mods\nДалей моды ўсталёўваюцца і абнаўляюцца аўтаматычна пры кожным запуску гульні.",
            "Моды сервера змяніліся. Перазапусціце Minecraft: яны абновяцца падчас загрузкі.",
            "Падрабязная інструкцыя:"),
        "uk", new T("Ласкаво просимо на {nom}",
            "Цей сервер сам встановлює свої моди. Один раз потрібно встановити:\n1. {chargeur} для Minecraft {mc} (офіційний інсталятор, «Install client»)\n2. мод Vantage Sync у папку mods\nДалі моди встановлюються й оновлюються автоматично під час кожного запуску гри.",
            "Моди сервера змінилися. Перезапустіть Minecraft: вони оновляться під час завантаження.",
            "Покрокова інструкція:"),
        "pl", new T("Witaj na {nom}",
            "Ten serwer sam instaluje swoje mody. Wystarczy raz zainstalować:\n1. {chargeur} dla Minecrafta {mc} (oficjalny instalator, „Install client”)\n2. mod Vantage Sync w folderze mods\nPotem mody instalują się i aktualizują automatycznie przy każdym uruchomieniu gry.",
            "Mody serwera się zmieniły. Uruchom ponownie Minecrafta: zaktualizują się podczas ładowania.",
            "Instrukcja krok po kroku:"),
        "de", new T("Willkommen auf {nom}",
            "Dieser Server installiert seine Mods selbst. Du brauchst einmalig:\n1. {chargeur} für Minecraft {mc} (offizieller Installer, „Install client“)\n2. den Mod Vantage Sync in deinem mods-Ordner\nDanach werden die Mods bei jedem Start automatisch installiert und aktualisiert.",
            "Die Mods des Servers haben sich geändert. Starte Minecraft neu: sie werden beim Laden aktualisiert.",
            "Schritt-für-Schritt-Anleitung:"),
        "es", new T("Bienvenido a {nom}",
            "Este servidor instala sus mods solo. Solo necesitas, una vez:\n1. {chargeur} para Minecraft {mc} (instalador oficial, «Install client»)\n2. el mod Vantage Sync, en tu carpeta mods\nDespués, los mods se instalan y actualizan automáticamente cada vez que abres el juego.",
            "Los mods del servidor han cambiado. Reinicia Minecraft: se actualizarán mientras carga el juego.",
            "Guía paso a paso:"),
        "pt", new T("Bem-vindo ao {nom}",
            "Este servidor instala os seus mods sozinho. Você só precisa, uma vez:\n1. {chargeur} para Minecraft {mc} (instalador oficial, “Install client”)\n2. o mod Vantage Sync, na sua pasta mods\nDepois disso, os mods são instalados e atualizados automaticamente sempre que você abre o jogo.",
            "Os mods do servidor mudaram. Reinicie o Minecraft: eles serão atualizados durante o carregamento.",
            "Guia passo a passo:")
    );

    private static final Map<String, String> CHARGEURS = Map.of("forge", "Forge", "neoforge", "NeoForge", "fabric", "Fabric", "quilt", "Quilt");

    static Component message(Cas cas, String langue, VantageSync.Reglages r, String mc, String chargeur, String version) {
        String code = langue == null ? "en" : langue.toLowerCase(Locale.ROOT);
        String court = code.length() >= 2 ? code.substring(0, 2) : code;
        if (!TEXTES.containsKey(court)) court = "en";
        T t = TEXTES.get(court);
        String nomChargeur = CHARGEURS.getOrDefault(chargeur == null ? "forge" : chargeur, "Forge") + (version == null ? "" : " " + version);
        String corps = (cas == Cas.INSTALLER ? t.installer() : t.relancer())
            .replace("{nom}", r.nom()).replace("{mc}", mc == null ? "" : mc).replace("{chargeur}", nomChargeur);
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
