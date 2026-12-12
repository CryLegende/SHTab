package org.Cry_Legende.sHTab;

import org.Cry_Legende.sHTab.Fixtures.FakeSource;
import org.Cry_Legende.sHTab.config.Settings;
import org.Cry_Legende.sHTab.engine.Condition;
import org.Cry_Legende.sHTab.engine.Values;
import org.junit.jupiter.api.Test;

import static org.Cry_Legende.sHTab.Fixtures.render;
import static org.Cry_Legende.sHTab.Fixtures.settings;
import static org.Cry_Legende.sHTab.Fixtures.values;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConditionTest {

    /** Une barre par test : sa display-condition est la condition à éprouver. */
    private static Settings bar(String condition, String extra) {
        return settings("""
                bossbar:
                  enabled: true
                  bars:
                    b:
                      text: x
                      display-condition: '%s'
                %s
                """.formatted(condition.replace("'", "''"), extra));
    }

    private static boolean test(String condition, FakeSource source) {
        Settings s = bar(condition, "");
        Values v = values(s, source);
        v.begin(0);
        return s.barList.getFirst().condition().test(v);
    }

    @Test
    void numericOperators() {
        FakeSource src = new FakeSource().set("%t_a%", "5");
        assertTrue(test("%t_a%>=5", src));
        assertFalse(test("%t_a%>5", src));
        assertTrue(test("%t_a%<=5", src));
        assertTrue(test("%t_a%<6", src));
        assertTrue(test("%t_a%>4.5", src));
        assertTrue(test("%t_a%>=1,000", new FakeSource().set("%t_a%", "1 000")), "espaces et virgules de milliers ignorés");
        assertFalse(test("%t_a%>0", new FakeSource().set("%t_a%", "abc")), "pas un nombre : vaut 0");
        assertTrue(test("%t_a%>=20261219", new FakeSource().set("%t_a%", "20261224")));
    }

    @Test
    void textOperators() {
        FakeSource src = new FakeSource().set("%t_w%", "Christmas").set("%t_k%", "Cry").set("%player%", "Cry");
        assertTrue(test("%t_w%=Christmas", src));
        assertFalse(test("%t_w%=christmas", src), "égalité sensible à la casse");
        assertTrue(test("%t_w%!=disabledworld", src));
        assertTrue(test("%t_w%<-stm", src));
        assertTrue(test("%t_w%|-Chr", src));
        assertTrue(test("%t_w%-|mas", src));
        assertTrue(test("%t_k%=%player%", src), "placeholder des deux côtés");
    }

    @Test
    void permissionTest() {
        FakeSource src = new FakeSource().set("permission:bossbar.staff", "true");
        assertTrue(test("permission:bossbar.staff", src));
        assertFalse(test("permission:bossbar.staff", new FakeSource().set("permission:bossbar.staff", "false")));
    }

    @Test
    void semicolonIsAndAndStopsAtFirstFalse() {
        FakeSource src = new FakeSource().set("%t_board%", "none").set("%t_game%", "1");
        assertFalse(test("%t_board%=series;%t_game%=1", src));
        assertEquals(0, src.reads("%t_game%"), "le second test n'est pas lu quand le premier est faux");
        src.set("%t_board%", "series");
        assertTrue(test("%t_board%=series;%t_game%=1", src));
    }

    @Test
    void namedConditionsWithTypeAndTexts() {
        Settings s = settings("""
                conditions:
                  noel-lieu:
                    conditions:
                    - '%player_world%=spawn'
                    - '%player_world%=Christmas'
                    type: OR
                    true: 'yes'
                    false: 'no'
                  islandtop:
                    conditions:
                    - '%t_top%=1'
                    - '%t_top%=2'
                    type: OR
                    true: '&e♦'
                    false: '%t_best%'
                  koth:
                    conditions:
                    - '%t_king%=%player%'
                    true: 'yes'
                    false: 'no'
                placeholder-output-replacements:
                  '%t_best%':
                    'yes': '&e♦'
                    'no': ''
                  '%condition:koth%':
                    'true': '<#7B3F00>♦</#7B3F00>'
                    'false': ''
                bossbar:
                  enabled: true
                  bars:
                    b:
                      text: '[%condition:islandtop%][%condition:koth%]'
                      display-condition: '%condition:noel-lieu%=yes'
                """);
        assertTrue(s.warnings.isEmpty(), s.warnings.toString());
        FakeSource src = new FakeSource().set("%player_world%", "Christmas").set("%t_top%", "7").set("%t_best%", "yes")
                .set("%t_king%", "Cry").set("%player%", "Cry");
        Values v = values(s, src);
        Settings.Bar bar = s.barList.getFirst();
        v.begin(0);
        assertTrue(bar.condition().test(v));
        assertEquals("[&e♦][<#7B3F00>♦</#7B3F00>]", render(v, 0, bar.text()),
                "remplacement dans le texte « faux » ; condition qui rend yes trouvée par la clé true");
        Condition named = s.barList.getFirst().condition();
        assertEquals(1, named.testCount());
    }

    @Test
    void displayConditionMayNameACondition() {
        Settings s = settings("""
                conditions:
                  staff:
                    conditions:
                    - permission:x.y
                bossbar:
                  enabled: true
                  bars:
                    b:
                      text: x
                      display-condition: staff
                """);
        Values v = values(s, new FakeSource().set("permission:x.y", "true"));
        v.begin(0);
        assertTrue(s.barList.getFirst().condition().test(v));
    }

    @Test
    void loopsAndUnknownsAreReported() {
        Settings s = settings("""
                conditions:
                  a:
                    conditions:
                    - '%condition:a%=x'
                bossbar:
                  enabled: true
                  bars:
                    b:
                      text: '%condition:inconnue% %animation:inconnue%'
                      display-condition: 'sans operateur'
                """);
        assertEquals(4, s.warnings.size(), s.warnings.toString());
    }
}
