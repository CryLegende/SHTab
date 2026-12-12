package org.Cry_Legende.sHTab.hooks;

import me.clip.placeholderapi.PlaceholderAPIPlugin;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.Cry_Legende.sHTab.engine.PlaceholderDef;
import org.bukkit.entity.Player;

/**
 * Seule classe qui touche à PlaceholderAPI pour lire une valeur : l'extension est appelée directement, comme le fait
 * PlaceholderAPI pour {@code %identifiant_paramètres%} (pas de nouvelle lecture du texte rendu).
 */
final class Papi {

    private Papi() {
    }

    /** Valeur, ou null si l'extension n'existe pas ou ne connaît pas ce placeholder. */
    static String request(Player player, PlaceholderDef def) {
        PlaceholderAPIPlugin plugin = PlaceholderAPIPlugin.getInstance();
        if (plugin == null) {
            return null;
        }
        PlaceholderExpansion expansion = plugin.getLocalExpansionManager().getExpansion(def.identifier);
        return expansion == null ? null : expansion.onRequest(player, def.params);
    }
}
