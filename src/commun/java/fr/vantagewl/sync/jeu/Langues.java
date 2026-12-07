package fr.vantagewl.sync.jeu;

import java.util.Locale;
import java.util.Map;

/**
 * Textes de refus, en Java pur : communs à toutes les versions de Minecraft (src/commun).
 * Langue = celle des options Minecraft du joueur (fr_fr, ru_ru, be_by…), anglais sinon.
 * {nom} serveur · {mc} version du jeu · {chargeur} Forge/NeoForge/Fabric et sa version.
 */
final class Langues {
    enum Cas { INSTALLER, RELANCER, SILENCE, INCOMPLET }

    record T(String titre, String installer, String relancer, String silence, String incomplet, String page, String guide, String copier, String quitter, String auRevoir) { }

    private static final Map<String, T> TEXTES = Map.of(
        "fr", new T("Bienvenue sur {nom}",
            "Ce serveur installe ses mods tout seul. Il vous faut, une seule fois :\n1. {chargeur} pour Minecraft {mc} (installateur officiel, « Install client »)\n2. le mod Vantage Sync, dans votre dossier mods\nEnsuite, à chaque lancement, les mods s’installent et se mettent à jour automatiquement.",
            "Les mods du serveur ont changé. Relancez Minecraft : ils se mettront à jour pendant le chargement.",
            "Vantage Sync est installé mais n’a pas répondu au serveur. Relancez Minecraft. Si cela se reproduit, réinstallez Vantage Sync en suivant le guide.",
            "Certains mods du serveur n’ont pas pu être installés au dernier lancement (connexion coupée ou fichier en cours d’utilisation). Relancez Minecraft : Vantage Sync réessaiera.",
            "Tout est expliqué ici :",
            "Ouvrir le guide", "Copier le lien", "Quitter", "À tout de suite sur {nom} !"),
        "en", new T("Welcome to {nom}",
            "This server installs its mods by itself. You only need, once:\n1. {chargeur} for Minecraft {mc} (official installer, “Install client”)\n2. the Vantage Sync mod, in your mods folder\nAfter that, mods are installed and updated automatically every time you launch the game.",
            "The server’s mods have changed. Restart Minecraft: they will update while the game loads.",
            "Vantage Sync is installed but did not answer the server. Restart Minecraft. If it happens again, reinstall Vantage Sync by following the guide.",
            "Some of the server’s mods could not be installed at the last launch (connection lost or file in use). Restart Minecraft: Vantage Sync will try again.",
            "Step-by-step guide:",
            "Open the guide", "Copy the link", "Leave", "See you soon on {nom}!"),
        "ru", new T("Добро пожаловать на {nom}",
            "Этот сервер сам устанавливает свои моды. Один раз нужно установить:\n1. {chargeur} для Minecraft {mc} (официальный установщик, «Install client»)\n2. мод Vantage Sync в папку mods\nДальше моды устанавливаются и обновляются автоматически при каждом запуске игры.",
            "Моды сервера изменились. Перезапустите Minecraft: они обновятся во время загрузки.",
            "Vantage Sync установлен, но не ответил серверу. Перезапустите Minecraft. Если это повторится, переустановите Vantage Sync по инструкции.",
            "Некоторые моды сервера не удалось установить при последнем запуске (обрыв соединения или файл занят). Перезапустите Minecraft: Vantage Sync попробует снова.",
            "Подробная инструкция:",
            "Открыть инструкцию", "Скопировать ссылку", "Выйти", "До скорой встречи на {nom}!"),
        "be", new T("Вітаем на {nom}",
            "Гэты сервер сам усталёўвае свае моды. Адзін раз трэба ўсталяваць:\n1. {chargeur} для Minecraft {mc} (афіцыйны ўсталёўшчык, «Install client»)\n2. мод Vantage Sync у папку mods\nДалей моды ўсталёўваюцца і абнаўляюцца аўтаматычна пры кожным запуску гульні.",
            "Моды сервера змяніліся. Перазапусціце Minecraft: яны абновяцца падчас загрузкі.",
            "Vantage Sync усталяваны, але не адказаў серверу. Перазапусціце Minecraft. Калі гэта паўторыцца, пераўсталюйце Vantage Sync па інструкцыі.",
            "Некаторыя моды сервера не ўдалося ўсталяваць пры апошнім запуску (абрыў злучэння або файл заняты). Перазапусціце Minecraft: Vantage Sync паспрабуе зноў.",
            "Падрабязная інструкцыя:",
            "Адкрыць інструкцыю", "Скапіяваць спасылку", "Выйсці", "Да хуткай сустрэчы на {nom}!"),
        "uk", new T("Ласкаво просимо на {nom}",
            "Цей сервер сам встановлює свої моди. Один раз потрібно встановити:\n1. {chargeur} для Minecraft {mc} (офіційний інсталятор, «Install client»)\n2. мод Vantage Sync у папку mods\nДалі моди встановлюються й оновлюються автоматично під час кожного запуску гри.",
            "Моди сервера змінилися. Перезапустіть Minecraft: вони оновляться під час завантаження.",
            "Vantage Sync встановлено, але він не відповів серверу. Перезапустіть Minecraft. Якщо це повториться, перевстановіть Vantage Sync за інструкцією.",
            "Деякі моди сервера не вдалося встановити під час останнього запуску (обрив з’єднання або файл зайнятий). Перезапустіть Minecraft: Vantage Sync спробує знову.",
            "Покрокова інструкція:",
            "Відкрити інструкцію", "Скопіювати посилання", "Вийти", "До зустрічі на {nom}!"),
        "pl", new T("Witaj na {nom}",
            "Ten serwer sam instaluje swoje mody. Wystarczy raz zainstalować:\n1. {chargeur} dla Minecrafta {mc} (oficjalny instalator, „Install client”)\n2. mod Vantage Sync w folderze mods\nPotem mody instalują się i aktualizują automatycznie przy każdym uruchomieniu gry.",
            "Mody serwera się zmieniły. Uruchom ponownie Minecrafta: zaktualizują się podczas ładowania.",
            "Vantage Sync jest zainstalowany, ale nie odpowiedział serwerowi. Uruchom ponownie Minecrafta. Jeśli to się powtórzy, zainstaluj Vantage Sync ponownie według instrukcji.",
            "Niektórych modów serwera nie udało się zainstalować przy ostatnim uruchomieniu (zerwane połączenie lub plik w użyciu). Uruchom ponownie Minecrafta: Vantage Sync spróbuje jeszcze raz.",
            "Instrukcja krok po kroku:",
            "Otwórz instrukcję", "Kopiuj link", "Wyjdź", "Do zobaczenia na {nom}!"),
        "de", new T("Willkommen auf {nom}",
            "Dieser Server installiert seine Mods selbst. Du brauchst einmalig:\n1. {chargeur} für Minecraft {mc} (offizieller Installer, „Install client“)\n2. den Mod Vantage Sync in deinem mods-Ordner\nDanach werden die Mods bei jedem Start automatisch installiert und aktualisiert.",
            "Die Mods des Servers haben sich geändert. Starte Minecraft neu: sie werden beim Laden aktualisiert.",
            "Vantage Sync ist installiert, hat dem Server aber nicht geantwortet. Starte Minecraft neu. Passiert das wieder, installiere Vantage Sync laut Anleitung neu.",
            "Einige Mods des Servers konnten beim letzten Start nicht installiert werden (Verbindung abgebrochen oder Datei in Benutzung). Starte Minecraft neu: Vantage Sync versucht es erneut.",
            "Schritt-für-Schritt-Anleitung:",
            "Anleitung öffnen", "Link kopieren", "Verlassen", "Bis gleich auf {nom}!"),
        "es", new T("Bienvenido a {nom}",
            "Este servidor instala sus mods solo. Solo necesitas, una vez:\n1. {chargeur} para Minecraft {mc} (instalador oficial, «Install client»)\n2. el mod Vantage Sync, en tu carpeta mods\nDespués, los mods se instalan y actualizan automáticamente cada vez que abres el juego.",
            "Los mods del servidor han cambiado. Reinicia Minecraft: se actualizarán mientras carga el juego.",
            "Vantage Sync está instalado, pero no respondió al servidor. Reinicia Minecraft. Si vuelve a pasar, reinstala Vantage Sync siguiendo la guía.",
            "Algunos mods del servidor no se pudieron instalar en el último inicio (conexión perdida o archivo en uso). Reinicia Minecraft: Vantage Sync lo intentará de nuevo.",
            "Guía paso a paso:",
            "Abrir la guía", "Copiar el enlace", "Salir", "¡Hasta pronto en {nom}!"),
        "pt", new T("Bem-vindo ao {nom}",
            "Este servidor instala os seus mods sozinho. Você só precisa, uma vez:\n1. {chargeur} para Minecraft {mc} (instalador oficial, “Install client”)\n2. o mod Vantage Sync, na sua pasta mods\nDepois disso, os mods são instalados e atualizados automaticamente sempre que você abre o jogo.",
            "Os mods do servidor mudaram. Reinicie o Minecraft: eles serão atualizados durante o carregamento.",
            "O Vantage Sync está instalado, mas não respondeu ao servidor. Reinicie o Minecraft. Se acontecer de novo, reinstale o Vantage Sync seguindo o guia.",
            "Alguns mods do servidor não puderam ser instalados no último início (conexão perdida ou arquivo em uso). Reinicie o Minecraft: o Vantage Sync tentará novamente.",
            "Guia passo a passo:",
            "Abrir o guia", "Copiar o link", "Sair", "Até já no {nom}!")
    );

