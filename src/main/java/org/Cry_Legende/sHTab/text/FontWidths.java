package org.Cry_Legende.sHTab.text;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextDecoration;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Largeur d'un texte dans la police du jeu, en pixels d'interface (espace entre les lettres compris). La table
 * {@code font-widths.txt} est tirée des fichiers de police du client.
 */
public final class FontWidths {

    /** Avance de chaque caractère ; négative pour un caractère d'Unifont, que le gras élargit d'un demi-pixel au lieu d'un. */
    private static final byte[] ADVANCE = read();
    private static final int SPACE = 4;
    /** Caractère absent de la table : les écritures larges (chinois, japonais) font presque toutes 9 pixels. */
    private static final int UNKNOWN = 9;

    private FontWidths() {
    }

    public static float of(Component text) {
        return of(text, false);
    }

    private static float of(Component text, boolean inheritedBold) {
        TextDecoration.State state = text.decoration(TextDecoration.BOLD);
        boolean bold = state == TextDecoration.State.NOT_SET ? inheritedBold : state == TextDecoration.State.TRUE;
        float width = 0;
        if (text instanceof TextComponent t) {
            String content = t.content();
            for (int i = 0; i < content.length(); i += Character.charCount(content.codePointAt(i))) {
                width += advance(content.codePointAt(i), bold);
            }
        }
        for (Component child : text.children()) {
            width += of(child, bold);
        }
        return width;
    }

    private static float advance(int c, boolean bold) {
        if (c == ' ') {
            return bold ? SPACE + 1 : SPACE;
        }
        int advance = c < ADVANCE.length ? ADVANCE[c] : 0;
        if (advance > 0) {
            return bold ? advance + 1 : advance;
        }
        return (advance == 0 ? UNKNOWN : -advance) + (bold ? 0.5f : 0);
    }

    /** Une ligne par suite de caractères de même largeur : « 41-48 6 », « 2605 8u » (u : Unifont). */
    private static byte[] read() {
        byte[] table = new byte[0x10000];
        try (InputStream in = FontWidths.class.getResourceAsStream("/font-widths.txt")) {
            if (in == null) {
                return table;
            }
            BufferedReader lines = new BufferedReader(new InputStreamReader(in, StandardCharsets.US_ASCII));
            for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                int space = line.indexOf(' ');
                int dash = line.indexOf('-');
                int from = Integer.parseInt(line.substring(0, dash < 0 ? space : dash), 16);
                int to = dash < 0 ? from : Integer.parseInt(line.substring(dash + 1, space), 16);
                boolean unifont = line.endsWith("u");
                int advance = Integer.parseInt(line.substring(space + 1, line.length() - (unifont ? 1 : 0)));
                for (int c = from; c <= to; c++) {
                    table[c] = (byte) (unifont ? -advance : advance);
                }
            }
            return table;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
