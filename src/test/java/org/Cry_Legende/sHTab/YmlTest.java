package org.Cry_Legende.sHTab;

import org.Cry_Legende.sHTab.config.Yml;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class YmlTest {

    /** Un émoji tient deux caractères : SnakeYAML, qui lit par tranches de 1024, ne doit jamais en recevoir la moitié. */
    @Test
    void emojiAuCaractere1024() {
        String debut = "titre: \"";
        String texte = debut + "x".repeat(1023 - debut.length()) + "\uD83D\uDD25\"\nsuite: 2\n";
        Map<String, Object> m = Yml.parse(texte);
        assertEquals("\uD83D\uDD25", Yml.string(m, "titre", "").substring(1023 - debut.length()));
        assertEquals(2, m.get("suite"));
    }
}
