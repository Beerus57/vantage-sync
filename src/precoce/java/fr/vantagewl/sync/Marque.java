package fr.vantagewl.sync;

import cpw.mods.modlauncher.api.ITransformer;
import cpw.mods.modlauncher.api.ITransformerVotingContext;
import cpw.mods.modlauncher.api.TransformerVoteResult;
import org.objectweb.asm.tree.ClassNode;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Ajoute « VSYNC » à la marque Forge de la poignée de main (« adresse\0FML3\0 » → « adresse\0FML3\0VSYNC\0 »).
 * Un routeur placé devant le serveur sait ainsi, dès le premier paquet, qu'un jeu Forge a Vantage Sync et peut
 * accueillir ailleurs un jeu Forge qui ne l'a pas. Forge ne lit que le deuxième champ (NetworkHooks.getFMLVersion) :
 * le champ ajouté ne change rien pour lui ni pour un autre serveur.
 * ModLauncher 10 lit le type générique du transformateur (ITransformer&lt;ClassNode&gt;) : vraie classe, pas de Proxy.
 * Le ClassNode est lu par réflexion (ASM n'est pas une dépendance) et rien n'est touché si la forme diffère.
 */
final class Marque implements ITransformer<ClassNode> {
    static final String CLASSE = "net.minecraft.network.protocol.handshake.ClientIntentionPacket";
    static final String MARQUE = "VSYNC";

    /** Seulement si l'interface ITransformer du ModLauncher lancé a la forme connue (8 à 10 : sans getTargetType). */
    @SuppressWarnings({ "rawtypes", "unchecked" })
    static List transformateurs(ClassLoader cl) {
        List l = new ArrayList();
        try {
            Class<?> itf = Class.forName("cpw.mods.modlauncher.api.ITransformer", false, cl);
            for (Method m : itf.getMethods()) {
                if (m.getName().equals("getTargetType")) { Journal.info("poignée de main : ModLauncher récent, marque non posée"); return l; }
            }
            Class.forName("org.objectweb.asm.tree.ClassNode", false, cl);
            l.add(new Marque());
        } catch (Throwable t) { Journal.warn("marque de poignée de main non posée", t); }
        return l;
    }

    @Override public ClassNode transform(ClassNode classe, ITransformerVotingContext contexte) { modifier(classe); return classe; }
    @Override public TransformerVoteResult castVote(ITransformerVotingContext contexte) { return TransformerVoteResult.YES; }
    @Override public Set<Target> targets() { return Collections.singleton(Target.targetClass(CLASSE)); }

    /** Chaîne de concaténation (invokedynamic) ou constante contenant « \0FML » et finissant par « \0 ». */
    static void modifier(Object classe) {
        try {
            int n = 0;
            for (Object mn : (List<?>) champ(classe, "methods")) {
                Object insns = champ(mn, "instructions");
                for (Object in : (Object[]) insns.getClass().getMethod("toArray").invoke(insns)) {
                    String type = in.getClass().getSimpleName();
                    if (type.equals("InvokeDynamicInsnNode")) {
                        Object[] args = (Object[]) champ(in, "bsmArgs");
                        for (int i = 0; args != null && i < args.length; i++) {
                            if (args[i] instanceof String && avecMarqueForge((String) args[i])) { args[i] = ajouter((String) args[i]); n++; }
                        }
                    } else if (type.equals("LdcInsnNode")) {
                        Object c = champ(in, "cst");
                        if (c instanceof String && avecMarqueForge((String) c)) {
                            in.getClass().getField("cst").set(in, ajouter((String) c));
                            n++;
                        }
                    }
                }
            }
            Journal.info(n > 0 ? "poignée de main : marque Vantage Sync ajoutée" : "poignée de main : marque Forge introuvable, rien d'ajouté");
        } catch (Throwable t) { Journal.warn("marque de poignée de main non posée", t); }
    }

    /** « …\0FML3\0 » (Forge 1.13–1.20.x) : se termine par le séparateur, pas déjà marqué. */
    static boolean avecMarqueForge(String s) {
        return s.contains("\0FML") && s.endsWith("\0") && !s.contains("\0" + MARQUE + "\0");
    }

    static String ajouter(String s) { return s + MARQUE + "\0"; }

    private static Object champ(Object o, String nom) throws Exception { return o.getClass().getField(nom).get(o); }
}
