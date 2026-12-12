package org.Cry_Legende.sHTab.hooks;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * {@code %shtab_scoreboard_visible%} et {@code %shtab_bossbar_visible%} : « Enabled » ou « Disabled » selon le choix
 * du joueur (les menus de réglages comparent à ces textes).
 */
public final class ShTabExpansion extends PlaceholderExpansion {

    private final String version;
    private final BiPredicate<UUID, String> visible;

    /** @param visible choix du joueur pour « scoreboard » ou « bossbar » */
    public ShTabExpansion(String version, BiPredicate<UUID, String> visible) {
        this.version = version;
        this.visible = visible;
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
        if (player == null) {
            return null;
        }
        return switch (params.toLowerCase(java.util.Locale.ROOT)) {
            case "scoreboard_visible" -> visible.test(player.getUniqueId(), "scoreboard") ? "Enabled" : "Disabled";
            case "bossbar_visible" -> visible.test(player.getUniqueId(), "bossbar") ? "Enabled" : "Disabled";
            default -> null;
        };
    }
}
