package org.Cry_Legende.sHTab.hooks;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * {@code %shtab_scoreboard_visible%} et {@code %shtab_bossbar_visible%} : « Enabled » ou « Disabled » selon le choix
 * du joueur (les menus de réglages comparent à ces textes) ; {@code %shtab_versions_min%},
 * {@code %shtab_versions_max%}, {@code %shtab_versions_min_short%}, {@code %shtab_versions_max_short%} : plage de
 * versions acceptées par le réseau.
 */
public final class ShTabExpansion extends PlaceholderExpansion {

    private final String version;
    private final BiPredicate<UUID, String> visible;
    private final java.util.function.Supplier<org.Cry_Legende.sHTab.versions.VersionRange> versions;

    /** @param visible choix du joueur pour « scoreboard » ou « bossbar » */
    public ShTabExpansion(String version, BiPredicate<UUID, String> visible,
                          java.util.function.Supplier<org.Cry_Legende.sHTab.versions.VersionRange> versions) {
        this.version = version;
        this.visible = visible;
        this.versions = versions;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "shtab";
    }

    @Override
    public @NotNull String getAuthor() {
        return "Cry_Legende";
    }

    @Override
    public @NotNull String getVersion() {
        return version;
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, @NotNull String params) {
        String key = params.toLowerCase(java.util.Locale.ROOT);
        if (key.startsWith("versions_")) {
            return versions.get().token(key.substring(9).replace('_', '-'));
        }
        if (player == null) {
            return null;
        }
        return switch (key) {
            case "scoreboard_visible" -> visible.test(player.getUniqueId(), "scoreboard") ? "Enabled" : "Disabled";
            case "bossbar_visible" -> visible.test(player.getUniqueId(), "bossbar") ? "Enabled" : "Disabled";
            default -> null;
        };
    }
}
