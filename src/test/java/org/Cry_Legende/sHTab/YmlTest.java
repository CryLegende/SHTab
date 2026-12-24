package org.Cry_Legende.sHTab;

import org.Cry_Legende.sHTab.config.Yml;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class YmlTest {

    /** Un émoji tient deux caractères : SnakeYAML, qui lit par tranches de 1024, ne doit jamais en recevoir la moitié. */
    @Test
    void emojiAuCaractere1024() throws IOException {
        String debut = "titre: \"";
        String texte = debut + "x".repeat(1023 - debut.length()) + "\uD83D\uDD25\"\nsuite: 2\n";
        Map<String, Object> m = Yml.parse("config.yml", texte);
        assertEquals("\uD83D\uDD25", Yml.string(m, "titre", "").substring(1023 - debut.length()));
        assertEquals(2, m.get("suite"));
    }

    /** Les clés à points et les clés true/false restent telles quelles, à toute profondeur. */
    @Test
    void clesGardeesTellesQuelles() throws IOException {
        Map<String, Object> m = Yml.parse("config.yml", """
                remplacements:
                  '%perm_tag.vote%':
                    true: oui
                    false: ''
                """);
        Map<String, Object> r = Yml.section(Yml.section(m, "remplacements"), "%perm_tag.vote%");
        assertEquals("oui", Yml.string(r, "true", null));
        assertEquals("", Yml.string(r, "false", null));
    }

    @Test
    void erreurAvecSaLigne() {
        IOException e = assertThrows(IOException.class, () -> Yml.parse("groups.yml", "a:\n  tabprefix: 'x\nb: 1\n"));
        assertEquals("groups.yml, ligne 2 : un guillemet ouvert et jamais refermé", e.getMessage());
    }
}