    private static final Map<String, String> CHARGEURS = Map.of("forge", "Forge", "neoforge", "NeoForge", "fabric", "Fabric", "quilt", "Quilt");

    static String court(String langue) {
        String code = langue == null ? "en" : langue.toLowerCase(Locale.ROOT);
        String court = code.length() >= 2 ? code.substring(0, 2) : code;
        return TEXTES.containsKey(court) ? court : "en";
    }

    /** Cas où le lien du guide aide : installer Vantage Sync, ou le réinstaller s’il ne répond pas. */
    /**
     * Lien tel qu'affiché dans un écran de Minecraft, où il ne se clique ni ne se copie : à taper, donc le plus court
     * possible (« vantagewl.com/mc/vantage-mc ») ; sans « https:// » ni barre finale, le navigateur les remet.
     */
    static String aTaper(String url) {
        if (url == null) return null;
        String s = url.replaceFirst("^https?://", "").replaceFirst("^www\\.", "");
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    static boolean avecGuide(Cas cas) { return cas == Cas.INSTALLER || cas == Cas.SILENCE; }

    static T textes(String langue) { return TEXTES.get(court(langue)); }

    static String corps(Cas cas, T t, String nom, String mc, String chargeur, String version) {
        String nomChargeur = CHARGEURS.getOrDefault(chargeur == null ? "forge" : chargeur, "Forge") + (version == null ? "" : " " + version);
        String texte = switch (cas) {
            case INSTALLER -> t.installer();
            case RELANCER -> t.relancer();
            case SILENCE -> t.silence();
            case INCOMPLET -> t.incomplet();
        };
        return texte
            .replace("{nom}", nom).replace("{mc}", mc == null ? "" : mc).replace("{chargeur}", nomChargeur);
    }

    private Langues() { }
}
