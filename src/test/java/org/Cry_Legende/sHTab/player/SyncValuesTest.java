package org.Cry_Legende.sHTab.player;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Placeholders lus sur le fil du joueur : dernière valeur connue, une tâche à la fois, valeurs qui arrivent. */
class SyncValuesTest {

    @Test
    void readSchedulesOneTaskAndArrivesAfterEvaluation() {
        SyncValues sync = new SyncValues();
        AtomicInteger tasks = new AtomicInteger();
        Runnable schedule = tasks::incrementAndGet;
        assertEquals("", sync.read("%a_b%", schedule), "jamais lu : vide en attendant");
        assertEquals("", sync.read("%a_c%", schedule));
        assertEquals(1, tasks.get(), "une seule tâche pour plusieurs demandes");
        assertNull(sync.arrived());

        sync.evaluate(text -> text.equals("%a_b%") ? "1" : "2");
        Map<String, String> arrived = sync.arrived();
        assertEquals(Map.of("%a_b%", "1", "%a_c%", "2"), Map.copyOf(arrived));
        assertNull(sync.arrived(), "rien de neuf ensuite");
        assertEquals("1", sync.read("%a_b%", schedule), "dernière valeur connue");
        assertEquals(2, tasks.get(), "nouvelle demande après la lecture : nouvelle tâche");

        sync.evaluate(text -> "1");
        assertNull(sync.arrived(), "même valeur : rien d'arrivé");
    }

    @Test
    void droppedTaskIsScheduledAgain() {
        SyncValues sync = new SyncValues();
        AtomicInteger tasks = new AtomicInteger();
        sync.read("%a_b%", tasks::incrementAndGet);
        sync.taskDropped();
        sync.read("%a_b%", tasks::incrementAndGet);
        assertEquals(2, tasks.get());
    }

    @Test
    void seedFillsAtOnce() {
        SyncValues sync = new SyncValues();
        sync.seed(List.of("%a_b%"), text -> "7");
        assertEquals("7", sync.read("%a_b%", () -> { }));
    }
}
