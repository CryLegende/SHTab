package org.Cry_Legende.sHTab.player;

import org.Cry_Legende.sHTab.Stats;
import org.Cry_Legende.sHTab.config.Settings;
import org.Cry_Legende.sHTab.hooks.Hooks;
import org.Cry_Legende.sHTab.teams.PacketGuard;
import org.Cry_Legende.sHTab.teams.TeamManager;
import org.bukkit.entity.Player;

import java.util.logging.Logger;

/** Ce dont l'état d'un joueur a besoin du plugin. */
public interface Host {

    Settings settings();

    TeamManager teams();

    PacketGuard guard();

    Stats stats();

    Hooks hooks();

    Logger logger();

    /**
     * Tâche à faire sur le fil du joueur (au tick suivant), temps compté pour les fils du jeu. {@code retired} : le
     * joueur est parti avant.
     */
    void onPlayerThread(Player player, Runnable task, Runnable retired);
}
