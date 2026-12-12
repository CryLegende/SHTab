package org.Cry_Legende.sHTab;

import org.Cry_Legende.sHTab.Fixtures.FakeSource;
import org.Cry_Legende.sHTab.config.Settings;
import org.Cry_Legende.sHTab.engine.Element;
import org.Cry_Legende.sHTab.engine.Template;
import org.Cry_Legende.sHTab.engine.Values;
import org.junit.jupiter.api.Test;

import static org.Cry_Legende.sHTab.Fixtures.settings;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Cache des valeurs : relecture à l'intervalle seulement, rendu refait seulement si une valeur a changé. */
class RefreshCacheTest {

    private static final String CONFIG = """
            placeholder-refresh-intervals:
              default-refresh-interval: 2000
              '%t_a%': 500
            global-placeholders: ['%t_g%']
            conditions:
              c:
                conditions:
                - '%t_x%=1'
                - '%t_y%=2'
                true: oui
                false: non
            scoreboard:
              enabled: true
              scoreboards:
                t:
                  title: '%t_g%'
                  lines:
                  - 'A=%t_a% B=%t_b%'
                  - '%condition:c%'
                  - '%animation:anim%'
            """;
    private static final String ANIMATIONS = """
            anim:
              change-interval: 400
              texts: [un, deux, trois]
            """;

    private static Settings s() {
        Settings s = Fixtures.settings(CONFIG, "", ANIMATIONS);
        assertTrue(s.warnings.isEmpty(), s.warnings.toString());
        return s;
    }

    private static Template line(Settings s, int i) {
        return s.boards.getFirst().lines().get(i).left();
    }

    /** Un passage : relecture des valeurs échues puis rendu si besoin ; vrai si le texte a changé. */
    private static boolean pass(Values v, Element e, Template t, long now) {
        v.begin(now);
        v.expire(e);
        return v.update(e, t);
    }

    @Test
    void valuesAreReadOnlyAtTheirInterval() {
        Settings s = s();
        FakeSource src = new FakeSource().set("%t_a%", "1").set("%t_b%", "1");
        Values v = new Values(s.registry, s.animationCount, src, 0);
        Element e = new Element();
        assertTrue(pass(v, e, line(s, 0), 0));
        assertEquals("A=1 B=1", e.last());
        assertEquals(500, v.nextDue(e), "prochaine échéance : %t_a% à 500 ms");

        assertFalse(pass(v, e, line(s, 0), 300));
        assertEquals(1, src.reads("%t_a%"));

        assertFalse(pass(v, e, line(s, 0), 600), "%t_a% relu, même valeur : rien à refaire");
        assertEquals(2, src.reads("%t_a%"));
        assertEquals(1, src.reads("%t_b%"));

        src.set("%t_a%", "2");
        assertTrue(pass(v, e, line(s, 0), 1200));
        assertEquals("A=2 B=1", e.last());

        src.set("%t_b%", "9");
        assertFalse(pass(v, e, line(s, 0), 1900), "%t_b% pas encore échu");
        assertTrue(pass(v, e, line(s, 0), 2100));
        assertEquals("A=2 B=9", e.last());
        assertEquals(2, src.reads("%t_b%"));
    }

    @Test
    void lazyAndReadsTheSecondTestOnlyWhenNeeded() {
        Settings s = s();
        FakeSource src = new FakeSource().set("%t_x%", "0").set("%t_y%", "2");
        Values v = new Values(s.registry, s.animationCount, src, 0);
        Element e = new Element();
        pass(v, e, line(s, 1), 0);
        assertEquals("non", e.last());
        assertEquals(0, src.reads("%t_y%"));
        src.set("%t_x%", "1");
        assertTrue(pass(v, e, line(s, 1), 2100));
        assertEquals("oui", e.last());
        assertEquals(1, src.reads("%t_y%"), "branche ouverte : lue sur le moment");
    }

    @Test
    void globalValueReadOncePerInterval() {
        Settings s = s();
        FakeSource one = new FakeSource().set("%t_g%", "42");
        FakeSource two = new FakeSource().set("%t_g%", "43");
        Template title = s.boards.getFirst().title();
        Values v1 = new Values(s.registry, s.animationCount, one, 0);
        Values v2 = new Values(s.registry, s.animationCount, two, 0);
        Element e1 = new Element();
        Element e2 = new Element();
        pass(v1, e1, title, 0);
        pass(v2, e2, title, 100);
        assertEquals("42", e2.last(), "valeur partagée encore fraîche");
        assertEquals(0, two.reads("%t_g%"));
        pass(v2, e2, title, 2100);
        assertEquals("43", e2.last());
        assertEquals(1, two.reads("%t_g%"));
    }

