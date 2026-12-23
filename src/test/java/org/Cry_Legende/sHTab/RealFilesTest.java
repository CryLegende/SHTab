package org.Cry_Legende.sHTab;

import org.Cry_Legende.sHTab.Fixtures.FakeSource;
import org.Cry_Legende.sHTab.config.FusionYaml;
import org.Cry_Legende.sHTab.config.Groups;
import org.Cry_Legende.sHTab.config.Settings;
import org.Cry_Legende.sHTab.config.SettingsLoader;
import org.Cry_Legende.sHTab.config.Yml;
import org.Cry_Legende.sHTab.engine.Condition;
import org.Cry_Legende.sHTab.engine.Element;
import org.Cry_Legende.sHTab.engine.Template;
import org.Cry_Legende.sHTab.engine.Values;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Les vrais fichiers d'Opale et du lobby (copie locale des configurations du serveur, hors de ce dépôt) se chargent
 * tels quels, sans un avertissement, et rendent ce qu'ils rendent aujourd'hui.
 */
class RealFilesTest {

    /** Dossier de la copie locale qui tient ces fichiers : SHTab, sinon le dossier dont le config.yml a ces sections. */
    private static Path dir(String server) {
        Path plugins = Path.of(System.getProperty("shtab.configs", "../../SkyHand-Configs"), server, "plugins");
        Path own = plugins.resolve("SHTab");
        if (Files.isRegularFile(own.resolve("config.yml"))) {
            return own;
        }
        try (var dirs = Files.list(plugins)) {
            for (Path d : dirs.toList()) {
                Path config = d.resolve("config.yml");
                if (Files.isRegularFile(config) && Files.isRegularFile(d.resolve("groups.yml"))) {
                    String text = read(config);
                    if (text.contains("\nscoreboard-teams:") && text.startsWith("header-footer:")) {
                        return d;
                    }
                }
            }
        } catch (IOException ignored) {
            // pas de copie locale
        }
        assumeTrue(false, "pas de copie locale des configurations : " + plugins);
        return null;
    }

