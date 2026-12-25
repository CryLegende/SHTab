package org.Cry_Legende.sHTab.config;

import org.Cry_Legende.sHTab.engine.Template;

import java.util.Locale;
import java.util.Map;

/**
 * {@code groups.yml} : textes du nom dans la liste et de l'équipe par groupe. Pour chaque texte : le groupe dans le
 * monde du joueur ({@code per-world}), le groupe, {@code _DEFAULT_} dans le monde, {@code _DEFAULT_}.
 */
public final class Groups {

    /** Textes réglables, dans l'ordre de {@link Props}. */
    public enum Prop {
        TABPREFIX("tabprefix"), CUSTOMTABNAME("customtabname"), TABSUFFIX("tabsuffix"), TABRIGHT("tabright"),
        TAGPREFIX("tagprefix"), TAGSUFFIX("tagsuffix");

        public final String key;

        Prop(String key) {
            this.key = key;
        }
    }

    /** Textes d'un groupe, null pour ceux qu'il ne règle pas. */
    public record Props(Template[] values) {
        Template get(Prop p) {
            return values[p.ordinal()];
        }
    }

    public static final String DEFAULT = "_default_";

    private final Props defaults;
    private final Map<String, Props> byGroup;
    private final Map<String, Map<String, Props>> perWorld;

    /**
     * @param byGroup  par groupe (nom en minuscules), sans {@code _DEFAULT_}
     * @param perWorld par monde, puis par groupe (en minuscules) ou {@link #DEFAULT}
     */
    public Groups(Props defaults, Map<String, Props> byGroup, Map<String, Map<String, Props>> perWorld) {
        this.defaults = defaults;
        this.byGroup = byGroup;
        this.perWorld = perWorld;
    }

    /** Le groupe du joueur compte (sinon inutile de le lire). */
    public boolean usesGroup() {
        if (!byGroup.isEmpty()) {
            return true;
        }
        for (Map<String, Props> m : perWorld.values()) {
            for (String g : m.keySet()) {
                if (!g.equals(DEFAULT)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Le monde du joueur compte. */
    public boolean usesWorld() {
        return !perWorld.isEmpty();
    }

    /** Texte réglé pour ce groupe et ce monde (null : aucun). */
    public Template get(Prop prop, String group, String world) {
        String g = group == null ? null : group.toLowerCase(Locale.ROOT);
        Map<String, Props> inWorld = world == null ? null : perWorld.get(world);
        Template t;
        if (inWorld != null && g != null && (t = value(inWorld.get(g), prop)) != null) {
            return t;
        }
        if (g != null && (t = value(byGroup.get(g), prop)) != null) {
            return t;
        }
        if (inWorld != null && (t = value(inWorld.get(DEFAULT), prop)) != null) {
            return t;
        }
        return value(defaults, prop);
    }

    private static Template value(Props p, Prop prop) {
        return p == null ? null : p.get(prop);
    }
}
