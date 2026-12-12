package org.Cry_Legende.sHTab.teams;

import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDisplayScoreboard;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerScoreboardObjective;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Regarde passer les paquets d'équipe et de tableau envoyés à chaque joueur, les nôtres et ceux des autres plugins.
 * <ul>
 *   <li>Équipes ({@link TeamView}) : un joueur qu'un autre plugin range dans son équipe y reste chez chaque joueur qui
 *   le voit ainsi, nos paquets ne l'en sortent pas ; quand il en sort, il est remis dans son équipe SHTab au tick
 *   suivant. Un retrait impossible (pseudo que le client n'a pas dans cette équipe) est ôté du paquet : il
 *   déconnecterait les clients 1.20.5 et plus.</li>
 *   <li>Tableau : quand l'objectif d'un autre plugin prend la place du nôtre sur le côté de l'écran puis s'en va, le
 *   nôtre est réaffiché.</li>
 * </ul>
 * Nos paquets se reconnaissent au nom de l'équipe : tous les noms d'équipe de joueur que SHTab a donnés, et les
 * équipes des lignes du tableau des anciens clients.
 */
public final class PacketGuard extends PacketListenerAbstract {

    /** Côté de l'écran ({@code sidebar}). */
    public static final int SIDEBAR = 1;
    /** Début du nom des équipes qui portent les lignes du tableau des anciens clients. */
    public static final String LINE_TEAMS = "shtab_l";

    private static final class Viewer {
        final TeamView teams = new TeamView();
        volatile String foreignSidebar;
        volatile Runnable redisplay;
    }

    private final Set<String> managed = ConcurrentHashMap.newKeySet();
    private final Set<String> own = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Viewer> viewers = new ConcurrentHashMap<>();
    private final String objective;
    private final Consumer<String> stripLog;
    private final BiConsumer<UUID, String> released;
    private volatile List<String> neverYield = List.of();

    /**
     * @param objective nom de notre objectif de tableau
     * @param stripLog  reçoit une ligne à chaque retrait impossible ôté d'un paquet (diagnostic)
     * @param released  (joueur qui voit, pseudo) : le pseudo est sorti de l'équipe d'un autre plugin chez ce joueur,
     *                  à remettre dans son équipe SHTab (appelé depuis le fil réseau)
     */
    public PacketGuard(String objective, Consumer<String> stripLog, BiConsumer<UUID, String> released) {
        super(PacketListenerPriority.HIGHEST);
        this.objective = objective;
        this.stripLog = stripLog;
        this.released = released;
    }

    /** Débuts de noms d'équipe auxquelles SHTab ne laisse pas ses joueurs. */
    public void neverYield(List<String> prefixes) {
        neverYield = List.copyOf(prefixes);
    }

    void manage(String name) {
        managed.add(name);
    }

    /** Nom d'équipe donné par SHTab : ses paquets sont les nôtres (gardé jusqu'à l'arrêt). */
    void own(String team) {
        own.add(team);
    }

    void unmanage(String name) {
        managed.remove(name);
        for (Viewer v : viewers.values()) {
            v.teams.forget(name);
        }
    }

    void forget(UUID viewer) {
        viewers.remove(viewer);
    }

    /** Équipe d'un autre plugin qui tient ce pseudo chez ce joueur, ou null (diagnostic). */
    public String heldBy(UUID viewer, String name) {
        Viewer v = viewers.get(viewer);
        return v == null ? null : v.teams.heldBy(name);
    }

    /** Notre tableau est affiché (action pour le réafficher) ou retiré (null) chez ce joueur. */
    public void sidebar(UUID viewer, Runnable redisplay) {
        Viewer v = viewers.computeIfAbsent(viewer, id -> new Viewer());
        v.redisplay = redisplay;
        if (redisplay == null) {
            v.foreignSidebar = null;
        }
    }

    boolean isOwn(String team) {
        return own.contains(team) || team.startsWith(LINE_TEAMS);
    }

    boolean yields(String team) {
        for (String prefix : neverYield) {
            if (team.startsWith(prefix)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        PacketTypeCommon type = event.getPacketType();
        if (type != PacketType.Play.Server.TEAMS && type != PacketType.Play.Server.DISPLAY_SCOREBOARD
                && type != PacketType.Play.Server.SCOREBOARD_OBJECTIVE) {
            return;
        }
        if (event.isCancelled() || event.getUser() == null || event.getUser().getUUID() == null) {
            return;
        }
        UUID id = event.getUser().getUUID();
        try {
            if (type == PacketType.Play.Server.TEAMS) {
                if (!managed.isEmpty()) {
                    teams(event, id, viewers.computeIfAbsent(id, k -> new Viewer()));
                }
            } else {
                Viewer v = viewers.get(id);
                if (v != null && v.redisplay != null) {
                    sidebar(event, type, v);
                }
            }
        } catch (RuntimeException ignored) {
            // paquet illisible : on le laisse passer tel quel
        }
    }

    private void teams(PacketSendEvent event, UUID viewer, Viewer v) {
        WrapperPlayServerTeams packet = new WrapperPlayServerTeams(event);
        String team = packet.getTeamName();
        WrapperPlayServerTeams.TeamMode mode = packet.getTeamMode();
        TeamView.Outcome outcome;
        switch (mode) {
            case CREATE, ADD_ENTITIES -> {
                Collection<String> players = packet.getPlayers();
                if (players == null || players.isEmpty()) {
                    return;
                }
                outcome = v.teams.add(team, isOwn(team), yields(team), players, managed::contains);
            }
            case REMOVE_ENTITIES -> {
                Collection<String> players = packet.getPlayers();
                if (players == null || players.isEmpty()) {
                    return;
                }
                outcome = v.teams.remove(team, players, managed::contains);
                for (String name : outcome.drop()) {
                    stripLog.accept(name + " out of " + team);
                }
            }
            case REMOVE -> outcome = new TeamView.Outcome(List.of(), v.teams.disband(team));
            default -> {
                return;
            }
        }
        if (outcome.nothing()) {
            return;
        }
        if (!outcome.drop().isEmpty()) {
            List<String> kept = new ArrayList<>(packet.getPlayers());
            kept.removeAll(outcome.drop());
            if (kept.isEmpty() && mode != WrapperPlayServerTeams.TeamMode.CREATE) {
                event.setCancelled(true);
            } else {
                packet.setPlayers(kept);
                event.markForReEncode(true);
            }
        }
        for (String name : outcome.released()) {
            released.accept(viewer, name);
        }
    }

    private void sidebar(PacketSendEvent event, PacketTypeCommon type, Viewer v) {
        if (type == PacketType.Play.Server.DISPLAY_SCOREBOARD) {
            WrapperPlayServerDisplayScoreboard packet = new WrapperPlayServerDisplayScoreboard(event);
            if (packet.getPosition() != SIDEBAR) {
                return;
            }
            String name = packet.getScoreName();
            if (objective.equals(name)) {
                v.foreignSidebar = null;
            } else if (name == null || name.isEmpty()) {
                v.foreignSidebar = null;
                redisplayAfter(event, v);
            } else {
                v.foreignSidebar = name;
            }
            return;
        }
        WrapperPlayServerScoreboardObjective packet = new WrapperPlayServerScoreboardObjective(event);
        String foreign = v.foreignSidebar;
        if (packet.getMode() == WrapperPlayServerScoreboardObjective.ObjectiveMode.REMOVE && foreign != null
                && foreign.equals(packet.getName())) {
            v.foreignSidebar = null;
            redisplayAfter(event, v);
        }
    }

    private static void redisplayAfter(PacketSendEvent event, Viewer v) {
        Runnable r = v.redisplay;
        if (r != null) {
            event.getTasksAfterSend().add(r);
        }
    }
}
