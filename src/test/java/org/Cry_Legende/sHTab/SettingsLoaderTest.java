package org.Cry_Legende.sHTab;

import org.Cry_Legende.sHTab.config.Settings;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.Cry_Legende.sHTab.Fixtures.settings;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Ce qui ne peut pas marcher comme c'est écrit est dit au chargement. */
class SettingsLoaderTest {

    @Test
    void misspelledConditionIsReported() {
        Settings s = settings("""
                scoreboard:
                  enabled: true
                  scoreboards:
                    staff:
                      title: Staff
                      display-conditions: permission:staff.voir
                      lines:
                      - a
                """);
        assertNull(s.boards.getFirst().condition(), "affiché chez tout le monde");
        assertEquals(List.of("config.yml scoreboard.scoreboards.staff.display-conditions : option inconnue (title, lines, display-condition)"),
                s.warnings);
    }

    @Test
    void unknownOptionsOfEveryKindAreReported() {
        Settings s = settings("""
                header-footer:
                  designs:
                    d:
                      heder:
                      - a
                    e: texte
                conditions:
                  c:
                    condition:
                    - permission:x
                    conditions:
                    - permission:x
                bossbar:
                  bars:
                    b:
                      text: x
                      colour: RED
                """, """
                admin:
                  tabprefixe: x
                per-world:
                  lobby:
                    admin:
                      belowname: x
                """, """
                a:
                  interval: 5
                  change-interval: 5
                  texts:
                  - x
                """);
        assertEquals(List.of(
                "animations.yml a.interval : option inconnue (change-interval, texts)",
                "config.yml conditions.c.condition : option inconnue (conditions, type, true, false)",
                "config.yml header-footer.designs.d.heder : option inconnue (display-condition, header, footer)",
                "config.yml header-footer.designs.e : pas une section (display-condition, header, footer)",
                "groups.yml admin.tabprefixe : option inconnue (tabprefix, customtabname, tabsuffix, tabright, tagprefix, tagsuffix)",
                "groups.yml per-world.lobby.admin.belowname : option inconnue (tabprefix, customtabname, tabsuffix, tabright, tagprefix, tagsuffix)",
                "config.yml bossbar.bars.b.colour : option inconnue (style, color, progress, text, display-condition, announcement-bar)"),
                s.warnings);
    }

    @Test
    void linesTheGameNeverShowsAreReported() {
        String board = """
                scoreboard:
                  scoreboards:
                    t:
                      lines:
                """;
        assertEquals(List.of(), settings(board + "      - x\n".repeat(15)).warnings);
        assertEquals(List.of("config.yml scoreboard.scoreboards.t.lines : 16 lignes, le jeu ne montre que les 15 premières"),
                settings(board + "      - x\n".repeat(16)).warnings);
    }

    @Test
    void animatedFooterIsReported() {
        Settings s = settings("""
                header-footer:
                  designs:
                    d:
                      header:
                      - fixe
                      footer:
                      - '%animation:a%'
                """, "", """
                a:
                  change-interval: 50
                  texts:
                  - x
                  - y
                """);
        assertEquals(1, s.warnings.size(), s.warnings.toString());
        assertEquals("config.yml header-footer.designs.d.footer", s.warnings.getFirst().split(" : ")[0]);
    }
}
