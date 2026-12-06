package fr.vantagewl.sync;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingUtilities;

/**
 * Petite fenêtre de progression, pour les chargeurs qui n'affichent rien à ce moment-là (Fabric, Quilt, Forge 1.12 et avant) :
 * un premier téléchargement de plusieurs centaines de Mo ne doit pas ressembler à un jeu figé.
 * Jamais sous macOS (AWT avant la fenêtre du jeu y bloque le démarrage), ni sans écran.
 */
final class Fenetre implements Demarrage.Barre {
    private JFrame cadre;
    private JProgressBar barre;
    private JLabel texte;

    static Demarrage.Barre siPossible() {
        try {
            if (Outils.mac() || GraphicsEnvironment.isHeadless() || "false".equals(System.getProperty("vantagesync.fenetre"))) return null;
            return new Fenetre();
        } catch (Throwable t) { return null; }
    }

    public void debut(final String titre, final int total) {
        surEdt(() -> {
            cadre = new JFrame(titre);
            cadre.setUndecorated(true);
            JPanel p = new JPanel(new BorderLayout(0, 10));
            p.setBackground(new Color(0x16, 0x18, 0x1d));
            p.setBorder(BorderFactory.createEmptyBorder(18, 22, 18, 22));
            JLabel t = new JLabel(titre);
            t.setForeground(Color.WHITE);
            t.setFont(t.getFont().deriveFont(Font.BOLD, 15f));
            texte = new JLabel("0 / " + total);
            texte.setForeground(new Color(0xb4, 0xba, 0xc6));
            barre = new JProgressBar(0, total);
            barre.setForeground(new Color(0x3b, 0x82, 0xf6));
            barre.setBackground(new Color(0x26, 0x2a, 0x33));
            barre.setBorderPainted(false);
            barre.setPreferredSize(new Dimension(360, 8));
            p.add(t, BorderLayout.NORTH);
            p.add(barre, BorderLayout.CENTER);
            p.add(texte, BorderLayout.SOUTH);
            cadre.setContentPane(p);
            cadre.pack();
            cadre.setLocationRelativeTo(null);
            cadre.setAlwaysOnTop(true);
            cadre.setVisible(true);
        });
    }

    public void avance(final int n, final int total) {
        surEdt(() -> {
            if (barre == null) return;
            barre.setValue(n);
            texte.setText(n + " / " + total);
        });
    }

    public void fin() {
        surEdt(() -> { if (cadre != null) cadre.dispose(); cadre = null; barre = null; });
    }

    private static void surEdt(Runnable r) {
        try { SwingUtilities.invokeLater(r); } catch (Throwable ignore) { }
    }
}
