package org.Cry_Legende.sHTab.api;

import org.bukkit.entity.Player;

/**
 * Ce que SHTab offre aux autres plugins.
 * <p>
 * Chaque joueur a sa propre équipe SHTab (tri de la liste, pseudo caché, couleur du contour). Un plugin qui veut ranger
 * des joueurs dans son équipe à lui (mini-jeu) appelle {@link #pauseTeams} avant : l'équipe SHTab du joueur est
 * retirée tout de suite chez tous les joueurs et n'est plus renvoyée, à personne, jusqu'à {@link #resumeTeams}.
 * Utilisable depuis n'importe quel fil.
 */
public interface SHTabAPI {

    /** L'API, ou null si SHTab n'est pas activé. */
    static SHTabAPI get() {
        return Holder.api;
    }

    /** Retire l'équipe SHTab du joueur chez tous et ne la renvoie plus. */
    void pauseTeams(Player player);

    /** Renvoie l'équipe SHTab du joueur à tous. */
    void resumeTeams(Player player);

    /** L'équipe SHTab du joueur est en pause. */
    boolean isTeamsPaused(Player player);

    /** Tenu par SHTab pendant qu'il est activé. */
    final class Holder {
        static volatile SHTabAPI api;

        private Holder() {
        }

        /** Réservé à SHTab. */
        public static void set(SHTabAPI value) {
            api = value;
        }
    }
}
