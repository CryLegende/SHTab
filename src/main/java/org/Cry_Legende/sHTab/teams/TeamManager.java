package org.Cry_Legende.sHTab.teams;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.Cry_Legende.sHTab.Stats;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Une équipe par joueur, envoyée par paquets à chaque joueur connecté : nom = clé de tri (15 caractères au plus) + une
 * lettre qui la rend unique ({@code 0Cry_LegendeA}), préfixe et suffixe, couleur (contour lumineux), pseudo au-dessus
 * de la tête et collision selon la configuration.
 * <p>
 * Paquets envoyés : création, mise à jour et retrait d'équipe, et le retour d'un joueur dans son équipe
 * ({@link #rejoin}) ; jamais de retrait de membre seul. Rien n'empêche un autre plugin de ranger un joueur dans son
 * équipe : il y reste chez ceux qui le voient ainsi ({@link PacketGuard}) et revient ensuite. Un joueur mis en pause
 * ({@link #pause}) voit son équipe retirée chez tout le monde et plus jamais renvoyée jusqu'à {@link #resume}.
 * Tout passe sous un seul verrou : l'ordre des paquets reste le même chez chacun, quel que soit le fil appelant.
 */
public final class TeamManager {

    /** Options d'équipe communes à tous. */
    public record Options(boolean invisibleNametags, boolean collision, boolean friendlyInvisibles) {
    }

    private static final class Subject {
        final UUID id;
        final String name;
        String sortKey;
        String team;
        Component prefix = Component.empty();
        Component suffix = Component.empty();
        NamedTextColor color = NamedTextColor.WHITE;
        boolean ready;
        boolean paused;
        boolean disabled;

        Subject(UUID id, String name) {
            this.id = id;
            this.name = name;
        }

        boolean visible() {
            return ready && !paused && !disabled && team != null;
        }
    }

    private static final class Viewer {
        final Player player;
        final Set<String> known = new HashSet<>();

        Viewer(Player player) {
            this.player = player;
        }
    }

    private final Object lock = new Object();
    private final Map<UUID, Subject> subjects = new HashMap<>();
    private final Map<UUID, Viewer> viewers = new HashMap<>();
    private final Set<String> taken = new HashSet<>();
    private final PacketGuard guard;
    private final Stats stats;
    private volatile Options options;

    public TeamManager(PacketGuard guard, Stats stats, Options options) {
        this.guard = guard;
        this.stats = stats;
        this.options = options;
    }

    /** Le joueur reçoit les équipes de tous (premier passage après son arrivée). */
    public void viewerReady(Player player) {
        synchronized (lock) {
            Viewer before = viewers.get(player.getUniqueId());
            if (before != null && before.player == player) {
                return;
            }
            Viewer v = new Viewer(player);
            viewers.put(player.getUniqueId(), v);
            for (Subject s : subjects.values()) {
                if (s.visible()) {
                    send(v, create(s));
                    v.known.add(s.team);
                }
            }
        }
    }

    /** Équipe du joueur d'après sa clé de tri, son préfixe et son suffixe : envoie seulement ce qui change. */
    public void update(Player player, String sortKey, Component prefix, Component suffix, NamedTextColor color) {
        synchronized (lock) {
            Subject s = subject(player);
            boolean wasHidden = !s.visible();
            s.disabled = false;
            if (s.team == null || !sortKey.equals(s.sortKey)) {
                if (s.team != null) {
                    removeEverywhere(s);
                    taken.remove(s.team);
                }
                s.sortKey = sortKey;
                s.team = allocate(sortKey);
                s.prefix = prefix;
                s.suffix = suffix;
                s.color = color;
                s.ready = true;
                guard.manage(s.name);
                if (s.visible()) {
                    createEverywhere(s);
                }
                return;
            }
            boolean changed = !prefix.equals(s.prefix) || !suffix.equals(s.suffix) || color != s.color;
            s.prefix = prefix;
            s.suffix = suffix;
            s.color = color;
            s.ready = true;
            if (!s.visible()) {
                return;
            }
            if (wasHidden) {
                createEverywhere(s);
            } else if (changed) {
                for (Viewer v : viewers.values()) {
                    if (v.known.contains(s.team)) {
                        send(v, new WrapperPlayServerTeams(s.team, WrapperPlayServerTeams.TeamMode.UPDATE,
                                Optional.of(info(s)), List.of()));
                    }
                }
            }
        }
    }

    /** {@code disable-condition} vraie : l'équipe du joueur est retirée chez tous (son nom reste réservé). */
    public void disable(Player player) {
        synchronized (lock) {
            Subject s = subject(player);
            if (!s.disabled) {
                s.disabled = true;
                removeEverywhere(s);
            }
        }
    }

    /** Retire l'équipe du joueur chez tous et ne la renvoie plus (équipe d'un mini-jeu). */
    public void pause(Player player) {
        synchronized (lock) {
            Subject s = subject(player);
            if (!s.paused) {
                s.paused = true;
                removeEverywhere(s);
            }
        }
    }

    /** Renvoie l'équipe du joueur à tous après {@link #pause}. */
    public void resume(Player player) {
        synchronized (lock) {
            Subject s = subjects.get(player.getUniqueId());
            if (s == null || !s.paused) {
                return;
            }
            s.paused = false;
            if (s.visible()) {
                createEverywhere(s);
            }
        }
    }

    public boolean paused(Player player) {
        synchronized (lock) {
            Subject s = subjects.get(player.getUniqueId());
            return s != null && s.paused;
        }
    }

    /** Départ : le joueur ne reçoit plus rien, son équipe est retirée chez les autres. */
    public void quit(UUID id) {
        synchronized (lock) {
            viewers.remove(id);
            Subject s = subjects.remove(id);
            if (s != null) {
                removeEverywhere(s);
                if (s.team != null) {
                    taken.remove(s.team);
                }
                guard.unmanage(s.name);
            }
            guard.forget(id);
        }
    }

    /** Nouvelles options (rechargement) : renvoyées à tous si elles changent. */
    public void options(Options next) {
        synchronized (lock) {
            Options before = options;
            options = next;
            if (next.equals(before)) {
                return;
            }
            for (Subject s : subjects.values()) {
                if (!s.visible()) {
                    continue;
                }
                for (Viewer v : viewers.values()) {
                    if (v.known.contains(s.team)) {
                        send(v, new WrapperPlayServerTeams(s.team, WrapperPlayServerTeams.TeamMode.UPDATE,
                                Optional.of(info(s)), List.of()));
                    }
                }
            }
        }
    }

    /** Équipes désactivées (rechargement, arrêt) : tout est retiré, les joueurs repartent de zéro. */
    public void clear(boolean sendPackets) {
        synchronized (lock) {
            if (sendPackets) {
                for (Subject s : subjects.values()) {
                    removeEverywhere(s);
                }
            }
            for (Subject s : subjects.values()) {
                guard.unmanage(s.name);
            }
            subjects.clear();
            viewers.clear();
            taken.clear();
        }
    }

    /**
     * Le joueur {@code name} est sorti de l'équipe d'un autre plugin chez ce joueur qui voit : il revient dans son équipe
     * SHTab (rien s'il n'en a pas en ce moment, ou si le paquet est ôté parce qu'une autre équipe le tient déjà).
     */
    public void rejoin(UUID viewerId, String name) {
        synchronized (lock) {
            Viewer v = viewers.get(viewerId);
            if (v == null) {
                return;
            }
            Subject s = null;
            for (Subject x : subjects.values()) {
                if (x.name.equals(name)) {
                    s = x;
                    break;
                }
            }
            if (s == null || !s.visible()) {
                return;
            }
            if (v.known.contains(s.team)) {
                send(v, new WrapperPlayServerTeams(s.team, WrapperPlayServerTeams.TeamMode.ADD_ENTITIES,
                        Optional.empty(), List.of(s.name)));
            } else {
                send(v, create(s));
                v.known.add(s.team);
            }
        }
    }

    /** Nom d'équipe actuel du joueur (null : aucun), pour le diagnostic. */
    public String teamOf(Player player) {
        synchronized (lock) {
            Subject s = subjects.get(player.getUniqueId());
            return s == null ? null : s.team;
        }
    }

    private Subject subject(Player player) {
        return subjects.computeIfAbsent(player.getUniqueId(), id -> new Subject(id, player.getName()));
    }

    /** Clé coupée à 15 caractères + la première lettre libre (A, B…). */
    private String allocate(String sortKey) {
        String base = sortKey.length() > 15 ? sortKey.substring(0, 15) : sortKey;
        for (char c = 'A'; c <= 'Z'; c++) {
            String name = base + c;
            if (taken.add(name)) {
                guard.own(name);
                return name;
            }
        }
        for (int i = 0; ; i++) {
            String name = base.substring(0, Math.min(base.length(), 12)) + i;
            if (taken.add(name)) {
                guard.own(name);
                return name;
            }
        }
    }

    private void createEverywhere(Subject s) {
        List<Viewer> all = new ArrayList<>(viewers.values());
        for (Viewer v : all) {
            send(v, create(s));
            v.known.add(s.team);
        }
    }

    private void removeEverywhere(Subject s) {
        if (s.team == null) {
            return;
        }
        for (Viewer v : viewers.values()) {
            if (v.known.remove(s.team)) {
                send(v, new WrapperPlayServerTeams(s.team, WrapperPlayServerTeams.TeamMode.REMOVE,
                        Optional.empty(), List.of()));
            }
        }
    }

    private WrapperPlayServerTeams create(Subject s) {
        return new WrapperPlayServerTeams(s.team, WrapperPlayServerTeams.TeamMode.CREATE, Optional.of(info(s)),
                List.of(s.name));
    }

    private WrapperPlayServerTeams.ScoreBoardTeamInfo info(Subject s) {
        Options o = options;
        return new WrapperPlayServerTeams.ScoreBoardTeamInfo(Component.text(s.team), s.prefix, s.suffix,
                o.invisibleNametags() ? WrapperPlayServerTeams.NameTagVisibility.NEVER : WrapperPlayServerTeams.NameTagVisibility.ALWAYS,
                o.collision() ? WrapperPlayServerTeams.CollisionRule.ALWAYS : WrapperPlayServerTeams.CollisionRule.NEVER,
                s.color,
                o.friendlyInvisibles() ? WrapperPlayServerTeams.OptionData.FRIENDLY_CAN_SEE_INVISIBLE : WrapperPlayServerTeams.OptionData.NONE);
    }

    private void send(Viewer v, PacketWrapper<?> packet) {
        try {
            PacketEvents.getAPI().getPlayerManager().sendPacket(v.player, packet);
            stats.packet(Stats.Kind.TEAM);
        } catch (RuntimeException ignored) {
            // joueur en train de partir
        }
    }
}
