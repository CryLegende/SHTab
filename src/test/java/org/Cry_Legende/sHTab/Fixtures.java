package org.Cry_Legende.sHTab;

import org.Cry_Legende.sHTab.config.Settings;
import org.Cry_Legende.sHTab.config.SettingsLoader;
import org.Cry_Legende.sHTab.config.Yml;
import org.Cry_Legende.sHTab.engine.Element;
import org.Cry_Legende.sHTab.engine.PlaceholderDef;
import org.Cry_Legende.sHTab.engine.Renderer;
import org.Cry_Legende.sHTab.engine.Source;
import org.Cry_Legende.sHTab.engine.Values;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;

/** Outils communs aux tests : valeurs de placeholders choisies à la main, configuration écrite en YAML. */
final class Fixtures {

    private Fixtures() {
    }

    /** Source de valeurs réglable, qui compte ses lectures par placeholder. */
    static final class FakeSource implements Source {
        final Map<String, String> values = new HashMap<>();
        final Map<String, Integer> reads = new HashMap<>();

        FakeSource set(String placeholder, String value) {
            values.put(placeholder, value);
            return this;
        }

        int reads(String placeholder) {
            return reads.getOrDefault(placeholder, 0);
        }

        @Override
        public String resolve(PlaceholderDef def) {
            reads.merge(def.text, 1, Integer::sum);
            return values.get(def.text);
        }
    }

    static Settings settings(String config) {
        return settings(config, "", "");
    }

    static Settings settings(String config, String groups, String animations) {
        try {
            return SettingsLoader.load(Yml.parse("config.yml", config), Yml.parse("groups.yml", groups),
                    Yml.parse("animations.yml", animations));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static Values values(Settings s, Source source) {
        return new Values(s.registry, s.animationCount, source, 0);
    }

    /** Rendu d'un élément neuf au temps {@code now}. */
    static String render(Values v, long now, Renderer r) {
        v.begin(now);
        Element e = new Element();
        v.render(e, r);
        return e.last();
    }
}
