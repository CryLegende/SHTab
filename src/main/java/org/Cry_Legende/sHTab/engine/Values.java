package org.Cry_Legende.sHTab.engine;

import java.util.Arrays;

/**
 * Valeurs des placeholders d'un joueur, gardées chacune jusqu'à la fin de son intervalle. Une valeur n'est relue que
 * si un élément affiché en a besoin et que son intervalle est échu ; un élément n'est refait que si une valeur dont il
 * dépend a changé (ou l'image d'une animation qu'il montre).
 * <p>
 * Un passage ({@link #begin}) se fait en deux temps : {@link #expire} relit les valeurs échues de chaque élément
 * actif, puis {@link #dirty}/{@link #render} refont les éléments touchés. Les valeurs lues pour la première fois
 * pendant un rendu (une branche de condition qui s'ouvre) sont lues sur le moment. Un seul fil à la fois : celui du
 * joueur.
 */
public final class Values {

    private static final int MAX_DEPTH = 16;

    private final Registry registry;
    private final Source source;
    private final long phase;
    private final String[] value;
    private final long[] nextAt;
    private final long[] changed;
    private final long[] expireMark;
    private final int[] collectMark;
    private final int[] animationFrame;
    private final long[] animationPass;
    private long now;
    private long pass;
    private int depth;
    private long evaluations;
    private long evaluationNanos;

    private boolean collecting;
    private int stamp;
    private int[] collectedDeps = new int[16];
    private int collectedCount;
    private Animation[] collectedAnimations = new Animation[4];
    private int[] collectedFrames = new int[4];
    private int collectedAnimationCount;
    private final StringBuilder buffer = new StringBuilder(256);

    /**
     * @param animations nombre d'animations de la configuration
     * @param phase      décalage d'horloge des animations pour ce joueur (ms)
     */
    public Values(Registry registry, int animations, Source source, long phase) {
        this.registry = registry;
        this.source = source;
        this.phase = phase;
        int n = registry.size();
        this.value = new String[n];
        this.nextAt = new long[n];
        this.changed = new long[n];
        this.expireMark = new long[n];
        this.collectMark = new int[n];
        this.animationFrame = new int[animations];
        this.animationPass = new long[animations];
        Arrays.fill(expireMark, -1);
        Arrays.fill(animationPass, -1);
    }

    /** Début d'un passage à l'instant {@code now} (ms). */
    public void begin(long now) {
        this.now = now;
        this.pass++;
    }

    public long now() {
        return now;
    }

    /** Valeur du placeholder (relue si son intervalle est échu), retenue par l'élément en cours de rendu. */
    public String get(PlaceholderDef d) {
        int id = d.id;
        if (collecting && collectMark[id] != stamp) {
            collectMark[id] = stamp;
            if (collectedCount == collectedDeps.length) {
                collectedDeps = Arrays.copyOf(collectedDeps, collectedCount * 2);
            }
            collectedDeps[collectedCount++] = id;
        }
        if (nextAt[id] <= now) {
            refresh(d);
        }
        return value[id];
    }

    private void refresh(PlaceholderDef d) {
        int id = d.id;
        String v;
        if (d.global) {
            Registry.GlobalSlot slot = registry.slot(id);
            long at = slot.nextAt;
            String shared = slot.value;
            if (shared != null && at > now) {
                v = shared;
                nextAt[id] = at;
            } else {
                v = compute(d);
                slot.value = v;
                slot.nextAt = now + d.interval;
                nextAt[id] = now + d.interval;
            }
        } else {
            v = compute(d);
            nextAt[id] = d.interval == PlaceholderDef.STATIC ? Long.MAX_VALUE : now + d.interval;
        }
        if (!v.equals(value[id])) {
            value[id] = v;
            changed[id] = pass;
        }
    }

    private String compute(PlaceholderDef d) {
        evaluations++;
        String raw;
        long start = System.nanoTime();
        try {
            raw = source.resolve(d);
        } catch (RuntimeException | LinkageError e) {
            raw = null;
        }
        long spent = System.nanoTime() - start;
        evaluationNanos += spent;
        d.reads.increment();
        d.readNanos.add(spent);
        if (raw == null) {
            raw = d.text;
        }
        return d.replacements == null ? raw : d.replacements.apply(raw);
    }

    /** Image du moment de l'animation (calculée une fois par passage), retenue par l'élément en cours de rendu. */
    int frame(Animation a) {
        int i = a.index;
        int f;
        if (animationPass[i] == pass) {
            f = animationFrame[i];
        } else {
            f = a.frameAt(now + phase);
            animationFrame[i] = f;
            animationPass[i] = pass;
        }
        if (collecting) {
            for (int k = 0; k < collectedAnimationCount; k++) {
                if (collectedAnimations[k] == a) {
                    return f;
                }
            }
            if (collectedAnimationCount == collectedAnimations.length) {
                collectedAnimations = Arrays.copyOf(collectedAnimations, collectedAnimationCount * 2);
                collectedFrames = Arrays.copyOf(collectedFrames, collectedAnimationCount * 2);
            }
            collectedAnimations[collectedAnimationCount] = a;
            collectedFrames[collectedAnimationCount++] = f;
        }
        return f;
    }

