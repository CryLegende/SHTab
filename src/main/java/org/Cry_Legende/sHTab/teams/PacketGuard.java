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
import java.util.function.Consumer;

/**
 * Regarde passer les paquets d'équipe et de tableau envoyés à chaque joueur (les nôtres et ceux des autres plugins),
 * sans jamais empêcher un autre plugin de ranger un joueur dans son équipe.
 * <ul>
 *   <li>Équipes : pour les pseudos qui ont une équipe SHTab, l'équipe où le client les voit est suivie. Un paquet qui
 *   retire un joueur d'une équipe où son client ne l'a pas (Paper retire chaque joueur de son équipe
 *   {@code collideRule_…} à son départ quand les collisions de joueurs sont coupées) déconnecte les clients 1.20.5 et
 *   plus : seuls ces pseudos-là sont ôtés du paquet, il n'aurait rien changé chez le client.</li>
 *   <li>Tableau : quand l'objectif d'un autre plugin prend la place du nôtre sur le côté de l'écran puis s'en va, le
 *   nôtre est réaffiché.</li>
 * </ul>
 */
public final class PacketGuard extends PacketListenerAbstract {

    /** Côté de l'écran ({@code sidebar}). */
    public static final int SIDEBAR = 1;

    private static final String NONE = "";

    private static final class Viewer {
        final Map<String, String> teams = new ConcurrentHashMap<>();
        volatile String foreignSidebar;
        volatile Runnable redisplay;
    }

    private final Set<String> managed = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Viewer> viewers = new ConcurrentHashMap<>();
    private final String objective;
    private final Consumer<String> stripLog;

    /**
     * @param objective nom de notre objectif de tableau
     * @param stripLog  reçoit une ligne à chaque pseudo ôté d'un paquet (diagnostic)
     */
    public PacketGuard(String objective, Consumer<String> stripLog) {
        super(PacketListenerPriority.HIGHEST);
        this.objective = objective;
        this.stripLog = stripLog;
    }

    void manage(String name) {
        managed.add(name);
    }

    void unmanage(String name) {
        managed.remove(name);
        for (Viewer v : viewers.values()) {
            v.teams.remove(name);
        }
    }

    void forget(UUID viewer) {
        viewers.remove(viewer);
    }

    /** Notre tableau est affiché (action pour le réafficher) ou retiré (null) chez ce joueur. */
    public void sidebar(UUID viewer, Runnable redisplay) {
        Viewer v = viewers.computeIfAbsent(viewer, id -> new Viewer());
        v.redisplay = redisplay;
        if (redisplay == null) {
            v.foreignSidebar = null;
        }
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
                    teams(event, viewers.computeIfAbsent(id, k -> new Viewer()));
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

    private void teams(PacketSendEvent event, Viewer v) {
        WrapperPlayServerTeams packet = new WrapperPlayServerTeams(event);
        String team = packet.getTeamName();
        WrapperPlayServerTeams.TeamMode mode = packet.getTeamMode();
        switch (mode) {
            case CREATE, ADD_ENTITIES -> {
                Collection<String> players = packet.getPlayers();
                if (players != null) {
                    for (String name : players) {
                        if (managed.contains(name)) {
                            v.teams.put(name, team);
                        }
                    }
                }
            }
            case REMOVE -> v.teams.replaceAll((name, t) -> t.equals(team) ? NONE : t);
            case REMOVE_ENTITIES -> {
                Collection<String> players = packet.getPlayers();
                if (players == null || players.isEmpty()) {
                    return;
                }
                List<String> kept = new ArrayList<>(players.size());
                boolean stripped = false;
                for (String name : players) {
                    String current = managed.contains(name) ? v.teams.get(name) : null;
                    if (current != null && !current.equals(team)) {
                        stripped = true;
                        stripLog.accept(name + " out of " + team + " (client has it in "
                                + (current.isEmpty() ? "no team" : current) + ")");
                        continue;
                    }
                    kept.add(name);
                    if (current != null) {
                        v.teams.put(name, NONE);
                    }
                }
                if (!stripped) {
                    return;
                }
                if (kept.isEmpty()) {
                    event.setCancelled(true);
                } else {
                    packet.setPlayers(kept);
                    event.markForReEncode(true);
                }
            }
            default -> {
            }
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
