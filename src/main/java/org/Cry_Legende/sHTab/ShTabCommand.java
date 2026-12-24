package org.Cry_Legende.sHTab;

import org.Cry_Legende.sHTab.data.Toggles;
import org.Cry_Legende.sHTab.player.PlayerState;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * {@code /shtab reload | scoreboard <on|off|toggle> [joueur] [-s] | bossbar <on|off|toggle> [joueur] [-s] | stats [placeholders]}.
 * Tout marche depuis la console ; sans argument, rappelle les sous-commandes permises.
 */
final class ShTabCommand implements TabExecutor {

    private static final String[] SUBCOMMANDS = {"reload", "scoreboard", "bossbar", "stats"};

    private final SHTab plugin;

    ShTabCommand(SHTab plugin) {
        this.plugin = plugin;
    }

    private static boolean allowed(CommandSender sender, String sub) {
        return sender.hasPermission("shtab.admin." + sub);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, String[] args) {
        Messages m = plugin.messages();
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (!List.of(SUBCOMMANDS).contains(sub)) {
            usage(sender);
            return true;
        }
        if (!allowed(sender, sub)) {
            m.send(sender, "no-permission");
            return true;
        }
        switch (sub) {
            case "reload" -> {
                String[] error = plugin.reload(sender);
                if (error == null) {
                    plugin.messages().send(sender, "reload-success");
                } else {
                    plugin.messages().send(sender, "reload-fail-file", "file", error[0], "error", error[1]);
                }
            }
            case "scoreboard" -> toggle(sender, args, Toggles.Feature.SCOREBOARD);
            case "bossbar" -> toggle(sender, args, Toggles.Feature.BOSSBAR);
            default -> {
                if (args.length >= 2 && args[1].equalsIgnoreCase("placeholders")) {
                    placeholders(sender);
                } else {
                    stats(sender);
                }
            }
        }
        return true;
    }

    private void usage(CommandSender sender) {
        List<String> mine = new ArrayList<>();
        for (String s : SUBCOMMANDS) {
            if (allowed(sender, s)) {
                mine.add(s);
            }
        }
        if (mine.isEmpty()) {
            plugin.messages().send(sender, "no-permission");
        } else {
            plugin.messages().send(sender, "usage", "subcommands", String.join("|", mine));
        }
    }

    private void toggle(CommandSender sender, String[] args, Toggles.Feature feature) {
        Messages m = plugin.messages();
        String key = feature == Toggles.Feature.SCOREBOARD ? "scoreboard" : "bossbar";
        Boolean wanted = null;
        String name = null;
        boolean silent = false;
        boolean valid = args.length >= 2;
        for (int i = 1; i < args.length; i++) {
            String a = args[i];
            if (a.equalsIgnoreCase("-s")) {
                silent = true;
            } else if (i == 1) {
                switch (a.toLowerCase(Locale.ROOT)) {
                    case "on" -> wanted = true;
                    case "off" -> wanted = false;
                    case "toggle" -> wanted = null;
                    default -> valid = false;
                }
            } else if (name == null) {
                name = a;
            }
        }
        if (!valid) {
            m.send(sender, "toggle-usage", "feature", key);
            return;
        }
        Player target;
        if (name != null) {
            target = Bukkit.getPlayerExact(name);
            if (target == null) {
                m.send(sender, "player-not-online", "player", name);
                return;
            }
        } else if (sender instanceof Player p) {
            target = p;
        } else {
            m.send(sender, "toggle-usage", "feature", key);
            return;
        }
        boolean on = plugin.toggle(target, feature, wanted);
        if (!silent) {
            m.send(target, key + "-toggle-" + (on ? "on" : "off"));
            if (sender instanceof Player && sender != target) {
                m.send(sender, "toggle-other", "player", target.getName(), "feature", key, "state", on ? "on" : "off");
            }
        }
    }

