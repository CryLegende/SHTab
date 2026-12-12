package org.Cry_Legende.sHTab;

import org.Cry_Legende.sHTab.engine.Replacements;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ReplacementsTest {

    private static Replacements of(String... pairs) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            m.put(pairs[i], pairs[i + 1]);
        }
        return Replacements.of(m);
    }

    @Test
    void trueKeyAlsoMatchesYes() {
        Replacements r = of("true", "&7♦", "false", "");
        assertEquals("&7♦", r.apply("true"));
        assertEquals("&7♦", r.apply("yes"));
        assertEquals("&7♦", r.apply("Yes"));
        assertEquals("", r.apply("no"));
        assertEquals("", r.apply("No"));
        assertEquals("", r.apply("false"));
        assertEquals("peut-être", r.apply("peut-être"), "valeur inconnue : rendue telle quelle");
    }

    @Test
    void explicitKeysWinOverTheQuirk() {
        Replacements r = of("true", "A", "yes", "B");
        assertEquals("A", r.apply("true"));
        assertEquals("B", r.apply("yes"));
        assertEquals("A", r.apply("Yes"));
    }

    @Test
    void yesKeyDoesNotMatchTrue() {
        Replacements r = of("Yes", "&f[&6V&f]", "No", "");
        assertEquals("&f[&6V&f]", r.apply("Yes"));
        assertEquals("true", r.apply("true"));
    }

    @Test
    void rangesValueAndElse() {
        Replacements r = of("0-10", "bas", "11~20", "moyen", "-5--1", "négatif", "else", "haut (%value%)");
        assertEquals("bas", r.apply("5"));
        assertEquals("bas", r.apply("10"));
        assertEquals("moyen", r.apply("15.5"));
        assertEquals("haut (25)", r.apply("25"));
        assertEquals("haut (abc)", r.apply("abc"));
    }

    @Test
    void valuePlaceholderInOutput() {
        assertEquals("[x]", of("x", "[%value%]").apply("x"));
    }

    @Test
    void emptyMeansNone() {
        assertNull(Replacements.of(Map.of()));
    }
}
