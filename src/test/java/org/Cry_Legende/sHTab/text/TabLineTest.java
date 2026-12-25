package org.Cry_Legende.sHTab.text;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Texte collé au bord droit de la liste des joueurs. Les largeurs attendues sont mesurées sur les polices du client. */
class TabLineTest {

    private static float width(String raw) {
        return FontWidths.of(Colors.parse(raw, true));
    }

    @Test
    void widthsAreThoseOfTheGameFont() {
        assertEquals(87, width("Galactique_Fyrox"));
        assertEquals(74, width("&#AAAAAA[&#D08CFFEnder&#FFFFFFDragon&#AAAAAA]"));
        assertEquals(6, width("&e♦"));
        assertEquals(4, width(" "));
        assertEquals(5, width("&l "));
    }

    @Test
    void theRightTextEndsAtTheAskedWidth() {
        String[] lefts = {"&a&lᴇʟɪᴛᴇ &a&aGodef ", "&#D4D4D4ᴊᴏᴜᴇᴜʀ &#D4D4D4&#d4d4d4Ali &7♦", "&4&lꜰᴏɴᴅᴀ &c&cCry_Legende &c♦&e♦&5♦"};
        String[] rights = {"&#FFD36B★ &#FFF3C4&lV&#FFE8A6&leillée", "&#A7B0B8⛏ &#C3F58ASpéléo", "&#8EE3F5♫ &#FFD166Summer&#4CC9F0&lHits&#8EE3F5 ♫"};
        for (String left : lefts) {
            for (String right : rights) {
                if (width(left) + width(right) > 189) {
                    continue;
                }
                float total = FontWidths.of(TabLine.parse(left + TabLine.RIGHT + right, true, 193));
                assertTrue(Math.abs(total - 193) <= 0.5f, left + " / " + right + " : " + total);
            }
        }
    }

    @Test
    void aLineTooLongKeepsOneSpace() {
        Component line = TabLine.parse("&aGalactique_Fyrox" + TabLine.RIGHT + "&d[EnderDragon]", true, 100);
        assertEquals("Galactique_Fyrox [EnderDragon]", PlainTextComponentSerializer.plainText().serialize(line));
    }

    @Test
    void aLineWithoutRightTextIsLeftAsItWas() {
        assertSame(Colors.parse("&aGodef", true), TabLine.parse("&aGodef", true, 193));
    }

    @Test
    void anyGapIsMadeOfWholeSpaces() {
        for (int pixels = 0; pixels < 200; pixels++) {
            float width = FontWidths.of(TabLine.gap(pixels));
            assertTrue(Math.abs(width - Math.max(4, pixels)) <= 2, pixels + " : " + width);
            if (pixels >= 12) {
                assertEquals(pixels, width);
            }
        }
    }
}
