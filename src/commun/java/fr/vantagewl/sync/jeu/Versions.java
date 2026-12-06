package fr.vantagewl.sync.jeu;

import java.util.HashMap;
import java.util.Map;

/**
 * Numéro de protocole réseau → nom de la version de Minecraft (versions publiées depuis 1.7), pour dire au joueur
 * quelle version il a lancée. Source : PrismarineJS/minecraft-data, data/pc/common/protocolVersions.json (vérifié
 * sur les jeux 1.20.1 = 763 et 26.3 = 777). Un numéro absent : sa valeur brute, ou « > 26.3 » s’il est plus récent.
 */
final class Versions {
    private static final Map<Integer, String> NOMS = new HashMap<>();
    static final int DERNIER = 777;
    static {
        Map<Integer, String> p = NOMS;
        p.put(777, "26.3");
        p.put(776, "26.2");
        p.put(775, "26.1 – 26.1.2");
        p.put(774, "1.21.11");
        p.put(773, "1.21.9 / 1.21.10");
        p.put(772, "1.21.7 / 1.21.8");
        p.put(771, "1.21.6");
        p.put(770, "1.21.5");
        p.put(769, "1.21.4");
        p.put(768, "1.21.2 / 1.21.3");
        p.put(767, "1.21 / 1.21.1");
        p.put(766, "1.20.5 / 1.20.6");
        p.put(765, "1.20.3 / 1.20.4");
        p.put(764, "1.20.2");
        p.put(763, "1.20 / 1.20.1");
        p.put(762, "1.19.4");
        p.put(761, "1.19.3");
        p.put(760, "1.19.1 / 1.19.2");
        p.put(759, "1.19");
        p.put(758, "1.18.2");
        p.put(757, "1.18 / 1.18.1");
        p.put(756, "1.17.1");
        p.put(755, "1.17");
        p.put(754, "1.16.4 / 1.16.5");
        p.put(753, "1.16.3");
        p.put(751, "1.16.2");
        p.put(736, "1.16.1");
        p.put(735, "1.16");
        p.put(578, "1.15.2");
        p.put(575, "1.15.1");
        p.put(573, "1.15");
        p.put(498, "1.14.4");
        p.put(490, "1.14.3");
        p.put(485, "1.14.2");
        p.put(480, "1.14.1");
        p.put(477, "1.14");
        p.put(404, "1.13.2");
        p.put(401, "1.13.1");
        p.put(393, "1.13");
        p.put(340, "1.12.2");
        p.put(338, "1.12.1");
        p.put(335, "1.12");
        p.put(316, "1.11.1 / 1.11.2");
        p.put(315, "1.11");
        p.put(210, "1.10 – 1.10.2");
        p.put(110, "1.9.3 / 1.9.4");
        p.put(109, "1.9.2");
        p.put(108, "1.9.1");
        p.put(107, "1.9");
        p.put(47, "1.8 – 1.8.9");
        p.put(5, "1.7.6 – 1.7.10");
        p.put(4, "1.7.2 – 1.7.5");
    }

    static String nom(int protocole) {
        if (protocole < 0) return "?";
        if ((protocole & 0x40000000) != 0) return "snapshot";
        String n = NOMS.get(protocole);
        if (n != null) return n;
        return protocole > DERNIER ? "> " + NOMS.get(DERNIER) : "? (" + protocole + ")";
    }

    private Versions() { }
}
