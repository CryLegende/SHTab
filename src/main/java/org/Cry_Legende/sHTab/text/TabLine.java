package org.Cry_Legende.sHTab.text;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;

/**
 * Ligne de la liste des joueurs : le nom, puis le texte {@code tabright} de groups.yml collé au bord droit. Le jeu n'aligne
 * rien à droite dans cette liste : la place entre les deux est remplie d'espaces, au pixel près.
 */
public final class TabLine {

    /** Sépare les deux parties dans le texte rendu : un caractère d'usage privé, que personne n'écrit dans un réglage. */
    public static final char RIGHT = '\uF8FF';

    private static final int SPACE = 4;
    private static final int BOLD_SPACE = 5;

    private TabLine() {
    }

    /** @param width largeur de la ligne entière ; une ligne plus longue garde une espace entre les deux parties */
    public static Component parse(String raw, boolean miniMessage, int width) {
        int cut = raw == null ? -1 : raw.indexOf(RIGHT);
        if (cut < 0) {
            return Colors.parse(raw, miniMessage);
        }
        Component left = Colors.parse(raw.substring(0, cut), miniMessage);
        Component right = Colors.parse(raw.substring(cut + 1), miniMessage);
        return Component.empty().append(left)
                .append(gap(Math.round(width - FontWidths.of(left) - FontWidths.of(right)))).append(right);
    }

    /** Des espaces qui font cette largeur, une au moins : 4 pixels chacune, 5 en gras. */
    static Component gap(int pixels) {
        int gap = Math.max(SPACE, pixels);
        int bold = gap % SPACE;
        while (bold * BOLD_SPACE > gap) {
            bold--;
        }
        Component spaces = Component.text(" ".repeat((gap - bold * BOLD_SPACE) / SPACE));
        return bold == 0 ? spaces
                : spaces.append(Component.text(" ".repeat(bold)).decoration(TextDecoration.BOLD, true));
    }
}
