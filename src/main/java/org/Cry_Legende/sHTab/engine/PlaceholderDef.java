package org.Cry_Legende.sHTab.engine;

import java.util.concurrent.atomic.LongAdder;

/**
 * Un placeholder connu de la configuration : son texte ({@code %x%}), d'où vient sa valeur, son intervalle de
 * rafraîchissement, s'il vaut la même chose pour tous les joueurs, s'il doit être lu sur le fil du joueur, ses
 * remplacements de sortie.
 */
public final class PlaceholderDef {

    /** D'où vient la valeur. */
    public enum Kind {
        /** PlaceholderAPI : {@code %identifiant_paramètres%}. */
        PAPI,
        PLAYER,
        WORLD,
        HEALTH,
        ONLINE,
        VAULT_PREFIX,
        GROUP,
        /** Plage de versions acceptées : {@code %versions-min%}, {@code %versions-max%} et leurs formes courtes. */
        VERSIONS_MIN,
        VERSIONS_MAX,
        VERSIONS_MIN_SHORT,
        VERSIONS_MAX_SHORT,
        /** {@code permission:<nœud>} dans une condition : "true" ou "false". */
        PERMISSION;

        public boolean versions() {
            return this == VERSIONS_MIN || this == VERSIONS_MAX || this == VERSIONS_MIN_SHORT || this == VERSIONS_MAX_SHORT;
        }
    }

    /** Valeur fixe pour toute la session du joueur (son pseudo). */
    public static final long STATIC = Long.MAX_VALUE;

    public final int id;
    public final String text;
    public final Kind kind;
    /** PAPI : identifiant (en minuscules) et paramètres ; PERMISSION : le nœud. */
    public final String identifier;
    public final String params;
    public final long interval;
    public final boolean global;
    /** Lu sur le fil du joueur ({@code sync-placeholders}), jamais sur celui de SHTab. */
    public final boolean sync;
    public final Replacements replacements;
    /** Lectures de ce placeholder et leur durée (ns), pour {@code /shtab stats placeholders}. */
    public final LongAdder reads = new LongAdder();
    public final LongAdder readNanos = new LongAdder();

    PlaceholderDef(int id, String text, Kind kind, String identifier, String params, long interval, boolean global,
                   boolean sync, Replacements replacements) {
        this.id = id;
        this.text = text;
        this.kind = kind;
        this.identifier = identifier;
        this.params = params;
        this.interval = interval;
        this.global = global;
        this.sync = sync;
        this.replacements = replacements;
    }

    @Override
    public String toString() {
        return text;
    }
}
