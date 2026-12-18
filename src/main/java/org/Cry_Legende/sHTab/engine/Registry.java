package org.Cry_Legende.sHTab.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Tous les placeholders d'une configuration, numérotés : chaque joueur garde ses valeurs dans des tableaux indexés par
 * ce numéro. Construit au chargement, figé ensuite ({@link #freeze()}).
 */
public final class Registry {

    /** Valeur partagée d'un placeholder global : évaluée une fois par intervalle, quel que soit le joueur. */
    public static final class GlobalSlot {
        volatile String value;
        volatile long nextAt;
    }

    private final long defaultInterval;
    private final long permissionInterval;
    private final Map<String, Long> intervals;
    private final Set<String> globals;
    private final Set<String> syncs;
    private final Map<String, Replacements> replacements;
    private final List<PlaceholderDef> defs = new ArrayList<>();
    private final Map<String, PlaceholderDef> byText = new HashMap<>();
    private GlobalSlot[] slots;

    /**
     * @param intervals    intervalle (ms) par texte de placeholder ({@code %x%})
     * @param globals      textes des placeholders qui valent la même chose pour tous
     * @param syncs        textes des placeholders à lire sur le fil du joueur (jamais partagés entre joueurs)
     * @param replacements remplacements de sortie par texte de placeholder
     */
    public Registry(long defaultInterval, long permissionInterval, Map<String, Long> intervals, Set<String> globals,
                    Set<String> syncs, Map<String, Replacements> replacements) {
        this.defaultInterval = Math.max(50, defaultInterval);
        this.permissionInterval = Math.max(50, permissionInterval);
        this.intervals = intervals;
        this.globals = globals;
        this.syncs = syncs;
        this.replacements = replacements;
    }

    /** Placeholder déjà connu de ce texte, ou null. */
    public PlaceholderDef find(String text) {
        return byText.get(text);
    }

    /** Placeholder {@code %x%} (interne ou PlaceholderAPI) ; null si ce texte n'en est pas un. */
    public PlaceholderDef placeholder(String text) {
        PlaceholderDef d = byText.get(text);
        if (d != null) {
            return d;
        }
        String inner = text.substring(1, text.length() - 1);
        PlaceholderDef.Kind kind = switch (inner) {
            case "player" -> PlaceholderDef.Kind.PLAYER;
            case "world" -> PlaceholderDef.Kind.WORLD;
            case "health" -> PlaceholderDef.Kind.HEALTH;
            case "online" -> PlaceholderDef.Kind.ONLINE;
            case "vault-prefix" -> PlaceholderDef.Kind.VAULT_PREFIX;
            case "group" -> PlaceholderDef.Kind.GROUP;
            case "versions-min" -> PlaceholderDef.Kind.VERSIONS_MIN;
            case "versions-max" -> PlaceholderDef.Kind.VERSIONS_MAX;
            case "versions-min-short" -> PlaceholderDef.Kind.VERSIONS_MIN_SHORT;
            case "versions-max-short" -> PlaceholderDef.Kind.VERSIONS_MAX_SHORT;
            default -> inner.indexOf('_') > 0 ? PlaceholderDef.Kind.PAPI : null;
        };
        if (kind == null) {
            return null;
        }
        String identifier = null;
        String params = null;
        if (kind == PlaceholderDef.Kind.PAPI) {
            int u = inner.indexOf('_');
            identifier = inner.substring(0, u).toLowerCase(Locale.ROOT);
            params = inner.substring(u + 1);
        }
        long interval = switch (kind) {
            case PLAYER -> PlaceholderDef.STATIC;
            case GROUP, VAULT_PREFIX -> intervals.getOrDefault(text, permissionInterval);
            case VERSIONS_MIN, VERSIONS_MAX, VERSIONS_MIN_SHORT, VERSIONS_MAX_SHORT -> intervals.getOrDefault(text, 10_000L);
            default -> intervals.getOrDefault(text, defaultInterval);
        };
        if (interval != PlaceholderDef.STATIC) {
            interval = Math.max(50, interval);
        }
        boolean sync = syncs.contains(text);
        boolean global = !sync && (kind == PlaceholderDef.Kind.ONLINE || kind.versions() || globals.contains(text));
        return add(text, kind, identifier, params, interval, global, sync);
    }

    /** {@code permission:<nœud>} : "true" ou "false", relu à l'intervalle des permissions. */
    public PlaceholderDef permission(String node) {
        String text = "permission:" + node;
        PlaceholderDef d = byText.get(text);
        return d != null ? d : add(text, PlaceholderDef.Kind.PERMISSION, node, null, permissionInterval, false,
                syncs.contains(text));
    }

    private PlaceholderDef add(String text, PlaceholderDef.Kind kind, String identifier, String params, long interval,
                               boolean global, boolean sync) {
        if (slots != null) {
            throw new IllegalStateException("registry is frozen");
        }
        PlaceholderDef d = new PlaceholderDef(defs.size(), text, kind, identifier, params, interval, global, sync,
                replacements.get(text));
        defs.add(d);
        byText.put(text, d);
        return d;
    }

    /** Remplacements de sortie d'un texte (condition, animation) qui n'est pas un placeholder du registre. */
    public Replacements replacementsOf(String text) {
        return replacements.get(text);
    }

    public void freeze() {
        slots = new GlobalSlot[defs.size()];
        for (PlaceholderDef d : defs) {
            if (d.global) {
                slots[d.id] = new GlobalSlot();
            }
        }
    }

    public int size() {
        return defs.size();
    }

    public PlaceholderDef def(int id) {
        return defs.get(id);
    }

    public List<PlaceholderDef> defs() {
        return defs;
    }

    GlobalSlot slot(int id) {
        return slots[id];
    }
}
