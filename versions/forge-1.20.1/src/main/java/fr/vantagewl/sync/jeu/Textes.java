package fr.vantagewl.sync.jeu;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Forge 1.20.1 : messages de refus en texte (pas de fenêtre de dialogue avant 1.21.6). Textes dans Langues. */
final class Textes {
    static Component message(Langues.Cas cas, String langue, VantageSync.Reglages r, String mc, String chargeur, String version) {
        String court = Langues.court(langue);
        Langues.T t = Langues.textes(court);
        String corps = Langues.corps(cas, t, r.nom(), mc, chargeur, version);
        MutableComponent m = Component.literal(t.titre().replace("{nom}", r.nom())).withStyle(ChatFormatting.BOLD, ChatFormatting.WHITE)
            .append(Component.literal("\n\n" + corps).withStyle(s -> s.withBold(false).withColor(ChatFormatting.GRAY)));
        // Lien vers la page dans la même langue (sections #fr, #ru…)
        if (cas == Langues.Cas.INSTALLER && r.page() != null)
            m.append(Component.literal("\n\n" + t.page() + "\n").withStyle(s -> s.withBold(false).withColor(ChatFormatting.GRAY)))
             .append(Component.literal(r.page() + "#" + court).withStyle(s -> s.withBold(false).withColor(ChatFormatting.AQUA)));
        return m;
    }

    private Textes() { }
}
