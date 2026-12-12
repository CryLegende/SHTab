package org.Cry_Legende.sHTab.teams;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Ce que le client d'un joueur sait des équipes, pour les seuls pseudos qui ont une équipe SHTab : l'équipe où il les
 * range, et l'équipe d'un autre plugin qui les « tient ».
 * <p>
 * Un autre plugin qui range un de ces pseudos dans son équipe le garde chez ce client : les paquets de SHTab qui
 * l'en sortiraient perdent ce pseudo (pas de bataille entre plugins, pas de clignotement). Dès qu'un paquet l'en sort
 * (retrait du pseudo, équipe supprimée), il revient à SHTab, qui le remet dans son équipe. Les équipes dont le nom
 * commence par un des préfixes ignorés ne tiennent personne : SHTab y reprend ses joueurs.
 * <p>
 * Un paquet qui retire un pseudo d'une équipe où le client ne l'a pas perd ce pseudo : il déconnecterait les clients
 * 1.20.5 et plus. Appelé depuis le fil réseau du joueur, et depuis ailleurs pour les nettoyages : synchronisé.
 */
final class TeamView {

    static final String NONE = "";

    /** Effet d'un paquet : pseudos à ôter du paquet, pseudos rendus à SHTab (à remettre dans leur équipe SHTab). */
    record Outcome(List<String> drop, List<String> released) {
        static final Outcome NOTHING = new Outcome(List.of(), List.of());

        boolean nothing() {
            return drop.isEmpty() && released.isEmpty();
        }
    }

    private final Map<String, String> teams = new HashMap<>();
    private final Map<String, String> held = new HashMap<>();

    /**
     * Paquet qui ajoute des pseudos à une équipe (création avec membres, ajout).
     *
     * @param own    équipe de SHTab
     * @param yields SHTab laisse ses joueurs dans cette équipe (faux pour les préfixes ignorés)
     */
    synchronized Outcome add(String team, boolean own, boolean yields, Collection<String> entries, Predicate<String> managed) {
        List<String> drop = null;
        List<String> released = null;
        for (String name : entries) {
            if (!managed.test(name)) {
                continue;
            }
            if (own) {
                if (held.containsKey(name)) {
                    drop = list(drop, name);
                    continue;
                }
            } else if (yields) {
                held.put(name, team);
            } else if (held.remove(name) != null) {
                released = list(released, name);
            }
            teams.put(name, team);
        }
        return outcome(drop, released);
    }

    /** Paquet qui retire des pseudos d'une équipe. */
    synchronized Outcome remove(String team, Collection<String> entries, Predicate<String> managed) {
        List<String> drop = null;
        List<String> released = null;
        for (String name : entries) {
            if (!managed.test(name)) {
                continue;
            }
            String current = teams.get(name);
            if (current != null && !current.equals(team)) {
                drop = list(drop, name);
                continue;
            }
            if (current != null) {
                teams.put(name, NONE);
            }
            if (team.equals(held.get(name))) {
                held.remove(name);
                released = list(released, name);
            }
        }
        return outcome(drop, released);
    }

    /** Équipe supprimée : ses membres n'ont plus d'équipe chez ce client ; ceux qu'elle tenait reviennent à SHTab. */
    synchronized List<String> disband(String team) {
        teams.replaceAll((name, t) -> t.equals(team) ? NONE : t);
        List<String> released = null;
        for (Iterator<Map.Entry<String, String>> it = held.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, String> e = it.next();
            if (e.getValue().equals(team)) {
                released = list(released, e.getKey());
                it.remove();
            }
        }
        return released == null ? List.of() : released;
    }

    /** Le pseudo n'a plus d'équipe SHTab (départ). */
    synchronized void forget(String name) {
        teams.remove(name);
        held.remove(name);
    }

    /** Équipe d'un autre plugin qui tient ce pseudo, ou null. */
    synchronized String heldBy(String name) {
        return held.get(name);
    }

    /** Équipe où le client range ce pseudo ({@link #NONE} : aucune), ou null si inconnue. */
    synchronized String teamOf(String name) {
        return teams.get(name);
    }

    private static List<String> list(List<String> l, String name) {
        List<String> out = l == null ? new ArrayList<>(2) : l;
        out.add(name);
        return out;
    }

    private static Outcome outcome(List<String> drop, List<String> released) {
        if (drop == null && released == null) {
            return Outcome.NOTHING;
        }
        return new Outcome(drop == null ? List.of() : drop, released == null ? List.of() : released);
    }
}
