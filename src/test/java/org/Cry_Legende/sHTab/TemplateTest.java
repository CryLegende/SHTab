package org.Cry_Legende.sHTab;

import org.Cry_Legende.sHTab.Fixtures.FakeSource;
import org.Cry_Legende.sHTab.config.Settings;
import org.Cry_Legende.sHTab.engine.Condition;
import org.Cry_Legende.sHTab.engine.Values;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.Cry_Legende.sHTab.Fixtures.render;
import static org.Cry_Legende.sHTab.Fixtures.settings;
import static org.Cry_Legende.sHTab.Fixtures.values;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Découpage des textes, lignes « gauche||droite », choix du tableau. */
class TemplateTest {

    private static Settings board(String lines) {
        return settings("""
                scoreboard:
                  enabled: true
                  scoreboards:
                    t:
                      title: titre
                      lines:
                %s
                """.formatted(lines));
    }

    @Test
    void valueIsNeverReadAsPlaceholder() {
        Settings s = board("      - 'x %t_a% y'");
        FakeSource src = new FakeSource().set("%t_a%", "%t_b% et 50%");
        Values v = values(s, src);
        assertEquals("x %t_b% et 50% y", render(v, 0, s.boards.getFirst().lines().getFirst().left()));
        assertEquals(0, src.reads("%t_b%"));
    }

    @Test
    void lonePercentStaysText() {
        Settings s = board("      - '100% sûr %player%'");
        Values v = values(s, new FakeSource().set("%player%", "Cry"));
        assertEquals("100% sûr Cry", render(v, 0, s.boards.getFirst().lines().getFirst().left()));
    }

    @Test
    void unknownInternalStaysText() {
        Settings s = board("      - '%ping% ms'");
        Values v = values(s, new FakeSource());
        assertEquals("%ping% ms", render(v, 0, s.boards.getFirst().lines().getFirst().left()));
    }

    @Test
    void unresolvedPlaceholderShowsItsText() {
        Settings s = board("      - '%inconnu_x%'");
        Values v = values(s, new FakeSource());
        assertEquals("%inconnu_x%", render(v, 0, s.boards.getFirst().lines().getFirst().left()));
    }

    @Test
    void splitLines() {
        Settings s = board(String.join("\n",
                "      - ' &7Joueurs||&f%minijeu_players% '",
                "      - '&r'",
                "      - ' %condition:c%||%condition:c% '"));
        List<Settings.Line> lines = s.boards.getFirst().lines();
        Values v = values(s, new FakeSource().set("%minijeu_players%", "12"));
        assertEquals(" &7Joueurs", render(v, 0, lines.get(0).left()));
        assertEquals("&f12 ", render(v, 0, lines.get(0).right()));
        assertNull(lines.get(1).right());
        assertNotNull(lines.get(2).right(), "une ligne qui cite une condition inconnue reste une ligne ||");
        assertEquals(2, s.warnings.size(), s.warnings.toString());
    }

    @Test
    void firstBoardWhoseConditionHolds() {
        Settings s = settings("""
                scoreboard:
                  enabled: true
                  scoreboards:
                    jeu:
                      display-condition: '%t_board%=tntrun'
                      lines: [a]
                    noel:
                      display-condition: '%player_world%=Christmas'
                      lines: [b]
                    default:
                      lines: [c]
                """);
        FakeSource src = new FakeSource().set("%t_board%", "none").set("%player_world%", "Christmas");
        assertEquals("noel", chosen(s, src));
        src.set("%t_board%", "tntrun");
        assertEquals("jeu", chosen(s, src));
        src.set("%t_board%", "none").set("%player_world%", "world");
        assertEquals("default", chosen(s, src));
    }

    private static String chosen(Settings s, FakeSource src) {
        Values v = values(s, src);
        v.begin(0);
        for (Settings.Board b : s.boards) {
            Condition c = b.condition();
            if (c == null || c.test(v)) {
                return b.name();
            }
        }
        return null;
    }

    @Test
    void headerLinesJoinedWithNewLines() {
        Settings s = settings("""
                header-footer:
                  enabled: true
                  designs:
                    d:
                      header: [a, '%player%']
                      footer: []
                """);
        Values v = values(s, new FakeSource().set("%player%", "Cry"));
        assertEquals("a\nCry", render(v, 0, s.designs.getFirst().header()));
        assertTrue(s.designs.getFirst().footer().literal().isEmpty());
    }
}
