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
import java.util.Optional;

/**
 * Messages de refus composés côté serveur (le joueur sans Vantage Sync n'a pas nos traductions) :
 * textes dans Langues (commun à toutes les versions), mise en forme ici. Fenêtre de dialogue : 1.21.6 et suivantes.
 */
final class Textes {
    static final Identifier QUITTER = Identifier.fromNamespaceAndPath(VantageSync.ID, "quitter");


    /** Fenêtre affichée pendant la connexion : liens cliquables (confirmation du jeu), copie, sortie. */
    static Dialog dialogue(Langues.Cas cas, String langue, VantageSync.Reglages r, String mc, String chargeur, String version) {
        String court = Langues.court(langue);
        Langues.T t = Langues.textes(court);
        CommonDialogData commun = new CommonDialogData(
            Component.literal(t.titre().replace("{nom}", r.nom())), Optional.empty(), true, false, DialogAction.NONE,
            Langues.corps(cas, t, r.nom(), mc, chargeur, version).lines().filter(l -> !l.isBlank())   // une ligne par bloc : les étapes ne se coupent pas au milieu
                .map(l -> (DialogBody) new PlainMessage(Component.literal(l).withStyle(Character.isDigit(l.charAt(0)) ? ChatFormatting.WHITE : ChatFormatting.GRAY), 420)).toList(),
            List.of());
        ActionButton quitter = new ActionButton(new CommonButtonData(Component.literal(t.quitter()), 150),
            Optional.of(new StaticAction(new ClickEvent.Custom(QUITTER, Optional.empty()))));
        if (cas != Langues.Cas.INSTALLER || r.page() == null) return new NoticeDialog(commun, quitter);
        String lien = r.page() + "#" + court;
        Optional<Component> infobulle = Optional.of(Component.literal(lien));
        return new MultiActionDialog(commun, List.of(
            new ActionButton(new CommonButtonData(Component.literal(t.guide()), infobulle, 150), Optional.of(new StaticAction(new ClickEvent.OpenUrl(URI.create(lien))))),
            new ActionButton(new CommonButtonData(Component.literal(t.copier()), infobulle, 150), Optional.of(new StaticAction(new ClickEvent.CopyToClipboard(lien))))),
            Optional.of(quitter), 2);
    }

    static Component auRevoir(String langue, VantageSync.Reglages r) {
        return Component.literal(Langues.textes(langue).auRevoir().replace("{nom}", r.nom()));
    }

    /** Version texte, si la fenêtre n'a pas pu servir (délai dépassé). */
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
