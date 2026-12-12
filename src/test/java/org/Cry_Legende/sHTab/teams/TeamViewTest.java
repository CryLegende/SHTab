package org.Cry_Legende.sHTab.teams;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Joueurs tenus par l'équipe d'un autre plugin chez un client, puis rendus à SHTab. */
class TeamViewTest {

    private static final Predicate<String> MANAGED = Set.of("Cry", "Lap")::contains;

    @Test
    void foreignTeamHoldsThenReleases() {
        TeamView v = new TeamView();
        assertTrue(v.add("0CryA", true, true, List.of("Cry"), MANAGED).nothing());
        assertTrue(v.add("eae_fantomes", false, true, List.of("Cry"), MANAGED).nothing(), "un autre plugin le range : rien à ôter");
        assertEquals("eae_fantomes", v.heldBy("Cry"));

        TeamView.Outcome ours = v.add("0CryA", true, true, List.of("Cry"), MANAGED);
        assertEquals(List.of("Cry"), ours.drop(), "notre paquet ne le reprend pas tant qu'il est tenu");
        assertEquals("eae_fantomes", v.teamOf("Cry"));

        TeamView.Outcome out = v.remove("eae_fantomes", List.of("Cry"), MANAGED);
        assertEquals(List.of(), out.drop());
        assertEquals(List.of("Cry"), out.released(), "sorti de l'équipe : rendu à SHTab");
        assertNull(v.heldBy("Cry"));
        assertTrue(v.add("0CryA", true, true, List.of("Cry"), MANAGED).nothing(), "notre paquet passe de nouveau");
        assertEquals("0CryA", v.teamOf("Cry"));
    }

    @Test
    void disbandedTeamReleasesEveryoneItHeld() {
        TeamView v = new TeamView();
        v.add("x", false, true, List.of("Cry", "Lap", "PasGere"), MANAGED);
        List<String> released = v.disband("x");
        assertEquals(Set.of("Cry", "Lap"), Set.copyOf(released));
        assertEquals(TeamView.NONE, v.teamOf("Cry"));
        assertTrue(v.disband("x").isEmpty());
    }

    @Test
    void ignoredTeamsHoldNobody() {
        TeamView v = new TeamView();
        v.add("collideRule_ab12", false, false, List.of("Cry"), MANAGED);
        assertNull(v.heldBy("Cry"));
        assertTrue(v.add("0CryA", true, true, List.of("Cry"), MANAGED).nothing(), "SHTab reprend son joueur");
    }

    @Test
    void ignoredTeamTakingAHeldPlayerGivesHimBack() {
        TeamView v = new TeamView();
        v.add("x", false, true, List.of("Cry"), MANAGED);
        TeamView.Outcome out = v.add("collideRule_ab12", false, false, List.of("Cry"), MANAGED);
        assertEquals(List.of("Cry"), out.released());
    }

    @Test
    void moveBetweenForeignTeams() {
        TeamView v = new TeamView();
        v.add("a", false, true, List.of("Cry"), MANAGED);
        v.add("b", false, true, List.of("Cry"), MANAGED);
        assertEquals("b", v.heldBy("Cry"));
        TeamView.Outcome old = v.remove("a", List.of("Cry"), MANAGED);
        assertEquals(List.of("Cry"), old.drop(), "retrait d'une équipe où le client ne l'a plus : ôté du paquet");
        assertTrue(old.released().isEmpty());
        assertEquals(List.of("Cry"), v.remove("b", List.of("Cry"), MANAGED).released());
    }

    @Test
    void impossibleRemovalIsStillStripped() {
        TeamView v = new TeamView();
        v.add("0CryA", true, true, List.of("Cry"), MANAGED);
        TeamView.Outcome out = v.remove("collideRule_ab12", List.of("Cry", "PasGere"), MANAGED);
        assertEquals(List.of("Cry"), out.drop());
        assertTrue(out.released().isEmpty());
        v.disband("0CryA");
        assertEquals(List.of("Cry"), v.remove("collideRule_ab12", List.of("Cry"), MANAGED).drop(),
                "le client ne l'a dans aucune équipe : retrait toujours impossible");
    }

    @Test
    void unknownPlacementPassesAndForgetClears() {
        TeamView v = new TeamView();
        assertTrue(v.remove("x", List.of("Cry"), MANAGED).nothing(), "rien de connu : le paquet passe");
        v.add("x", false, true, List.of("Cry"), MANAGED);
        v.forget("Cry");
        assertNull(v.heldBy("Cry"));
        assertNull(v.teamOf("Cry"));
    }
}
