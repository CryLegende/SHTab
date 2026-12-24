package org.Cry_Legende.sHTab;

import org.Cry_Legende.sHTab.config.Settings;
import org.Cry_Legende.sHTab.config.SettingsLoader;
import org.Cry_Legende.sHTab.config.Yml;
import org.Cry_Legende.socle.FusionYaml;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Les fichiers du jar se chargent sans un avertissement. Ceux d'un vrai serveur aussi, sur demande :
 * {@code -Dshtab.configs=<dossier>}, où {@code <dossier>/<serveur>/plugins/SHTab} tient ses fichiers.
 */
class RealFilesTest {

    private static final Path JAR = Path.of("src/main/resources");

    private static Path dir(String server) {
        return Path.of(System.getProperty("shtab.configs"), server, "plugins", "SHTab");
    }

    private static Settings load(Path dir) throws IOException {
        return SettingsLoader.load(Yml.parse("config.yml", Files.readString(dir.resolve("config.yml"))),
                Yml.parse("groups.yml", Files.readString(dir.resolve("groups.yml"))),
                Yml.parse("animations.yml", Files.readString(dir.resolve("animations.yml"))));
    }

    @Test
    void jarFilesLoadWithoutWarning() throws IOException {
        Settings s = load(JAR);
        assertEquals(List.of(), s.warnings);
        assertEquals(1, s.designs.size());
        assertEquals(1, s.boards.size());
        assertEquals(1, s.barList.size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"opale", "lobby"})
    @EnabledIfSystemProperty(named = "shtab.configs", matches = ".+")
    void serverFilesLoadWithoutWarning(String server) throws IOException {
        Settings s = load(dir(server));
        assertEquals("", String.join("\n", s.warnings));
        assertFalse(s.boards.isEmpty() || s.designs.isEmpty() || s.barList.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"opale", "lobby"})
    @EnabledIfSystemProperty(named = "shtab.configs", matches = ".+")
    void jarOptionsReachTheServerFileWithoutTouchingIt(String server) throws IOException {
        String jar = Files.readString(JAR.resolve("config.yml"));
        String text = Files.readString(dir(server).resolve("config.yml"));
        FusionYaml.Resultat r = FusionYaml.completer(text, jar, List.of(SettingsLoader.CONTENT));
        assertNull(r.erreur);
        List<String> before = List.of(text.split("\\R", -1));
        int i = 0;
        for (String line : r.texte.split("\\R", -1)) {
            if (i < before.size() && line.equals(before.get(i))) {
                i++;
            }
        }
        assertEquals(before.size(), i, "toutes les lignes d'origine restent, dans l'ordre");
        assertTrue(FusionYaml.completer(r.texte, jar, List.of(SettingsLoader.CONTENT)).ajouts.isEmpty(), "plus rien à ajouter ensuite");
    }
}
