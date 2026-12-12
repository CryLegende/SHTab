package org.Cry_Legende.sHTab.player;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.score.ScoreFormat;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDisplayScoreboard;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerResetScore;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerScoreboardObjective;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerTeams;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUpdateScore;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.Cry_Legende.sHTab.Stats;
import org.Cry_Legende.sHTab.teams.PacketGuard;
import org.Cry_Legende.sHTab.text.Colors;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Optional;

/**
 * Tableau sur le côté de l'écran d'un joueur, par paquets. Toutes les lignes ont le score 0 et se suivent par le nom
 * de leur entrée ({@code §0§0}, {@code §0§1}…) : ajouter ou retirer une ligne ne renumérote rien.
 * <ul>
 *   <li>Clients 1.20.3 et plus : chaque entrée porte son texte (nom affiché) et le texte de droite des lignes
 *   {@code gauche||droite} à la place du score ; sans texte de droite, rien à la place du score.</li>
 *   <li>Clients plus anciens : chaque ligne a une équipe dont le préfixe porte le texte (gauche, une espace,
 *   droite) ; le jeu y montre ses chiffres rouges.</li>
 * </ul>
 * Seules les lignes qui changent partent ; le tableau n'est jamais recréé pour un changement de contenu.
 */
final class Sidebar {

    static final String OBJECTIVE = "shtab";
    /** Sépare le texte de gauche de celui de droite dans le rendu d'une ligne. */
    static final char SPLIT = '\u0001';
    private static final String HEX = "0123456789abcdef";

    private final Player player;
    private final boolean legacy;
    private final PacketGuard guard;
    private final Stats stats;
    private boolean miniMessage;
    /** Lu aussi par le fil réseau ({@link #redisplay}). */
    private volatile boolean shown;
    private String title;
    private String[] lines = new String[0];

    Sidebar(Player player, boolean legacy, PacketGuard guard, Stats stats) {
        this.player = player;
        this.legacy = legacy;
        this.guard = guard;
        this.stats = stats;
    }

    boolean shown() {
        return shown;
    }

    void miniMessage(boolean on) {
        this.miniMessage = on;
    }

    /** Affiche le tableau ou met à jour ce qui a changé. */
    void update(String titleRaw, String[] next) {
        if (!shown) {
            send(new WrapperPlayServerScoreboardObjective(OBJECTIVE, WrapperPlayServerScoreboardObjective.ObjectiveMode.CREATE,
                    component(titleRaw), WrapperPlayServerScoreboardObjective.RenderType.INTEGER, ScoreFormat.blankScore()));
            for (int i = 0; i < next.length; i++) {
                add(i, next[i]);
            }
            send(new WrapperPlayServerDisplayScoreboard(PacketGuard.SIDEBAR, OBJECTIVE));
            shown = true;
            title = titleRaw;
            lines = next.clone();
            guard.sidebar(player.getUniqueId(), this::redisplay);
            return;
        }
        if (!titleRaw.equals(title)) {
            send(new WrapperPlayServerScoreboardObjective(OBJECTIVE, WrapperPlayServerScoreboardObjective.ObjectiveMode.UPDATE,
                    component(titleRaw), WrapperPlayServerScoreboardObjective.RenderType.INTEGER, ScoreFormat.blankScore()));
            title = titleRaw;
        }
        int common = Math.min(lines.length, next.length);
        for (int i = 0; i < common; i++) {
            if (!next[i].equals(lines[i])) {
                change(i, next[i]);
            }
        }
        for (int i = common; i < next.length; i++) {
            add(i, next[i]);
        }
        for (int i = common; i < lines.length; i++) {
            remove(i);
        }
        lines = next.clone();
    }

    /** Retire le tableau (bascule, plus aucun tableau à montrer, arrêt). */
    void hide() {
        if (!shown) {
            return;
        }
        guard.sidebar(player.getUniqueId(), null);
        send(new WrapperPlayServerScoreboardObjective(OBJECTIVE, WrapperPlayServerScoreboardObjective.ObjectiveMode.REMOVE,
                Component.empty(), WrapperPlayServerScoreboardObjective.RenderType.INTEGER));
        if (legacy) {
            for (int i = 0; i < lines.length; i++) {
                send(new WrapperPlayServerTeams(team(i), WrapperPlayServerTeams.TeamMode.REMOVE, Optional.empty(), List.of()));
            }
        }
        shown = false;
        title = null;
        lines = new String[0];
    }

    /** Remet notre tableau sur le côté après le départ de celui d'un autre plugin. */
    private void redisplay() {
        if (shown) {
            send(new WrapperPlayServerDisplayScoreboard(PacketGuard.SIDEBAR, OBJECTIVE));
        }
    }

    private void add(int i, String raw) {
        if (legacy) {
            send(new WrapperPlayServerTeams(team(i), WrapperPlayServerTeams.TeamMode.CREATE, Optional.of(legacyInfo(raw)),
                    List.of(entry(i))));
            send(new WrapperPlayServerUpdateScore(entry(i), WrapperPlayServerUpdateScore.Action.CREATE_OR_UPDATE_ITEM,
                    OBJECTIVE, 0, null, null));
        } else {
            modern(i, raw);
        }
    }

    private void change(int i, String raw) {
        if (legacy) {
            send(new WrapperPlayServerTeams(team(i), WrapperPlayServerTeams.TeamMode.UPDATE, Optional.of(legacyInfo(raw)),
                    List.of()));
        } else {
            modern(i, raw);
        }
    }

    private void remove(int i) {
        send(new WrapperPlayServerResetScore(entry(i), OBJECTIVE));
        if (legacy) {
            send(new WrapperPlayServerTeams(team(i), WrapperPlayServerTeams.TeamMode.REMOVE, Optional.empty(), List.of()));
        }
    }

    private void modern(int i, String raw) {
        int split = raw.indexOf(SPLIT);
        Component left = component(split < 0 ? raw : raw.substring(0, split));
        ScoreFormat format = split < 0 ? ScoreFormat.blankScore() : ScoreFormat.fixedScore(component(raw.substring(split + 1)));
        send(new WrapperPlayServerUpdateScore(entry(i), WrapperPlayServerUpdateScore.Action.CREATE_OR_UPDATE_ITEM,
                OBJECTIVE, 0, left, format));
    }

    private WrapperPlayServerTeams.ScoreBoardTeamInfo legacyInfo(String raw) {
        int split = raw.indexOf(SPLIT);
        String text = split < 0 ? raw : raw.substring(0, split) + " " + raw.substring(split + 1);
        return new WrapperPlayServerTeams.ScoreBoardTeamInfo(Component.empty(), component(text), Component.empty(),
                WrapperPlayServerTeams.NameTagVisibility.ALWAYS, WrapperPlayServerTeams.CollisionRule.ALWAYS,
                NamedTextColor.WHITE, WrapperPlayServerTeams.OptionData.NONE);
    }

    private Component component(String raw) {
        return Colors.parse(raw, miniMessage);
    }

    /** Entrée invisible de la ligne {@code i} : deux codes couleur qui se suivent dans l'ordre des lignes. */
    static String entry(int i) {
        return "§" + HEX.charAt((i >> 4) & 15) + "§" + HEX.charAt(i & 15);
    }

    private static String team(int i) {
        return PacketGuard.LINE_TEAMS + i;
    }

    private void send(PacketWrapper<?> packet) {
        try {
            PacketEvents.getAPI().getPlayerManager().sendPacket(player, packet);
            stats.packet(Stats.Kind.SCOREBOARD);
        } catch (RuntimeException ignored) {
            // joueur en train de partir
        }
    }
}