    private void stats(CommandSender sender) {
        Stats.Window w = plugin.stats().take();
        int players = Math.max(1, plugin.states().size());
        int legacy = 0;
        for (PlayerState s : plugin.states()) {
            if (s.legacy()) {
                legacy++;
            }
        }
        double perPlayerSecond = w.seconds() * players;
        long[] p = w.packets();
        Messages m = plugin.messages();
        m.send(sender, "stats",
                "players", String.valueOf(plugin.states().size()),
                "legacy", String.valueOf(legacy),
                "seconds", String.format(Locale.ROOT, "%.0f", w.seconds()),
                "threads", String.valueOf(plugin.refreshThreads()),
                "us", String.format(Locale.ROOT, "%.1f", w.nanos() / 1000.0 / perPlayerSecond),
                "placeholders", String.format(Locale.ROOT, "%.1f", w.evaluationNanos() / 1000.0 / perPlayerSecond),
                "load200", String.format(Locale.ROOT, "%.1f", w.nanos() / 1e9 / perPlayerSecond * 200 * 100 / plugin.refreshThreads()),
                "game", String.format(Locale.ROOT, "%.1f", w.gameNanos() / 1000.0 / perPlayerSecond),
                "game200", String.format(Locale.ROOT, "%.3f", w.gameNanos() / 1e6 / perPlayerSecond * 200 / 20),
                "packets", String.format(Locale.ROOT, "%.2f", w.packetTotal() / perPlayerSecond),
                "passes", String.format(Locale.ROOT, "%.2f", w.passes() / perPlayerSecond),
                "evaluations", String.format(Locale.ROOT, "%.1f", w.evaluations() / perPlayerSecond));
        m.send(sender, "stats-packets",
                "header", rate(p[Stats.Kind.HEADER_FOOTER.ordinal()], perPlayerSecond),
                "names", rate(p[Stats.Kind.TAB_NAME.ordinal()], perPlayerSecond),
                "teams", rate(p[Stats.Kind.TEAM.ordinal()], perPlayerSecond),
                "scoreboard", rate(p[Stats.Kind.SCOREBOARD.ordinal()], perPlayerSecond),
                "bossbar", rate(p[Stats.Kind.BOSSBAR.ordinal()], perPlayerSecond),
                "stripped", String.valueOf(plugin.strippedCount()),
                "rejoined", String.valueOf(plugin.rejoinedCount()));
    }

    /** Les placeholders qui coûtent le plus depuis l'appel précédent (lectures, µs par lecture, total). */
    private void placeholders(CommandSender sender) {
        Messages m = plugin.messages();
        List<long[]> rows = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (org.Cry_Legende.sHTab.engine.PlaceholderDef d : plugin.settings().registry.defs()) {
            long n = d.reads.sumThenReset();
            long ns = d.readNanos.sumThenReset();
            if (n > 0) {
                rows.add(new long[]{ns, n, names.size()});
                names.add(d.text);
            }
        }
        rows.sort((a, b) -> Long.compare(b[0], a[0]));
        m.send(sender, "stats-placeholders-header");
        for (int i = 0; i < Math.min(12, rows.size()); i++) {
            long[] r = rows.get(i);
            m.send(sender, "stats-placeholders-line",
                    "placeholder", names.get((int) r[2]),
                    "reads", String.valueOf(r[1]),
                    "each", String.format(Locale.ROOT, "%.1f", r[0] / 1000.0 / r[1]),
                    "total", String.format(Locale.ROOT, "%.1f", r[0] / 1e6));
        }
    }

    private static String rate(long n, double perPlayerSecond) {
        return String.format(Locale.ROOT, "%.2f", n / perPlayerSecond);
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : SUBCOMMANDS) {
                if (allowed(sender, s) && s.startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    out.add(s);
                }
            }
            return out;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("stats") && args.length == 2 && allowed(sender, sub) && "placeholders".startsWith(args[1].toLowerCase(Locale.ROOT))) {
            out.add("placeholders");
            return out;
        }
        if (!(sub.equals("scoreboard") || sub.equals("bossbar")) || !allowed(sender, sub)) {
            return out;
        }
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            for (String s : List.of("on", "off", "toggle")) {
                if (s.startsWith(last)) {
                    out.add(s);
                }
            }
        } else if (args.length == 3) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(last)) {
                    out.add(p.getName());
                }
            }
        } else if (args.length == 4 && "-s".startsWith(last)) {
            out.add("-s");
        }
        return out;
    }
}
