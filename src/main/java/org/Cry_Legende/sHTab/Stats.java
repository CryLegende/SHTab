package org.Cry_Legende.sHTab;

import java.util.concurrent.atomic.LongAdder;

/**
 * Coût du plugin depuis la dernière lecture : temps passé dans les passages des joueurs, paquets envoyés par sorte,
 * placeholders lus. Compteurs sans verrou, écrits depuis les fils des joueurs.
 */
public final class Stats {

    /** Sortes de paquets comptés. */
    public enum Kind {
        HEADER_FOOTER, TAB_NAME, TEAM, SCOREBOARD, BOSSBAR
    }

    /** Relevé sur une fenêtre de temps. */
    public record Window(double seconds, long passes, long nanos, long evaluations, long evaluationNanos, long gameNanos,
                         long[] packets) {
        public long packetTotal() {
            long n = 0;
            for (long p : packets) {
                n += p;
            }
            return n;
        }
    }

    private final LongAdder passes = new LongAdder();
    private final LongAdder nanos = new LongAdder();
    private final LongAdder evaluations = new LongAdder();
    private final LongAdder evaluationNanos = new LongAdder();
    private final LongAdder gameNanos = new LongAdder();
    private final LongAdder[] packets = new LongAdder[Kind.values().length];
    private long since = System.nanoTime();

    public Stats() {
        for (int i = 0; i < packets.length; i++) {
            packets[i] = new LongAdder();
        }
    }

    public void pass(long elapsedNanos, long evaluated, long evaluatedNanos) {
        passes.increment();
        nanos.add(elapsedNanos);
        evaluations.add(evaluated);
        evaluationNanos.add(evaluatedNanos);
    }

    /** Temps passé sur un fil du jeu (nom dans la liste, placeholders lus sur le fil du joueur, arrivée). */
    public void gameThread(long nanos) {
        gameNanos.add(nanos);
    }

    public void packet(Kind kind) {
        packets[kind.ordinal()].increment();
    }

    public void packets(Kind kind, int n) {
        packets[kind.ordinal()].add(n);
    }

    /** Relevé depuis le précédent, puis remise à zéro. */
    public synchronized Window take() {
        long now = System.nanoTime();
        long[] p = new long[packets.length];
        for (int i = 0; i < p.length; i++) {
            p[i] = packets[i].sumThenReset();
        }
        Window w = new Window((now - since) / 1e9, passes.sumThenReset(), nanos.sumThenReset(),
                evaluations.sumThenReset(), evaluationNanos.sumThenReset(), gameNanos.sumThenReset(), p);
        since = now;
        return w;
    }
}