    private static String read(Path p) {
        try {
            return Files.readString(p, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Settings load(String server) {
        Path d = dir(server);
        return SettingsLoader.load(Yml.parse(read(d.resolve("config.yml"))), Yml.parse(read(d.resolve("groups.yml"))),
                Yml.parse(read(d.resolve("animations.yml"))));
    }

    @Test
    void opaleLoadsWithoutWarning() {
        Settings s = load("opale");
        assertEquals(List.of(), s.warnings);
        assertEquals(37, s.boards.size());
        assertEquals(198, s.splitLines());
        assertEquals(4, s.barList.size());
        assertEquals(1, s.designs.size());
        assertTrue(s.headerFooter && s.tabNames && s.teams && s.bars && s.scoreboard);
        assertTrue(s.invisibleNametags);
        assertFalse(s.collision);
        assertFalse(s.friendlyInvisibles);
        assertEquals(2, s.sorting.size());
    }

    @Test
    void lobbyLoadsWithoutWarning() {
        Settings s = load("lobby");
        assertEquals(List.of(), s.warnings);
        assertEquals(1, s.boards.size());
        assertEquals(0, s.splitLines());
        assertEquals(1, s.barList.size());
    }

    private static FakeSource outsideGames() {
        return new FakeSource()
                .set("%world%", "SuperiorWorld")
                .set("%minijeu_board%", "none").set("%minijeu_game%", "NONE")
                .set("%minijeu_series_game%", "0").set("%minijeu_series_games%", "0")
                .set("%shskyguard_secondchat%", "non").set("%player_world%", "SuperiorWorld")
                .set("%shchristmaspresents_phase%", "avent").set("%shcargaison_actif%", "non")
                .set("%player%", "Cry_Legende").set("%group%", "vipelite")
                .set("%vault-prefix%", "&c&lᴀᴅᴍɪɴ &c").set("%shchatcontrol_couleur%", "&c")
                .set("%luckperms_check_permission_shchatcontrol.staff%", "yes")
                .set("%superior_island_top_level_position%", "2")
                .set("%luckperms_check_permission_tag.topvote%", "no")
                .set("%luckperms_check_permission_tag.nitrobooster%", "no")
                .set("%shminikoth_king%", "Autre").set("%essentials_afk%", "yes")
                .set("%premiumvanish_isvanished%", "No")
                .set("%luckperms_inherits_permission_leaderboard.best%", "no")
                .set("permission:bossbar.staff", "false");
    }

    private static String board(Settings s, Values v) {
        for (Settings.Board b : s.boards) {
            Condition c = b.condition();
            if (c == null || c.test(v)) {
                return b.name();
            }
        }
        return null;
    }

    private static String render(Values v, Template t) {
        Element e = new Element();
        v.render(e, t);
        return e.last();
    }

    @Test
    void opaleBoardChoice() {
        Settings s = load("opale");
        FakeSource src = outsideGames();
        Values v = Fixtures.values(s, src);
        v.begin(0);
        assertEquals("default", board(s, v));
        assertEquals(0, src.reads("%minijeu_series_game%"), "tests suivants d'un ET faux jamais lus");

        src.set("%minijeu_board%", "tntrun").set("%minijeu_series_games%", "3");
        v = Fixtures.values(s, src);
        v.begin(0);
        assertEquals("minijeu-serie-tntrun", board(s, v));

        src.set("%minijeu_board%", "none").set("%player_world%", "Christmas");
        v = Fixtures.values(s, src);
        v.begin(0);
        assertEquals("noel", board(s, v));
    }

    @Test
    void opaleBarsAndTabNameRenderAsToday() {
        Settings s = load("opale");
        Values v = Fixtures.values(s, outsideGames());
        v.begin(0);
        Map<String, Settings.Bar> bars = new java.util.HashMap<>();
        for (Settings.Bar b : s.barList) {
            bars.put(b.name(), b);
        }
        assertFalse(bars.get("cargaison").condition().test(v));
        assertNull(bars.get("voteparty").condition());
        assertTrue(bars.get("sapin").condition().test(v) == false, "avent mais pas au spawn ni à Noël");
        assertFalse(bars.get("tps").condition().test(v));

        Groups g = s.groups;
        StringBuilder name = new StringBuilder();
        name.append(render(v, g.get(Groups.Prop.TABPREFIX, "vipelite", null)));
        name.append(render(v, g.get(Groups.Prop.CUSTOMTABNAME, "vipelite", null)));
        name.append(render(v, g.get(Groups.Prop.TABSUFFIX, "vipelite", null)));
        assertEquals("&c&lᴀᴅᴍɪɴ &c&cCry_Legende &c♦&e♦&7♦ ", name.toString());

        StringBuilder key = new StringBuilder();
        for (Settings.Sorting sort : s.sorting) {
            sort.append(v, key);
        }
        assertEquals("7Cry_Legende", key.toString(), "vipelite : 8e de la liste GROUPS");
    }

    @Test
    void sortingCharacters() {
        Settings s = load("opale");
        assertEquals("0", sortChar(s, "fondateur"));
        assertEquals("1", sortChar(s, "administrateur"));
        assertEquals(";", sortChar(s, "default"));
        assertEquals("<", sortChar(s, "youtube"), "groupe absent de la liste : après tous les autres");
    }

    private static String sortChar(Settings s, String group) {
        Values v = Fixtures.values(s, new FakeSource().set("%group%", group).set("%player%", "x"));
        v.begin(0);
        StringBuilder key = new StringBuilder();
        s.sorting.getFirst().append(v, key);
        return key.toString();
    }

    @Test
    void jarOptionsReachTheServerFileWithoutTouchingIt() throws IOException {
        String jar = Files.readString(Path.of("src/main/resources/config.yml"), StandardCharsets.UTF_8);
        for (String server : List.of("opale", "lobby")) {
            String text = read(dir(server).resolve("config.yml"));
            FusionYaml.Resultat r = FusionYaml.completer(text, jar, List.of(SettingsLoader.CONTENT));
            assertNull(r.erreur, server);
            // la copie locale a déjà la section « versions » une fois le serveur passé à la version qui l'apporte
            assertEquals(text.contains("\nversions:") ? List.of() : List.of("versions"), r.ajouts, server);
            List<String> before = List.of(text.split("\\R", -1));
            List<String> after = List.of(r.texte.split("\\R", -1));
            int i = 0;
            for (String line : after) {
                if (i < before.size() && line.equals(before.get(i))) {
                    i++;
                } else {
                    String t = line.strip();
                    assertTrue(t.isEmpty() || t.startsWith("#") || t.equals("versions:") || t.startsWith("source: ")
                                    || t.startsWith("interval-minutes: ") || t.startsWith("timeout-milliseconds: ")
                                    || t.startsWith("fallback-m"),
                            server + " : ligne ajoutée inattendue « " + line + " »");
                }
            }
            assertEquals(before.size(), i, server + " : toutes les lignes d'origine restent, dans l'ordre");
            assertEquals(count(text, "# >>> minijeu"), count(r.texte, "# >>> minijeu"));
            assertEquals(count(text, "# <<< minijeu"), count(r.texte, "# <<< minijeu"));
            FusionYaml.Resultat again = FusionYaml.completer(r.texte, jar, List.of(SettingsLoader.CONTENT));
            assertTrue(again.ajouts.isEmpty(), server + " : plus rien à ajouter ensuite");
        }
    }

    private static int count(String s, String what) {
        int n = 0;
        for (int i = s.indexOf(what); i >= 0; i = s.indexOf(what, i + 1)) {
            n++;
        }
        return n;
    }
}
