package org.Cry_Legende.sHTab.hooks;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.event.EventSubscription;
import net.luckperms.api.event.user.UserDataRecalculateEvent;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import net.luckperms.api.platform.PlayerAdapter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** Seule classe qui touche à LuckPerms : sans lui elle n'est jamais chargée. Données en cache de LuckPerms. */
final class LuckPermsSupport implements Perms {

    private final LuckPerms api;
    private final PlayerAdapter<Player> adapter;

    LuckPermsSupport() {
        this.api = LuckPermsProvider.get();
        this.adapter = api.getPlayerAdapter(Player.class);
    }

    @Override
    public boolean announcesChanges() {
        return true;
    }

    @Override
    public AutoCloseable onChange(Plugin plugin, Consumer<UUID> changed) {
        EventSubscription<UserDataRecalculateEvent> sub = api.getEventBus().subscribe(plugin,
                UserDataRecalculateEvent.class, e -> changed.accept(e.getUser().getUniqueId()));
        return sub::close;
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
