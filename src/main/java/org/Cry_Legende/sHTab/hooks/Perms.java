package org.Cry_Legende.sHTab.hooks;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Préfixe et groupe principal d'un joueur : LuckPerms s'il est là, sinon Vault (lu par réflexion, aucune dépendance),
 * sinon rien (préfixe vide, groupe « default »).
 */
public interface Perms {

    /** Préfixe de discussion ({@code %vault-prefix%}). */
    String prefix(Player player);

    /**
     * Groupe principal : le premier groupe de {@code finding} que le joueur a (hérités compris), sinon son groupe
     * principal pour le gestionnaire de permissions.
     */
    String group(Player player, List<String> finding);

    /**
     * Prévient à chaque changement de groupe, préfixe ou permission d'un joueur (n'importe quel fil). Null : le
     * gestionnaire ne prévient pas, il faut relire régulièrement.
     */
    default AutoCloseable onChange(Plugin plugin, Consumer<UUID> changed) {
        return null;
    }

    /** Vrai si {@link #onChange} prévient vraiment de chaque changement. */
    default boolean announcesChanges() {
        return false;
    }

    static Perms detect() {
        if (Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) {
            try {
                return new LuckPermsSupport();
            } catch (RuntimeException | LinkageError ignored) {
                // LuckPerms présent mais son API ne répond pas : on tente Vault
            }
        }
        if (Bukkit.getPluginManager().isPluginEnabled("Vault")) {
            Perms vault = Vault.create();
            if (vault != null) {
                return vault;
            }
        }
        return new Perms() {
            @Override
            public String prefix(Player player) {
                return "";
            }

            @Override
            public String group(Player player, List<String> finding) {
                return "default";
            }
        };
    }

    /** Vault par réflexion : ses services s'il y en a. */
    final class Vault implements Perms {
        private final Object chat;
        private final Method chatPrefix;
        private final Object permission;
        private final Method primaryGroup;
        private final Method playerGroups;

        private Vault(Object chat, Method chatPrefix, Object permission, Method primaryGroup, Method playerGroups) {
            this.chat = chat;
            this.chatPrefix = chatPrefix;
            this.permission = permission;
            this.primaryGroup = primaryGroup;
            this.playerGroups = playerGroups;
        }

        static Perms create() {
            try {
                Object chat = provider("net.milkbowl.vault.chat.Chat");
                Object permission = provider("net.milkbowl.vault.permission.Permission");
                if (chat == null && permission == null) {
                    return null;
                }
                Method prefix = chat == null ? null : chat.getClass().getMethod("getPlayerPrefix", Player.class);
                Method primary = permission == null ? null : permission.getClass().getMethod("getPrimaryGroup", Player.class);
                Method groups = permission == null ? null : permission.getClass().getMethod("getPlayerGroups", Player.class);
                return new Vault(chat, prefix, permission, primary, groups);
            } catch (ReflectiveOperationException | RuntimeException e) {
                return null;
            }
        }

        private static Object provider(String className) throws ClassNotFoundException {
            Class<?> type = Class.forName(className);
            RegisteredServiceProvider<?> rsp = Bukkit.getServicesManager().getRegistration(type);
            return rsp == null ? null : rsp.getProvider();
        }

        @Override
        public String prefix(Player player) {
            if (chat == null) {
                return "";
            }
            try {
                Object p = chatPrefix.invoke(chat, player);
                return p == null ? "" : p.toString();
            } catch (ReflectiveOperationException e) {
                return "";
            }
        }

        @Override
        public String group(Player player, List<String> finding) {
            if (permission == null) {
                return "default";
            }
            try {
                if (!finding.isEmpty() && playerGroups.invoke(permission, player) instanceof String[] groups) {
                    for (String f : finding) {
                        for (String g : groups) {
                            if (g.equalsIgnoreCase(f)) {
                                return g;
                            }
                        }
                    }
                }
                Object g = primaryGroup.invoke(permission, player);
                return g == null ? "default" : g.toString();
            } catch (ReflectiveOperationException | RuntimeException e) {
                return "default";
            }
        }
    }
}
