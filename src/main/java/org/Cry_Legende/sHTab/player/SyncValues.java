package org.Cry_Legende.sHTab.player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

/**
 * Placeholders d'un joueur lus sur son fil ({@code sync-placeholders}) : le fil de SHTab lit la dernière valeur
 * connue et demande une nouvelle lecture, faite au tick suivant sur le fil du joueur ; la valeur arrive au passage
 * suivant. Gardé d'une configuration à l'autre (par texte de placeholder).
 */
final class SyncValues {

    private final Map<String, String> values = new ConcurrentHashMap<>();
    private final Set<String> requested = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean taskPending = new AtomicBoolean();
    private volatile boolean arrived;

    /** Dernière valeur connue (fil de SHTab) ; vide si jamais lue. Demande une nouvelle lecture. */
    String read(String text, Runnable schedule) {
        requested.add(text);
        if (taskPending.compareAndSet(false, true)) {
            schedule.run();
        }
        String v = values.get(text);
        return v == null ? "" : v;
    }

    /** Lecture sur le fil du joueur des placeholders demandés (null : le placeholder n'existe plus). */
    void evaluate(Function<String, String> resolver) {
        taskPending.set(false);
        List<String> todo = new ArrayList<>(requested);
        for (String text : todo) {
            requested.remove(text);
            String v = resolver.apply(text);
            if (v != null && !v.equals(values.put(text, v))) {
                arrived = true;
            }
        }
    }

    /** Lecture immédiate (arrivée du joueur, sur son fil) de ces placeholders. */
    void seed(List<String> texts, Function<String, String> resolver) {
        for (String text : texts) {
            String v = resolver.apply(text);
            if (v != null) {
                values.put(text, v);
            }
        }
    }

    /** La tâche prévue n'a pas eu lieu (joueur parti) : une prochaine demande en reprévoit une. */
    void taskDropped() {
        taskPending.set(false);
    }

    /** Valeurs arrivées depuis le dernier appel (fil de SHTab), null s'il n'y en a pas. */
    Map<String, String> arrived() {
        if (!arrived) {
            return null;
        }
        arrived = false;
        return values;
    }
}