    @Test
    void animationFramesFollowTheClockWithPhase() {
        Settings s = s();
        Values v = new Values(s.registry, s.animationCount, new FakeSource(), 0);
        Element e = new Element();
        pass(v, e, line(s, 2), 0);
        assertEquals("un", e.last());
        assertEquals(400, v.nextDue(e));
        assertFalse(pass(v, e, line(s, 2), 399));
        assertTrue(pass(v, e, line(s, 2), 400));
        assertEquals("deux", e.last());
        assertTrue(pass(v, e, line(s, 2), 1200));
        assertEquals("un", e.last());

        Values shifted = new Values(s.registry, s.animationCount, new FakeSource(), 150);
        Element f = new Element();
        pass(shifted, f, line(s, 2), 0);
        assertEquals(250, shifted.nextDue(f), "décalé de 150 ms : image suivante à 250 ms");
    }

    @Test
    void invalidatedElementForgetsItsDependencies() {
        Settings s = s();
        Values v = new Values(s.registry, s.animationCount, new FakeSource().set("%t_a%", "1").set("%t_b%", "1"), 0);
        Element e = new Element();
        pass(v, e, line(s, 0), 0);
        e.invalidate();
        Settings smaller = settings("""
                scoreboard:
                  enabled: true
                  scoreboards:
                    t:
                      lines: ['%t_c%']
                """);
        Values other = new Values(smaller.registry, smaller.animationCount, new FakeSource().set("%t_c%", "x"), 0);
        other.begin(10);
        other.expire(e);
        assertEquals(Long.MAX_VALUE, other.nextDue(e), "dépendances d'une autre configuration oubliées");
        assertTrue(other.update(e, smaller.boards.getFirst().lines().getFirst().left()));
        assertEquals("x", e.last());
    }

    @Test
    void resetCountsAnIdenticalTextAsChanged() {
        Settings s = s();
        Values v = new Values(s.registry, s.animationCount, new FakeSource().set("%t_a%", "1").set("%t_b%", "1"), 0);
        Element e = new Element();
        pass(v, e, line(s, 0), 0);
        e.invalidate();
        assertFalse(pass(v, e, line(s, 0), 10), "invalidate : même texte, rien de changé");
        e.reset();
        assertTrue(pass(v, e, line(s, 0), 20), "reset : compté comme changé");
    }

    @Test
    void valueReadElsewhereIsOfferedWithReplacements() {
        Settings s = Fixtures.settings("""
                sync-placeholders: ['%t_s%']
                global-placeholders: ['%t_s%', '%t_g%']
                refresh-threads: 9
                placeholder-output-replacements:
                  '%t_s%':
                    'yes': OUI
                scoreboard:
                  enabled: true
                  scoreboards:
                    t:
                      lines: ['%t_s% %t_g%']
                """);
        assertEquals(4, s.refreshThreads, "borné à 4");
        assertEquals(2, s.warnings.size(), s.warnings.toString());
        org.Cry_Legende.sHTab.engine.PlaceholderDef sync = s.registry.find("%t_s%");
        assertTrue(sync.sync);
        assertFalse(sync.global, "lu par joueur sur son fil : jamais partagé");
        assertTrue(s.registry.find("%t_g%").global);

        Values v = new Values(s.registry, s.animationCount, new FakeSource().set("%t_s%", "no").set("%t_g%", "x"), 0);
        Element e = new Element();
        pass(v, e, line(s, 0), 0);
        assertEquals("no x", e.last());
        v.begin(10);
        v.offer(sync, "yes");
        assertTrue(v.dirty(e));
        assertTrue(v.update(e, line(s, 0)));
        assertEquals("OUI x", e.last());
        assertEquals(500, v.nextDue(e), "échéance inchangée (intervalle par défaut, 500 ms)");
    }

    @Test
    void expireAllForcesNewReads() {
        Settings s = s();
        FakeSource src = new FakeSource().set("%t_a%", "1").set("%t_b%", "1");
        Values v = new Values(s.registry, s.animationCount, src, 0);
        Element e = new Element();
        pass(v, e, line(s, 0), 0);
        v.expireAll();
        src.set("%t_b%", "5");
        assertTrue(pass(v, e, line(s, 0), 10));
        assertEquals("A=1 B=5", e.last());
    }
}