    /** Rendu d'un texte imbriqué (image d'animation, texte de condition), borné contre les boucles. */
    void nested(Template t, StringBuilder out) {
        if (depth >= MAX_DEPTH) {
            return;
        }
        depth++;
        try {
            t.render(this, out);
        } finally {
            depth--;
        }
    }

    String renderSide(Template t) {
        String fixed = t.literal();
        if (fixed != null) {
            return fixed;
        }
        StringBuilder b = new StringBuilder();
        nested(t, b);
        return b.toString();
    }

    /** Temps 1 du passage : relit les valeurs échues dont dépend l'élément (une seule fois par passage). */
    public void expire(Element e) {
        int[] deps = e.deps;
        for (int i = 0; i < e.depCount; i++) {
            int id = deps[i];
            if (expireMark[id] != pass) {
                expireMark[id] = pass;
                if (nextAt[id] <= now) {
                    refresh(registry.def(id));
                }
            }
        }
    }

    /** L'élément doit être refait : jamais rendu, une valeur lue a changé, ou une animation a changé d'image. */
    public boolean dirty(Element e) {
        if (e.rendered < 0) {
            return true;
        }
        int[] deps = e.deps;
        for (int i = 0; i < e.depCount; i++) {
            if (changed[deps[i]] > e.rendered) {
                return true;
            }
        }
        for (int i = 0; i < e.animationCount; i++) {
            if (frame(e.animations[i]) != e.frames[i]) {
                return true;
            }
        }
        return false;
    }

    /** Refait l'élément ; vrai si son texte a changé. */
    public boolean render(Element e, Renderer r) {
        stamp++;
        collectedCount = 0;
        collectedAnimationCount = 0;
        buffer.setLength(0);
        collecting = true;
        try {
            r.render(this, buffer);
        } finally {
            collecting = false;
        }
        if (e.deps.length < collectedCount) {
            e.deps = new int[collectedCount];
        }
        System.arraycopy(collectedDeps, 0, e.deps, 0, collectedCount);
        e.depCount = collectedCount;
        if (e.animations.length < collectedAnimationCount) {
            e.animations = new Animation[collectedAnimationCount];
            e.frames = new int[collectedAnimationCount];
        }
        System.arraycopy(collectedAnimations, 0, e.animations, 0, collectedAnimationCount);
        System.arraycopy(collectedFrames, 0, e.frames, 0, collectedAnimationCount);
        Arrays.fill(e.animations, collectedAnimationCount, e.animations.length, null);
        e.animationCount = collectedAnimationCount;
        e.rendered = pass;
        if (e.last != null && e.last.contentEquals(buffer)) {
            return false;
        }
        e.last = buffer.toString();
        return true;
    }

    /** Refait l'élément s'il le faut ; vrai si son texte a changé. */
    public boolean update(Element e, Renderer r) {
        return dirty(e) && render(e, r);
    }

    /** Prochain instant où l'élément peut changer (fin d'intervalle d'une valeur lue, image suivante). */
    public long nextDue(Element e) {
        long due = Long.MAX_VALUE;
        int[] deps = e.deps;
        for (int i = 0; i < e.depCount; i++) {
            long at = nextAt[deps[i]];
            if (at < due) {
                due = at;
            }
        }
        for (int i = 0; i < e.animationCount; i++) {
            long next = e.animations[i].nextChange(now + phase);
            if (next != Long.MAX_VALUE && next - phase < due) {
                due = next - phase;
            }
        }
        return due;
    }

    /** Toutes les valeurs (sauf le pseudo) seront relues au prochain besoin : changement de monde, rechargement. */
    public void expireAll() {
        for (int i = 0; i < nextAt.length; i++) {
            if (nextAt[i] != Long.MAX_VALUE) {
                nextAt[i] = 0;
            }
        }
    }

    /**
     * Valeur lue ailleurs (placeholder lu sur le fil du joueur) : prise telle quelle, remplacements appliqués, sans
     * toucher à son échéance. À appeler après {@link #begin} : les éléments qui en dépendent seront refaits.
     */
    public void offer(PlaceholderDef d, String raw) {
        String v = d.replacements == null ? raw : d.replacements.apply(raw);
        if (!v.equals(value[d.id])) {
            value[d.id] = v;
            changed[d.id] = pass;
        }
    }

    /** Groupe, préfixe et permissions seront relus au prochain besoin (le gestionnaire de permissions a prévenu). */
    public void expirePermissions() {
        for (PlaceholderDef d : registry.defs()) {
            if (d.kind == PlaceholderDef.Kind.GROUP || d.kind == PlaceholderDef.Kind.VAULT_PREFIX
                    || d.kind == PlaceholderDef.Kind.PERMISSION) {
                nextAt[d.id] = 0;
            }
        }
    }

    /** Valeur gardée d'un placeholder, sans relecture (tests, diagnostic). */
    public String cached(PlaceholderDef d) {
        return value[d.id];
    }

    /** Nombre de lectures faites depuis la création. */
    public long evaluations() {
        return evaluations;
    }

    /** Temps passé dans ces lectures (ns), placeholders des autres plugins compris. */
    public long evaluationNanos() {
        return evaluationNanos;
    }

    public Registry registry() {
        return registry;
    }
}
