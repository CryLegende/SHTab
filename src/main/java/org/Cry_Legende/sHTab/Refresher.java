package org.Cry_Legende.sHTab;

import org.Cry_Legende.sHTab.player.PlayerState;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Fils de SHTab (1 à 4) : toutes les 50 ms, chacun regarde ses joueurs (répartis à l'arrivée, toujours le même fil
 * pour un même joueur) et fait le passage de ceux dont un texte peut avoir changé. Placeholders, conditions, rendu et
 * paquets se font là, hors des fils du jeu. Arrêt borné à 2 secondes.
 */
final class Refresher {

    private static final long PERIOD_MS = 50;

    private final ScheduledExecutorService pool;
    private final int threads;

    /**
     * @param pass passage d'un joueur (sur le fil de son groupe)
     */
    Refresher(int threads, Iterable<PlayerState> states, Consumer<PlayerState> pass, Consumer<Throwable> failure) {
        this.threads = threads;
        AtomicInteger n = new AtomicInteger();
        this.pool = Executors.newScheduledThreadPool(threads, r -> {
            Thread t = new Thread(r, "SHTab Refresher #" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        });
        for (int i = 0; i < threads; i++) {
            int shard = i;
            pool.scheduleAtFixedRate(() -> {
                // une exception ici arrêterait la tâche pour de bon : tout est rattrapé
                try {
                    long now = System.currentTimeMillis();
                    for (PlayerState s : states) {
                        if (s.shard == shard && !s.dead && now >= s.nextDue) {
                            pass.accept(s);
                        }
                    }
                } catch (Throwable t) {
                    failure.accept(t);
                }
            }, PERIOD_MS, PERIOD_MS, TimeUnit.MILLISECONDS);
        }
    }

    int threads() {
        return threads;
    }

    /** Arrête les fils (passage en cours terminé, au plus 2 secondes). */
    void stop() {
        pool.shutdownNow();
        try {
            pool.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
