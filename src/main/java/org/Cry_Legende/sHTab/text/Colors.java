package org.Cry_Legende.sHTab.text;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Texte coloré vers composant. Syntaxes acceptées, mélangées dans une même ligne :
 * <ul>
 *   <li>codes {@code &} et {@code §} (couleurs, styles, {@code &r}) ; une couleur annule les styles, comme dans le jeu ;</li>
 *   <li>{@code &#RRGGBB}, {@code #RRGGBB} nu, {@code &x&R&R&G&G&B&B} ;</li>
 *   <li>dégradé {@code <#RRGGBB>texte</#RRGGBB>} (couleur de début, couleur de fin ; les styles écrits dedans
 *   restent, une couleur écrite dedans est ignorée) ; {@code <#RRGGBB>} sans fin = simple couleur ;</li>
 *   <li>MiniMessage ({@code <gradient:#a:#b>}, {@code <bold>}…) si l'option est active : la ligne passe alors
 *   entière par MiniMessage, les codes {@code &} y sont traduits en balises.</li>
 * </ul>
 * Les résultats sont gardés dans un petit cache partagé (mêmes lignes chez beaucoup de joueurs).
 */
public final class Colors {

    private static final NamedTextColor[] LEGACY = {
            NamedTextColor.BLACK, NamedTextColor.DARK_BLUE, NamedTextColor.DARK_GREEN, NamedTextColor.DARK_AQUA,
            NamedTextColor.DARK_RED, NamedTextColor.DARK_PURPLE, NamedTextColor.GOLD, NamedTextColor.GRAY,
            NamedTextColor.DARK_GRAY, NamedTextColor.BLUE, NamedTextColor.GREEN, NamedTextColor.AQUA,
            NamedTextColor.RED, NamedTextColor.LIGHT_PURPLE, NamedTextColor.YELLOW, NamedTextColor.WHITE};
    private static final String[] LEGACY_MM = {
            "black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple", "gold", "gray",
            "dark_gray", "blue", "green", "aqua", "red", "light_purple", "yellow", "white"};

    private static final int CACHE_MAX = 4096;
    private static final ConcurrentHashMap<String, Component> CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Component> CACHE_MM = new ConcurrentHashMap<>();

    private Colors() {
    }

    /** Composant d'un texte déjà débarrassé de ses placeholders. */
    public static Component parse(String raw, boolean miniMessage) {
        if (raw == null || raw.isEmpty()) {
            return Component.empty();
        }
        ConcurrentHashMap<String, Component> cache = miniMessage ? CACHE_MM : CACHE;
        Component done = cache.get(raw);
        if (done != null) {
            return done;
        }
        done = miniMessage && hasMiniMessageTag(raw) ? viaMiniMessage(raw) : legacy(raw);
        if (cache.size() >= CACHE_MAX) {
            cache.clear();
        }
        cache.put(raw, done);
        return done;
    }

    // ------------------------------------------------------------------ chemin direct (codes et dégradés maison)

    /** État du style courant pendant la lecture. */
    private static final class State {
        TextColor color;
        boolean bold;
        boolean italic;
        boolean underlined;
        boolean strike;
        boolean magic;

        Style style() {
            Style.Builder b = Style.style();
            if (color != null) {
                b.color(color);
            }
            if (bold) {
                b.decoration(TextDecoration.BOLD, true);
            }
            if (italic) {
                b.decoration(TextDecoration.ITALIC, true);
            }
            if (underlined) {
                b.decoration(TextDecoration.UNDERLINED, true);
            }
            if (strike) {
                b.decoration(TextDecoration.STRIKETHROUGH, true);
            }
            if (magic) {
                b.decoration(TextDecoration.OBFUSCATED, true);
            }
            return b.build();
        }

        void color(TextColor c) {
            color = c;
            bold = italic = underlined = strike = magic = false;
        }

        void reset() {
            color(null);
        }

        /** Style de code {@code k..o} ; false si ce n'en est pas un. */
        boolean decoration(char code) {
            switch (code) {
                case 'k' -> magic = true;
                case 'l' -> bold = true;
                case 'm' -> strike = true;
                case 'n' -> underlined = true;
                case 'o' -> italic = true;
                default -> {
                    return false;
                }
            }
            return true;
        }
    }

    /** Morceaux de texte de même style, collés tels quels à la fin. */
    private static final class Out {
        final List<Component> parts = new ArrayList<>();
        final StringBuilder buf = new StringBuilder();
        Style style = Style.empty();

        void flush() {
            if (buf.length() > 0) {
                parts.add(Component.text(buf.toString(), style));
                buf.setLength(0);
            }
        }

        void append(int codePoint, Style s) {
            if (!s.equals(style)) {
                flush();
                style = s;
            }
            buf.appendCodePoint(codePoint);
        }

        Component build() {
            flush();
            if (parts.isEmpty()) {
                return Component.empty();
            }
            if (parts.size() == 1) {
                return parts.getFirst();
            }
            return Component.textOfChildren(parts.toArray(new Component[0]));
        }
    }

    static Component legacy(String s) {
        State st = new State();
        Out out = new Out();
        Style style = st.style();
        int n = s.length();
        int i = 0;
        while (i < n) {
            char c = s.charAt(i);
            if ((c == '&' || c == '§') && i + 1 < n) {
                int skip = code(s, i, st);
                if (skip > 0) {
                    style = st.style();
                    i += skip;
                    continue;
                }
            } else if (c == '#' && hex6(s, i + 1)) {
                st.color(TextColor.color(Integer.parseInt(s, i + 1, i + 7, 16)));
                style = st.style();
                i += 7;
                continue;
            } else if (c == '<' && i + 8 < n && s.charAt(i + 1) == '#' && hex6(s, i + 2) && s.charAt(i + 8) == '>') {
                TextColor start = TextColor.color(Integer.parseInt(s, i + 2, i + 8, 16));
                int close = closingGradient(s, i + 9);
                if (close < 0) {
                    st.color(start);
                    style = st.style();
                    i += 9;
                    continue;
                }
                TextColor end = TextColor.color(Integer.parseInt(s, close + 3, close + 9, 16));
                gradient(s.substring(i + 9, close), start, end, st, out);
                style = st.style();
                i = close + 10;
                continue;
            }
            int cp = s.codePointAt(i);
            out.append(cp, style);
            i += Character.charCount(cp);
        }
        return out.build();
    }

    /**
     * Code à la position {@code i} ({@code &} ou {@code §}) appliqué à {@code st} ; rend le nombre de caractères lus,
     * 0 si ce n'est pas un code (le caractère reste du texte).
     */
    private static int code(String s, int i, State st) {
        int n = s.length();
        char d = s.charAt(i + 1);
        if (d == '#' && hex6(s, i + 2)) {
            st.color(TextColor.color(Integer.parseInt(s, i + 2, i + 8, 16)));
            return 8;
        }
        if ((d == 'x' || d == 'X') && i + 14 <= n) {
            int rgb = bungeeHex(s, i + 2);
            if (rgb >= 0) {
                st.color(TextColor.color(rgb));
                return 14;
            }
        }
        char k = Character.toLowerCase(d);
        int digit = Character.digit(k, 16);
        if (digit >= 0) {
            st.color(LEGACY[digit]);
            return 2;
        }
        if (k == 'r') {
            st.reset();
            return 2;
        }
        return st.decoration(k) ? 2 : 0;
    }

    /** {@code &R&R&G&G&B&B} à partir de {@code from} : la couleur, ou -1. */
    private static int bungeeHex(String s, int from) {
        int rgb = 0;
        for (int j = 0; j < 6; j++) {
            char m = s.charAt(from + 2 * j);
            if (m != '&' && m != '§') {
                return -1;
            }
            int d = Character.digit(s.charAt(from + 2 * j + 1), 16);
            if (d < 0) {
                return -1;
            }
            rgb = rgb << 4 | d;
        }
        return rgb;
    }

    /** Position du {@code </#RRGGBB>} qui ferme un dégradé, ou -1. */
    private static int closingGradient(String s, int from) {
        int at = from;
        while (true) {
            int k = s.indexOf("</#", at);
            if (k < 0 || k + 10 > s.length()) {
                return -1;
            }
            if (hex6(s, k + 3) && s.charAt(k + 9) == '>') {
                return k;
            }
            at = k + 1;
        }
    }

    private static boolean hex6(String s, int from) {
        if (from + 6 > s.length()) {
            return false;
        }
        for (int j = from; j < from + 6; j++) {
            if (Character.digit(s.charAt(j), 16) < 0) {
                return false;
            }
        }
        return true;
    }

    /**
     * Dégradé : chaque caractère visible prend sa couleur entre {@code a} et {@code b}. Les styles écrits dans le
     * texte restent ; ils partent de rien (une couleur annule les styles d'avant). Le style de la fin continue après.
     */
    private static void gradient(String inner, TextColor a, TextColor b, State st, Out out) {
        State local = new State();
        int[] cps = new int[inner.length()];
        Style[] decos = new Style[inner.length()];
        int count = 0;
        int n = inner.length();
        int i = 0;
        while (i < n) {
            char c = inner.charAt(i);
            if ((c == '&' || c == '§') && i + 1 < n) {
                char k = Character.toLowerCase(inner.charAt(i + 1));
                if (k == '#' && hex6(inner, i + 2)) {
                    i += 8;
                    continue;
                }
                if (k == 'x' && i + 14 <= n && bungeeHex(inner, i + 2) >= 0) {
                    i += 14;
                    continue;
                }
                if (Character.digit(k, 16) >= 0) {
                    i += 2;
                    continue;
                }
                if (k == 'r') {
                    local.reset();
                    i += 2;
                    continue;
                }
                if (local.decoration(k)) {
                    i += 2;
                    continue;
                }
            } else if (c == '#' && hex6(inner, i + 1)) {
                i += 7;
                continue;
            }
            int cp = inner.codePointAt(i);
            cps[count] = cp;
            decos[count] = local.style();
            count++;
            i += Character.charCount(cp);
        }
        for (int j = 0; j < count; j++) {
            float t = count == 1 ? 0f : (float) j / (count - 1);
            TextColor color = TextColor.lerp(t, a, b);
            out.append(cps[j], decos[j].color(color));
        }
        st.color(count == 0 ? a : TextColor.lerp(1f, a, b));
        st.bold = local.bold;
        st.italic = local.italic;
        st.underlined = local.underlined;
        st.strike = local.strike;
        st.magic = local.magic;
    }

    // ------------------------------------------------------------------ MiniMessage

    /** Vrai si le texte porte une balise MiniMessage autre que les dégradés {@code <#a>…</#b>}. */
    static boolean hasMiniMessageTag(String s) {
        int i = s.indexOf('<');
        while (i >= 0 && i + 1 < s.length()) {
            char c = s.charAt(i + 1);
            boolean tag = Character.isLetter(c) || c == '!'
                    || (c == '/' && i + 2 < s.length() && Character.isLetter(s.charAt(i + 2)));
            if (tag && s.indexOf('>', i + 2) > 0) {
                return true;
            }
            i = s.indexOf('<', i + 1);
        }
        return false;
    }

    private static Component viaMiniMessage(String raw) {
        try {
            return MiniMessage.miniMessage().deserialize(toMiniMessage(raw));
        } catch (RuntimeException e) {
            return legacy(raw);
        }
    }

    /** Traduit les codes {@code &}, les couleurs hexadécimales et les dégradés maison en balises MiniMessage. */
    static String toMiniMessage(String s) {
        StringBuilder mm = new StringBuilder(s.length() + 32);
        int n = s.length();
        int i = 0;
        while (i < n) {
            char c = s.charAt(i);
            if ((c == '&' || c == '§') && i + 1 < n) {
                char d = s.charAt(i + 1);
                if (d == '#' && hex6(s, i + 2)) {
                    mm.append("<reset><#").append(s, i + 2, i + 8).append('>');
                    i += 8;
                    continue;
                }
                if ((d == 'x' || d == 'X') && i + 14 <= n) {
                    int rgb = bungeeHex(s, i + 2);
                    if (rgb >= 0) {
                        mm.append("<reset>").append(String.format(Locale.ROOT, "<#%06x>", rgb));
                        i += 14;
                        continue;
                    }
                }
                char k = Character.toLowerCase(d);
                int digit = Character.digit(k, 16);
                String tag = digit >= 0 ? "<reset><" + LEGACY_MM[digit] + ">" : switch (k) {
                    case 'k' -> "<obfuscated>";
                    case 'l' -> "<bold>";
                    case 'm' -> "<strikethrough>";
                    case 'n' -> "<underlined>";
                    case 'o' -> "<italic>";
                    case 'r' -> "<reset>";
                    default -> null;
                };
                if (tag != null) {
                    mm.append(tag);
                    i += 2;
                    continue;
                }
            } else if (c == '#' && hex6(s, i + 1) && (i == 0 || "<:/".indexOf(s.charAt(i - 1)) < 0)) {
                mm.append("<reset><#").append(s, i + 1, i + 7).append('>');
                i += 7;
                continue;
            } else if (c == '<' && i + 8 < n && s.charAt(i + 1) == '#' && hex6(s, i + 2) && s.charAt(i + 8) == '>') {
                int close = closingGradient(s, i + 9);
                if (close >= 0) {
                    mm.append("<gradient:#").append(s, i + 2, i + 8).append(":#").append(s, close + 3, close + 9)
                            .append('>').append(toMiniMessage(s.substring(i + 9, close))).append("</gradient>");
                    i = close + 10;
                    continue;
                }
            }
            mm.append(c);
            i++;
        }
        return mm.toString();
    }

    // ------------------------------------------------------------------ dernière couleur (couleur d'équipe)

    /**
     * Dernière couleur écrite dans le texte (code, hexadécimal, balise), {@code null} s'il n'y en a pas ou si la
     * dernière chose écrite est un {@code &r}.
     */
    public static TextColor lastColor(String s) {
        TextColor last = null;
        int n = s.length();
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            if ((c == '&' || c == '§') && i + 1 < n) {
                char d = s.charAt(i + 1);
                if (d == '#' && hex6(s, i + 2)) {
                    last = TextColor.color(Integer.parseInt(s, i + 2, i + 8, 16));
                    i += 7;
                } else if ((d == 'x' || d == 'X') && i + 14 <= n && bungeeHex(s, i + 2) >= 0) {
                    last = TextColor.color(bungeeHex(s, i + 2));
                    i += 13;
                } else {
                    char k = Character.toLowerCase(d);
                    int digit = Character.digit(k, 16);
                    if (digit >= 0) {
                        last = LEGACY[digit];
                        i++;
                    } else if (k == 'r') {
                        last = null;
                        i++;
                    }
                }
            } else if (c == '#' && hex6(s, i + 1)) {
                last = TextColor.color(Integer.parseInt(s, i + 1, i + 7, 16));
                i += 6;
            } else if (c == '<') {
                int close = s.indexOf('>', i + 1);
                if (close < 0) {
                    continue;
                }
                TextColor tag = tagColor(s.substring(i + 1, close));
                if (tag != null) {
                    last = tag;
                    i = close;
                }
            }
        }
        return last;
    }

    /** Couleur d'une balise : {@code #hex}, {@code /#hex} (fin de dégradé), {@code red}, {@code color:x}, {@code gradient:…:x}. */
    private static TextColor tagColor(String tag) {
        String t = tag.toLowerCase(Locale.ROOT);
        if (t.startsWith("/#")) {
            t = t.substring(1);
        } else if (t.startsWith("color:") || t.startsWith("colour:") || t.startsWith("c:")) {
            t = t.substring(t.indexOf(':') + 1);
        } else if (t.startsWith("gradient:")) {
            t = t.substring(t.lastIndexOf(':') + 1);
        }
        if (t.length() == 7 && t.charAt(0) == '#' && hex6(t, 1)) {
            return TextColor.color(Integer.parseInt(t, 1, 7, 16));
        }
        return NamedTextColor.NAMES.value(t);
    }

    /** Couleur d'équipe (16 couleurs du jeu) la plus proche de la dernière couleur du texte ; blanc sans couleur. */
    public static NamedTextColor teamColor(String prefix) {
        TextColor c = lastColor(prefix);
        return c == null ? NamedTextColor.WHITE : NamedTextColor.nearestTo(c);
    }
}
