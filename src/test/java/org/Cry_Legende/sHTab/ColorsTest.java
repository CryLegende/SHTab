package org.Cry_Legende.sHTab;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.Cry_Legende.sHTab.text.Colors;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColorsTest {

    /** Un caractère visible et son style effectif (styles des parents compris). */
    record Glyph(String ch, TextColor color, boolean bold) {
    }

    private static List<Glyph> glyphs(Component c) {
        List<Glyph> out = new ArrayList<>();
        walk(c, Style.empty(), out);
        return out;
    }

    private static void walk(Component c, Style parent, List<Glyph> out) {
        Style s = c.style().merge(parent, Style.Merge.Strategy.IF_ABSENT_ON_TARGET);
        if (c instanceof TextComponent t) {
            String content = t.content();
            for (int i = 0; i < content.length(); ) {
                int cp = content.codePointAt(i);
                out.add(new Glyph(new String(Character.toChars(cp)), s.color(),
                        s.decoration(TextDecoration.BOLD) == TextDecoration.State.TRUE));
                i += Character.charCount(cp);
            }
        }
        for (Component child : c.children()) {
            walk(child, s, out);
        }
    }

    private static String plain(Component c) {
        return PlainTextComponentSerializer.plainText().serialize(c);
    }

    @Test
    void legacyColorResetsStyles() {
        List<Glyph> g = glyphs(Colors.parse("&c&lA&eB", false));
        assertEquals(2, g.size());
        assertEquals(NamedTextColor.RED, g.get(0).color());
        assertTrue(g.get(0).bold());
        assertEquals(NamedTextColor.YELLOW, g.get(1).color());
        assertFalse(g.get(1).bold(), "une couleur annule le gras, comme dans le jeu");
    }

    @Test
    void ampersandHexAndBareHex() {
        List<Glyph> g = glyphs(Colors.parse("&#F48854&lS&7- #FDFA8C26.3", false));
        assertEquals("S- 26.3", plain(Colors.parse("&#F48854&lS&7- #FDFA8C26.3", false)));
        assertEquals(TextColor.color(0xF48854), g.get(0).color());
        assertTrue(g.get(0).bold());
        assertEquals(NamedTextColor.GRAY, g.get(1).color());
        assertEquals(TextColor.color(0xFDFA8C), g.get(3).color(), "#RRGGBB nu colore la suite");
    }

    @Test
    void bungeeHex() {
        List<Glyph> g = glyphs(Colors.parse("&x&1&2&3&4&5&6Z", false));
        assertEquals(TextColor.color(0x123456), g.getFirst().color());
    }

    @Test
    void houseGradientKeepsInnerStyles() {
        List<Glyph> g = glyphs(Colors.parse("<#ffffff>&lAB</#29F6FF> &7|", false));
        assertEquals("AB |", plain(Colors.parse("<#ffffff>&lAB</#29F6FF> &7|", false)));
        assertEquals(TextColor.color(0xFFFFFF), g.get(0).color());
        assertEquals(TextColor.color(0x29F6FF), g.get(1).color());
        assertTrue(g.get(0).bold() && g.get(1).bold());
        assertEquals(NamedTextColor.GRAY, g.get(3).color());
    }

    @Test
    void gradientSpreadsOverEveryCharacter() {
        List<Glyph> g = glyphs(Colors.parse("<#000000>abc</#FFFFFF>", false));
        assertEquals(TextColor.color(0x000000), g.get(0).color());
        assertEquals(TextColor.color(0xFFFFFF), g.get(2).color());
        int mid = g.get(1).color().red();
        assertTrue(mid > 100 && mid < 155, "milieu du dégradé : " + mid);
    }

    @Test
    void openingTagWithoutClosingIsAColor() {
        List<Glyph> g = glyphs(Colors.parse("&8• <#a4907c>#12", false));
        assertEquals("• #12", plain(Colors.parse("&8• <#a4907c>#12", false)));
        assertEquals(TextColor.color(0xA4907C), g.get(2).color());
    }

    @Test
    void sameColorGradient() {
        List<Glyph> g = glyphs(Colors.parse("<#7B3F00>♦</#7B3F00>", false));
        assertEquals(1, g.size());
        assertEquals(TextColor.color(0x7B3F00), g.getFirst().color());
    }

    @Test
    void miniMessageTagsWhenEnabled() {
        Component c = Colors.parse("&7Rang <bold>admin</bold> <gradient:#00B7FF:#04F37C>SkyHand</gradient>", true);
        assertEquals("Rang admin SkyHand", plain(c));
        List<Glyph> g = glyphs(c);
        assertTrue(g.get(5).bold(), "balise MiniMessage <bold>");
        assertEquals(NamedTextColor.GRAY, g.getFirst().color());
        assertEquals(TextColor.color(0x00B7FF), g.get(11).color());
    }

    @Test
    void miniMessageIgnoredWhenDisabled() {
        assertEquals("<bold>x</bold>", plain(Colors.parse("<bold>x</bold>", false)));
    }

    @Test
    void literalAngleBracketAndPercentStay() {
        assertEquals("<3 100% sûr", plain(Colors.parse("<3 100% sûr", true)));
    }

    @Test
    void smallCapsUntouched() {
        assertEquals("ᴊᴏᴜᴇᴜʀ", plain(Colors.parse("&#D4D4D4ᴊᴏᴜᴇᴜʀ", true)));
    }

    @Test
    void lastColorOfPrefix() {
        assertEquals(NamedTextColor.RED, Colors.lastColor("&c&lᴀᴅᴍɪɴ &c"));
        assertEquals(TextColor.color(0xD4D4D4), Colors.lastColor("&#D4D4D4ᴊᴏᴜᴇᴜʀ &#D4D4D4"));
        assertEquals(NamedTextColor.GRAY, Colors.teamColor("&#D4D4D4ᴊᴏᴜᴇᴜʀ &#D4D4D4"));
        assertEquals(TextColor.color(0x29F6FF), Colors.lastColor("<#ffffff>&lSky</#29F6FF>"));
        assertNull(Colors.lastColor("&cRouge&r"));
        assertNull(Colors.lastColor("sans couleur"));
        assertEquals(NamedTextColor.WHITE, Colors.teamColor(""));
    }
}
