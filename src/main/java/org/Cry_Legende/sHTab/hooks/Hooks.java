package org.Cry_Legende.sHTab.hooks;

import org.Cry_Legende.sHTab.engine.PlaceholderDef;
import org.Cry_Legende.sHTab.engine.Source;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.metadata.MetadataValue;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Accès aux plugins facultatifs (PlaceholderAPI, LuckPerms ou Vault, ViaVersion) et valeurs internes des placeholders.
 * Chaque plugin n'est touché que par sa propre classe, chargée seulement s'il est là.
 */
public final class Hooks {

    private final boolean papi;
    private final boolean via;
    private final Perms perms;

    public Hooks() {
        this.papi = Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI");
        this.via = Bukkit.getPluginManager().isPluginEnabled("ViaVersion");
        this.perms = Perms.detect();
    }

    public boolean placeholderApi() {
        return papi;
    }

    /** Le gestionnaire de permissions prévient de chaque changement (LuckPerms) : pas besoin de relire souvent. */
    public boolean permissionEvents() {
        return perms.announcesChanges();
    }

    /** Abonnement aux changements de groupe, préfixe ou permission ; null sans LuckPerms. */
    public AutoCloseable onPermissionChange(Plugin plugin, Consumer<UUID> changed) {
        return perms.onChange(plugin, changed);
    }

    /** Version de protocole du client (ViaVersion), -1 inconnue : même version que le serveur. */
    public int protocol(Player player) {
        return via ? ViaSupport.protocol(player) : -1;
    }

    /** Valeurs des placeholders pour ce joueur, lues sur son fil. */
    public Source source(Player player, List<String> primaryGroups) {
        return def -> resolve(player, def, primaryGroups);
    }

    private String resolve(Player player, PlaceholderDef def, List<String> primaryGroups) {
        return switch (def.kind) {
            case PAPI -> papi ? Papi.request(player, def) : null;
            case PLAYER -> player.getName();
            case WORLD -> player.getWorld().getName();
            case HEALTH -> String.valueOf((int) Math.ceil(player.getHealth()));
            case ONLINE -> String.valueOf(online());
            case VAULT_PREFIX -> perms.prefix(player);
            case GROUP -> perms.group(player, primaryGroups);
            case PERMISSION -> player.hasPermission(def.identifier) ? "true" : "false";
        };
    }

    /** Joueurs connectés, ceux qui sont cachés (vanish) exceptés. */
    public static int online() {
        int n = 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!vanished(p)) {
                n++;
            }
        }
        return n;
    }

    private static boolean vanished(Player p) {
        for (MetadataValue v : p.getMetadata("vanished")) {
            if (v.asBoolean()) {
                return true;
            }
        }
        return false;
    }
}
