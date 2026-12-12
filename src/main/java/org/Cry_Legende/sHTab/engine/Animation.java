package org.Cry_Legende.sHTab.engine;

/**
 * Animation ({@code animations.yml}) : des images qui se suivent toutes les {@code change-interval} ms. L'image du
 * moment se calcule sur l'horloge, décalée par joueur (les joueurs ne changent pas tous d'image au même tick).
 */
public final class Animation {

    public final String name;
    final int index;
    final long interval;
    Template[] frames;

    Animation(String name, int index, long interval) {
        this.name = name;
        this.index = index;
        this.interval = Math.max(50, interval);
    }

    /** Image du moment pour ce joueur (retenue par l'élément en cours de rendu). */
    Template frame(Values v) {
        return frames[v.frame(this)];
    }

    int frameAt(long t) {
        return frames.length == 0 ? 0 : (int) ((t / interval) % frames.length);
    }

    /** Instant (même horloge que {@code t}) du prochain changement d'image. */
    long nextChange(long t) {
        return frames.length <= 1 ? Long.MAX_VALUE : (t / interval + 1) * interval;
    }

    public int frameCount() {
        return frames.length;
    }

    public long interval() {
        return interval;
    }
}
