package fr.vantagewl.sync;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JSON minimal, sans dépendance : le service de démarrage tourne avant le jeu, sur toutes les versions de Minecraft,
 * et Gson n'y a pas partout la même API (1.12.2 : Gson 2.2). Objets = LinkedHashMap, tableaux = ArrayList,
 * nombres = Double, plus String, Boolean et null.
 */
final class Json {
    private final String s;
    private int i;

    private Json(String s) { this.s = s; }

    static Object lire(String texte) {
        Json j = new Json(texte);
        j.blancs();
        Object v = j.valeur(0);
        j.blancs();
        if (j.i != j.s.length()) throw j.erreur("fin attendue");
        return v;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> objet(Object o) {
        if (!(o instanceof Map)) throw new IllegalArgumentException("objet JSON attendu");
        return (Map<String, Object>) o;
    }

    @SuppressWarnings("unchecked")
    static List<Object> tableau(Object o) {
        if (!(o instanceof List)) throw new IllegalArgumentException("tableau JSON attendu");
        return (List<Object>) o;
    }

    static Map<String, Object> lireObjet(String texte) { return objet(lire(texte)); }

    /** Texte d'un champ, ou null s'il manque (ou n'est pas un texte). */
    static String texte(Map<String, Object> o, String cle) {
        Object v = o == null ? null : o.get(cle);
        return v instanceof String ? (String) v : null;
    }

    private RuntimeException erreur(String m) { return new IllegalArgumentException("JSON : " + m + " (position " + i + ")"); }

    private void blancs() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }

    private Object valeur(int profondeur) {
        if (profondeur > 64) throw erreur("trop imbriqué");
        if (i >= s.length()) throw erreur("valeur attendue");
        char c = s.charAt(i);
        if (c == '{') {
            i++;
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            blancs();
            if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
            while (true) {
                blancs();
                if (i >= s.length() || s.charAt(i) != '"') throw erreur("clé attendue");
                String k = chaine();
                blancs();
                if (i >= s.length() || s.charAt(i) != ':') throw erreur("« : » attendu");
                i++;
                blancs();
                m.put(k, valeur(profondeur + 1));
                blancs();
                if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
                if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
                throw erreur("« , » ou « } » attendu");
            }
        }
        if (c == '[') {
            i++;
            List<Object> l = new ArrayList<Object>();
            blancs();
            if (i < s.length() && s.charAt(i) == ']') { i++; return l; }
            while (true) {
                blancs();
                l.add(valeur(profondeur + 1));
                blancs();
                if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
                if (i < s.length() && s.charAt(i) == ']') { i++; return l; }
                throw erreur("« , » ou « ] » attendu");
            }
        }
        if (c == '"') return chaine();
        if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
        if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
        if (s.startsWith("null", i)) { i += 4; return null; }
        int debut = i;
        while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
        if (debut == i) throw erreur("valeur inconnue");
        try { return Double.valueOf(s.substring(debut, i)); } catch (NumberFormatException e) { throw erreur("nombre invalide"); }
    }

    private String chaine() {
        i++; // "
        StringBuilder b = new StringBuilder();
        while (true) {
            if (i >= s.length()) throw erreur("texte non terminé");
            char c = s.charAt(i++);
            if (c == '"') return b.toString();
            if (c != '\\') { b.append(c); continue; }
            if (i >= s.length()) throw erreur("échappement non terminé");
            char e = s.charAt(i++);
            switch (e) {
                case '"': b.append('"'); break;
                case '\\': b.append('\\'); break;
                case '/': b.append('/'); break;
                case 'b': b.append('\b'); break;
                case 'f': b.append('\f'); break;
                case 'n': b.append('\n'); break;
                case 'r': b.append('\r'); break;
                case 't': b.append('\t'); break;
                case 'u':
                    if (i + 4 > s.length()) throw erreur("\\u incomplet");
                    try { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); } catch (NumberFormatException x) { throw erreur("\\u invalide"); }
                    i += 4;
                    break;
                default: throw erreur("échappement inconnu");
            }
        }
    }

    static String ecrire(Object v) {
        StringBuilder b = new StringBuilder();
        ecrire(b, v);
        return b.toString();
    }

    private static void ecrire(StringBuilder b, Object v) {
        if (v == null) b.append("null");
        else if (v instanceof String) chaine(b, (String) v);
        else if (v instanceof Boolean) b.append(v);
        else if (v instanceof Number) {
            double d = ((Number) v).doubleValue();
            if (d == Math.rint(d) && Math.abs(d) < 1e15) b.append((long) d); else b.append(d);
        } else if (v instanceof Map) {
            b.append('{');
            boolean premier = true;
            for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet()) {
                if (!premier) b.append(',');
                premier = false;
                chaine(b, String.valueOf(e.getKey()));
                b.append(':');
                ecrire(b, e.getValue());
            }
            b.append('}');
        } else if (v instanceof Iterable) {
            b.append('[');
            boolean premier = true;
            for (Object x : (Iterable<?>) v) {
                if (!premier) b.append(',');
                premier = false;
                ecrire(b, x);
            }
            b.append(']');
        } else chaine(b, String.valueOf(v));
    }

    private static void chaine(StringBuilder b, String t) {
        b.append('"');
        for (int k = 0; k < t.length(); k++) {
            char c = t.charAt(k);
            switch (c) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c);
            }
        }
        b.append('"');
    }
}
