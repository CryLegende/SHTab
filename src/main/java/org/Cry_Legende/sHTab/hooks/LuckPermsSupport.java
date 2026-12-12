package org.Cry_Legende.sHTab.hooks;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import net.luckperms.api.platform.PlayerAdapter;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.List;

/** Seule classe qui touche à LuckPerms : sans lui elle n'est jamais chargée. Données en cache de LuckPerms. */
final class LuckPermsSupport implements Perms {

    private final PlayerAdapter<Player> adapter;

    LuckPermsSupport() {
        LuckPerms api = LuckPermsProvider.get();
        this.adapter = api.getPlayerAdapter(Player.class);
    }

    @Override
    public String prefix(Player player) {
        try {
            String prefix = adapter.getMetaData(player).getPrefix();
            return prefix == null ? "" : prefix;
        } catch (IllegalStateException e) {
            return "";
        }
    }

    @Override
    public String group(Player player, List<String> finding) {
        try {
            User user = adapter.getUser(player);
            if (!finding.isEmpty()) {
                Collection<Group> groups = user.getInheritedGroups(adapter.getQueryOptions(player));
                for (String f : finding) {
                    for (Group g : groups) {
                        if (g.getName().equalsIgnoreCase(f)) {
                            return g.getName();
                        }
                    }
                }
            }
            return user.getPrimaryGroup();
        } catch (IllegalStateException e) {
            return "default";
        }
    }
}
