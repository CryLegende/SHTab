package org.Cry_Legende.sHTab.hooks;

import org.Cry_Legende.sHTab.engine.PlaceholderDef;
import org.Cry_Legende.sHTab.engine.Source;
import org.Cry_Legende.socle.ViaSupport;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.metadata.MetadataValue;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntSupplier;

/**
 * Accès aux plugins facultatifs (PlaceholderAPI, LuckPerms ou Vault, ViaVersion) et valeurs internes des placeholders.
 * Chaque plugin n'est touché que par sa propre classe, chargée seulement s'il est là. Les valeurs internes se lisent
 * depuis n'importe quel fil (rien qui parcourt les listes du serveur).
 */
public final class Hooks {

    private final boolean papi;
    private final boolean via;
    private final Perms perms;
    private final IntSupplier online;
    private final java.util.function.Supplier<org.Cry_Legende.sHTab.versions.VersionRange> versions;

    /**
     * @param online   joueurs connectés hors vanish ({@code %online%})
     * @param versions plage de versions acceptées ({@code %versions-min%}…)
     */
    public Hooks(IntSupplier online, java.util.function.Supplier<org.Cry_Legende.sHTab.versions.VersionRange> versions) {
        this.online = online;
        this.versions = versions;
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
            case ONLINE -> String.valueOf(online.getAsInt());
            case VERSIONS_MIN -> versions.get().min();
            case VERSIONS_MAX -> versions.get().max();
            case VERSIONS_MIN_SHORT -> versions.get().minShort();
            case VERSIONS_MAX_SHORT -> versions.get().maxShort();
            case VAULT_PREFIX -> perms.prefix(player);
            case GROUP -> perms.group(player, primaryGroups);
            case PERMISSION -> player.hasPermission(def.identifier) ? "true" : "false";
        };
    }

    /** Joueur caché (vanish) : métadonnée « vanished » posée par les plugins de vanish. */
    public static boolean vanished(Player p) {
        for (MetadataValue v : p.getMetadata("vanished")) {
            if (v.asBoolean()) {
                return true;
            }
        }
        return false;
    }
}
