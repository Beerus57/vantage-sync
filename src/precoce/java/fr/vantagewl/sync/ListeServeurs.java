package fr.vantagewl.sync;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ajoute le serveur à la liste Multijoueur (servers.dat, NBT non compressé, même format de 1.7 à aujourd'hui),
 * avant que le jeu ne démarre : marche sur toutes les versions, sans mod « en jeu ».
 * Les entrées existantes sont relues et réécrites telles quelles (icônes, options), rien d'autre n'est touché.
 */
final class ListeServeurs {
    /** Étiquette NBT : type + valeur (Map pour un compound, Liste pour une liste). */
    static final class Tag {
        final byte type;
        final Object valeur;
        Tag(byte type, Object valeur) { this.type = type; this.valeur = valeur; }
    }

    static final class Liste {
        final byte type;
        final List<Tag> elements;
        Liste(byte type, List<Tag> elements) { this.type = type; this.elements = elements; }
    }

    /** Rend true si le serveur a été ajouté. */
    static boolean ajouter(Path jeu, String nom, String adresse) throws IOException {
        if (adresse == null || adresse.trim().isEmpty()) return false;
        Path f = jeu.resolve("servers.dat");
        Map<String, Tag> racine;
        if (Files.isRegularFile(f) && Files.size(f) > 0) {
            if (Files.size(f) > (16 << 20)) return false;
            racine = lire(Files.readAllBytes(f));
            if (racine == null) return false; // illisible : on ne touche à rien
        } else racine = new LinkedHashMap<String, Tag>();
        Tag servers = racine.get("servers");
        Liste l;
        if (servers == null) { l = new Liste((byte) 10, new ArrayList<Tag>()); racine.put("servers", new Tag((byte) 9, l)); }
        else if (servers.type == 9) l = (Liste) servers.valeur;
        else return false;
        if (l.type != 10 && !l.elements.isEmpty()) return false;
        for (Tag t : l.elements) {
            @SuppressWarnings("unchecked") Map<String, Tag> s = (Map<String, Tag>) t.valeur;
            Tag ip = s.get("ip");
            if (ip != null && ip.type == 8 && adresse.equalsIgnoreCase((String) ip.valeur)) return false;
        }
        Map<String, Tag> s = new LinkedHashMap<String, Tag>();
        s.put("name", new Tag((byte) 8, nom));
        s.put("ip", new Tag((byte) 8, adresse));
        s.put("acceptTextures", new Tag((byte) 1, (byte) 1)); // pack de ressources du serveur accepté
        l.elements.add(0, new Tag((byte) 10, s)); // en tête de liste
        Liste nouvelle = new Liste((byte) 10, l.elements);
        racine.put("servers", new Tag((byte) 9, nouvelle));
        if (Files.isRegularFile(f)) Files.copy(f, jeu.resolve("servers.dat_old"), StandardCopyOption.REPLACE_EXISTING);
        Outils.ecrireAtomique(f, ecrire(racine));
        return true;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Tag> lire(byte[] octets) {
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(octets));
            if (in.readByte() != 10) return null;
            in.readUTF();
            return (Map<String, Tag>) valeur(in, (byte) 10, 0);
        } catch (Exception e) { return null; }
    }

    private static Object valeur(DataInputStream in, byte type, int prof) throws IOException {
        if (prof > 32) throw new IOException("NBT trop imbriqué");
        switch (type) {
            case 1: return in.readByte();
            case 2: return in.readShort();
            case 3: return in.readInt();
            case 4: return in.readLong();
            case 5: return in.readFloat();
            case 6: return in.readDouble();
            case 7: { byte[] b = new byte[taille(in)]; in.readFully(b); return b; }
            case 8: return in.readUTF();
            case 9: {
                byte t = in.readByte();
                int n = taille(in);
                List<Tag> l = new ArrayList<Tag>();
                for (int k = 0; k < n; k++) l.add(new Tag(t, valeur(in, t, prof + 1)));
                return new Liste(t, l);
            }
            case 10: {
                Map<String, Tag> m = new LinkedHashMap<String, Tag>();
                for (byte t; (t = in.readByte()) != 0; ) { String k = in.readUTF(); m.put(k, new Tag(t, valeur(in, t, prof + 1))); }
                return m;
            }
            case 11: { int n = taille(in); int[] v = new int[n]; for (int k = 0; k < n; k++) v[k] = in.readInt(); return v; }
            case 12: { int n = taille(in); long[] v = new long[n]; for (int k = 0; k < n; k++) v[k] = in.readLong(); return v; }
            default: throw new IOException("NBT : type " + type);
        }
    }

    private static int taille(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > (16 << 20)) throw new IOException("NBT : taille " + n);
        return n;
    }

    static byte[] ecrire(Map<String, Tag> racine) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(b);
        out.writeByte(10);
        out.writeUTF("");
        ecrire(out, (byte) 10, racine);
        out.flush();
        return b.toByteArray();
    }

    @SuppressWarnings("unchecked")
    private static void ecrire(DataOutputStream out, byte type, Object v) throws IOException {
        switch (type) {
            case 1: out.writeByte((Byte) v); break;
            case 2: out.writeShort((Short) v); break;
            case 3: out.writeInt((Integer) v); break;
            case 4: out.writeLong((Long) v); break;
            case 5: out.writeFloat((Float) v); break;
            case 6: out.writeDouble((Double) v); break;
            case 7: { byte[] a = (byte[]) v; out.writeInt(a.length); out.write(a); break; }
            case 8: out.writeUTF((String) v); break;
            case 9: {
                Liste l = (Liste) v;
                out.writeByte(l.elements.isEmpty() ? 0 : l.type);
                out.writeInt(l.elements.size());
                for (Tag t : l.elements) ecrire(out, l.type, t.valeur);
                break;
            }
            case 10: {
                for (Map.Entry<String, Tag> e : ((Map<String, Tag>) v).entrySet()) {
                    out.writeByte(e.getValue().type);
                    out.writeUTF(e.getKey());
                    ecrire(out, e.getValue().type, e.getValue().valeur);
                }
                out.writeByte(0);
                break;
            }
            case 11: { int[] a = (int[]) v; out.writeInt(a.length); for (int x : a) out.writeInt(x); break; }
            case 12: { long[] a = (long[]) v; out.writeInt(a.length); for (long x : a) out.writeLong(x); break; }
            default: throw new IOException("NBT : type " + type);
        }
    }

    private ListeServeurs() { }
}
