package org.Cry_Legende.sHTab.engine;

/** Lecture tolérante d'un nombre rendu par un placeholder (codes couleur, espaces, séparateur de milliers). */
public final class Numbers {

    private Numbers() {
    }

    public static double parse(String s, double fallback) {
        if (s == null) {
            return fallback;
        }
        StringBuilder b = null;
        int n = s.length();
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            if (c == '§' || c == '&' || c == ',' || c == ' ' || c == ' ' || Character.isWhitespace(c)) {
                if (b == null) {
                    b = new StringBuilder(n);
                    b.append(s, 0, i);
                }
                if ((c == '§' || c == '&') && i + 1 < n) {
                    i++;
                }
                continue;
            }
            if (b != null) {
                b.append(c);
            }
        }
        String t = b == null ? s : b.toString();
        if (t.isEmpty()) {
            return fallback;
        }
        try {
            return Double.parseDouble(t);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
