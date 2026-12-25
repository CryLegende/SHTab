package org.Cry_Legende.sHTab.config;

import org.Cry_Legende.sHTab.engine.Compiler;
import org.Cry_Legende.sHTab.engine.Condition;
import org.Cry_Legende.sHTab.engine.PlaceholderDef;
import org.Cry_Legende.sHTab.engine.Registry;
import org.Cry_Legende.sHTab.engine.Replacements;
import org.Cry_Legende.sHTab.engine.Template;
import org.Cry_Legende.sHTab.versions.VersionsProbe;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.Cry_Legende.sHTab.config.Yml.bool;
import static org.Cry_Legende.sHTab.config.Yml.number;
import static org.Cry_Legende.sHTab.config.Yml.section;
import static org.Cry_Legende.sHTab.config.Yml.string;
import static org.Cry_Legende.sHTab.config.Yml.strings;

/**
 * Lit {@code config.yml}, {@code groups.yml} et {@code animations.yml} (déjà en tables) et compile tout. Ce qui ne peut pas
 * marcher comme c'est écrit (option inconnue d'un tableau, animation inconnue, couleur de barre invalide…) va dans
 * {@link Settings#warnings}.
 */
public final class SettingsLoader {

    /** Sections de config.yml propres au serveur : jamais complétées par les exemples du jar. */
    public static final String[] CONTENT = {"header-footer.designs", "scoreboard.scoreboards", "bossbar.bars",
            "conditions", "placeholder-output-replacements", "placeholder-refresh-intervals"};

    /** Lignes d'un tableau que le jeu montre ; les suivantes ne s'affichent jamais. */
    private static final int BOARD_LINES = 15;
    private static final Set<String> BAR_COLORS = Set.of("PINK", "BLUE", "RED", "GREEN", "YELLOW", "PURPLE", "WHITE");
    private static final Set<String> BAR_STYLES = Set.of("PROGRESS", "NOTCHED_6", "NOTCHED_10", "NOTCHED_12", "NOTCHED_20");

    private SettingsLoader() {
    }

    /** Avec LuckPerms, groupe, préfixe et permissions sont relus à chaque changement annoncé, et au plus tard ainsi. */
    public static final long PERMISSION_EVENTS_INTERVAL = 10_000;

    public static Settings load(Map<String, Object> config, Map<String, Object> groupsFile, Map<String, Object> animationsFile) {
        return load(config, groupsFile, animationsFile, false);
    }

    /**
     * @param permissionEvents le gestionnaire de permissions prévient de chaque changement : groupe, préfixe et
     *                         permissions sont relus au plus tard toutes les {@link #PERMISSION_EVENTS_INTERVAL} ms
     */
    public static Settings load(Map<String, Object> config, Map<String, Object> groupsFile, Map<String, Object> animationsFile,
                                boolean permissionEvents) {
        List<String> warnings = new ArrayList<>();
        Settings s = new Settings();
        s.warnings = warnings;

        // Intervalles, placeholders globaux, remplacements : le registre en dépend
        Map<String, Object> refresh = section(config, "placeholder-refresh-intervals");
        long defaultInterval = orDefault(number(refresh, "default-refresh-interval"), 500L);
        Map<String, Long> intervals = new HashMap<>();
        if (refresh != null) {
            for (Map.Entry<String, Object> e : refresh.entrySet()) {
                if (e.getKey().equals("default-refresh-interval")) {
                    continue;
                }
                Long ms = number(refresh, e.getKey());
                if (ms == null) {
                    warnings.add("config.yml placeholder-refresh-intervals." + e.getKey() + " : pas un nombre de millisecondes");
                } else {
                    intervals.put(e.getKey(), ms);
                }
            }
        }
        long permissionInterval = orDefault(number(config, "permission-refresh-interval"), 1000L);
        if (permissionEvents) {
            permissionInterval = Math.max(permissionInterval, PERMISSION_EVENTS_INTERVAL);
        }
        Set<String> globals = new HashSet<>(strings(config, "global-placeholders"));
        Set<String> syncs = new HashSet<>(strings(config, "sync-placeholders"));
        for (String g : globals) {
            if (syncs.contains(g)) {
                warnings.add("config.yml global-placeholders : " + g + " est aussi dans sync-placeholders, lu par joueur sur son fil");
            }
        }
        long threads = orDefault(number(config, "refresh-threads"), 1L);
        if (threads < 1 || threads > 4) {
            warnings.add("config.yml refresh-threads : " + threads + " hors de 1 à 4, " + Math.max(1, Math.min(4, threads)) + " retenu");
        }
        s.refreshThreads = (int) Math.max(1, Math.min(4, threads));
        Map<String, Object> vs = section(config, "versions");
        VersionsProbe.Options usual = VersionsProbe.Options.DEFAULTS;
        long minutes = orDefault(number(vs, "interval-minutes"), usual.intervalMinutes());
        long timeout = orDefault(number(vs, "timeout-milliseconds"), usual.timeoutMillis());
        s.versions = new VersionsProbe.Options(string(vs, "source", usual.source()),
                (int) Math.max(1, Math.min(1440, minutes)), (int) Math.max(200, Math.min(30000, timeout)),
                string(vs, "fallback-min", usual.fallbackMin()), string(vs, "fallback-max", usual.fallbackMax()));
        Map<String, Replacements> replacements = new HashMap<>();
        Map<String, Object> outputs = section(config, "placeholder-output-replacements");
        if (outputs != null) {
            for (String placeholder : outputs.keySet()) {
                Map<String, Object> m = section(outputs, placeholder);
                if (m == null) {
                    warnings.add("config.yml placeholder-output-replacements." + placeholder + " : pas une liste valeur → texte");
                    continue;
                }
                Map<String, String> raw = new LinkedHashMap<>();
                for (Map.Entry<String, Object> e : m.entrySet()) {
                    raw.put(e.getKey(), e.getValue() == null ? "" : String.valueOf(e.getValue()));
                }
                Replacements r = Replacements.of(raw);
                if (r != null) {
                    replacements.put(placeholder, r);
                }
            }
        }
        Registry registry = new Registry(defaultInterval, permissionInterval, intervals, globals, syncs, replacements);
        Compiler compiler = new Compiler(registry, warnings);
        s.registry = registry;
        s.player = registry.placeholder("%player%");
        s.world = registry.placeholder("%world%");
        s.group = registry.placeholder("%group%");
        s.online = registry.placeholder("%online%");
        s.primaryGroups = strings(config, "primary-group-finding-list");
        s.miniMessage = bool(section(config, "components"), "minimessage-support", true);

        // Animations puis conditions : les textes de tout le reste les citent
        Map<String, Compiler.AnimationSource> animations = new LinkedHashMap<>();
        if (animationsFile != null) {
            for (String name : animationsFile.keySet()) {
                Map<String, Object> a = section(animationsFile, name);
                if (a == null) {
                    warnings.add("animations.yml " + name + " : pas une animation (change-interval, texts)");
                    continue;
                }
                known(warnings, "animations.yml " + name, a, "change-interval", "texts");
                Long interval = number(a, "change-interval");
                if (interval == null || interval <= 0) {
                    warnings.add("animations.yml " + name + ".change-interval : manquant ou invalide, 1000 ms");
                    interval = 1000L;
                }
                List<String> texts = strings(a, "texts");
                if (texts.isEmpty()) {
                    warnings.add("animations.yml " + name + ".texts : aucune image");
                }
                animations.put(name, new Compiler.AnimationSource(interval, texts));
            }
        }
        compiler.animations(animations);
        s.animationCount = compiler.animationCount();

        Map<String, Compiler.ConditionSource> conditions = new LinkedHashMap<>();
        Map<String, Object> conditionSection = section(config, "conditions");
        if (conditionSection != null) {
            for (String name : conditionSection.keySet()) {
                Map<String, Object> c = section(conditionSection, name);
                if (c == null) {
                    warnings.add("config.yml conditions." + name + " : pas une condition");
                    continue;
                }
                known(warnings, "config.yml conditions." + name, c, "conditions", "type", "true", "false");
                String type = string(c, "type", "AND").trim().toUpperCase(Locale.ROOT);
                if (!type.equals("AND") && !type.equals("OR")) {
                    warnings.add("config.yml conditions." + name + ".type : « " + type + " » (AND ou OR), AND retenu");
                }
                conditions.put(name, new Compiler.ConditionSource(strings(c, "conditions"), type.equals("OR"),
                        string(c, "true", null), string(c, "false", null)));
            }
        }
        compiler.conditions(conditions);
        compiler.compileAllConditions();

        loadHeaderFooter(s, compiler, section(config, "header-footer"));
        loadTabNames(s, compiler, section(config, "tablist-name-formatting"), groupsFile);
        loadTeams(s, compiler, section(config, "scoreboard-teams"));
        loadBars(s, compiler, section(config, "bossbar"));
        loadScoreboard(s, compiler, section(config, "scoreboard"));

        registry.freeze();
        return s;
    }

    private static long orDefault(Long v, long def) {
        return v == null ? def : v;
    }

    /**
     * Dit les options d'une entrée que personne ne lit : une faute dans {@code display-condition}, et un tableau réservé à
     * quelques-uns s'affiche chez tout le monde.
     */
    private static void known(List<String> warnings, String where, Map<String, Object> entry, String... options) {
        for (String key : entry.keySet()) {
            if (!List.of(options).contains(key)) {
                warnings.add(where + "." + key + " : option inconnue (" + String.join(", ", options) + ")");
            }
        }
    }

    /** Entrée d'une liste de designs, de barres ou de tableaux ; null, avec un avertissement, si ce n'est pas une section. */
    private static Map<String, Object> entry(List<String> warnings, String where, Map<String, Object> list, String name, String... options) {
        Map<String, Object> m = section(list, name);
        if (m == null) {
            warnings.add(where + " : pas une section (" + String.join(", ", options) + ")");
        } else {
            known(warnings, where, m, options);
        }
        return m;
    }

    private static void loadHeaderFooter(Settings s, Compiler compiler, Map<String, Object> hf) {
        s.headerFooter = bool(hf, "enabled", false);
        s.designs = new ArrayList<>();
        Map<String, Object> designs = section(hf, "designs");
        if (designs == null) {
            return;
        }
        for (String name : designs.keySet()) {
            String where = "config.yml header-footer.designs." + name;
            Map<String, Object> d = entry(s.warnings, where, designs, name, "display-condition", "header", "footer");
            if (d == null) {
                continue;
            }
            s.designs.add(new Settings.Design(name,
                    compiler.display(string(d, "display-condition", null), where + ".display-condition"),
                    fixedText(s, compiler, d, "header", where), fixedText(s, compiler, d, "footer", where)));
        }
    }

    /** En-tête ou pied : une animation y renverrait les deux, en entier, à chaque joueur et à chaque image. */
    private static Template fixedText(Settings s, Compiler compiler, Map<String, Object> design, String key, String where) {
        String text = String.join("\n", strings(design, key));
        if (text.contains("%animation:")) {
            s.warnings.add(where + "." + key + " : une animation ici renvoie tout l'en-tête et tout le pied à chaque joueur, à chaque"
                    + " image. Mettez un texte fixe");
        }
        return compiler.text(text, where + "." + key);
    }

    private static void loadTabNames(Settings s, Compiler compiler, Map<String, Object> tl, Map<String, Object> groupsFile) {
        s.tabNames = bool(tl, "enabled", false);
        s.tabNamesDisabled = compiler.display(string(tl, "disable-condition", null),
                "config.yml tablist-name-formatting.disable-condition");
        s.tabRightWidth = Math.toIntExact(Math.clamp(orDefault(number(tl, "right-width"), 193L), 40L, 400L));
        s.tabRightMaxPlayers = Math.toIntExact(Math.clamp(orDefault(number(tl, "right-max-players"), 40L), 0L, 1000L));
        Groups.Props defaults = null;
        Map<String, Groups.Props> byGroup = new HashMap<>();
        Map<String, Map<String, Groups.Props>> perWorld = new HashMap<>();
        if (groupsFile != null) {
            for (String key : groupsFile.keySet()) {
                Map<String, Object> m = section(groupsFile, key);
                if (m == null) {
                    s.warnings.add("groups.yml " + key + " : pas une section (" + String.join(", ", PROPS) + ")");
                    continue;
                }
                if (key.equalsIgnoreCase("per-world")) {
                    for (String world : m.keySet()) {
                        Map<String, Object> wm = section(m, world);
                        if (wm == null) {
                            s.warnings.add("groups.yml per-world." + world + " : pas une liste de groupes");
                            continue;
                        }
                        Map<String, Groups.Props> inWorld = new HashMap<>();
                        for (String g : wm.keySet()) {
                            String where = "groups.yml per-world." + world + "." + g;
                            Map<String, Object> gm = entry(s.warnings, where, wm, g, PROPS);
                            if (gm != null) {
                                inWorld.put(g.toLowerCase(Locale.ROOT), props(compiler, gm, where));
                            }
                        }
                        perWorld.put(world, inWorld);
                    }
                } else {
                    known(s.warnings, "groups.yml " + key, m, PROPS);
                    Groups.Props props = props(compiler, m, "groups.yml " + key);
                    if (key.equalsIgnoreCase("_DEFAULT_")) {
                        defaults = props;
                    } else {
                        byGroup.put(key.toLowerCase(Locale.ROOT), props);
                    }
                }
            }
        }
        s.groups = new Groups(defaults, byGroup, perWorld);
    }

    private static final String[] PROPS = Arrays.stream(Groups.Prop.values()).map(p -> p.key).toArray(String[]::new);

    private static Groups.Props props(Compiler compiler, Map<String, Object> m, String where) {
        Template[] values = new Template[Groups.Prop.values().length];
        for (Groups.Prop p : Groups.Prop.values()) {
            String text = string(m, p.key, null);
            if (text != null) {
                values[p.ordinal()] = compiler.text(text, where + "." + p.key);
            }
        }
        return new Groups.Props(values);
    }

    private static void loadTeams(Settings s, Compiler compiler, Map<String, Object> t) {
        s.teams = bool(t, "enabled", false);
        s.invisibleNametags = bool(t, "invisible-nametags", false);
        s.collision = bool(t, "enable-collision", true);
        s.friendlyInvisibles = bool(t, "can-see-friendly-invisibles", false);
        boolean caseSensitive = bool(t, "case-sensitive-sorting", true);
        s.teamsDisabled = compiler.display(string(t, "disable-condition", null), "config.yml scoreboard-teams.disable-condition");
        s.neverYieldTeams = t != null && t.containsKey("never-yield-to-teams")
                ? strings(t, "never-yield-to-teams") : List.of("collideRule_");
        s.sorting = new ArrayList<>();
        Registry registry = compiler.registry();
        for (String type : strings(t, "sorting-types")) {
            String where = "config.yml scoreboard-teams.sorting-types « " + type + " »";
            int colon = type.indexOf(':');
            String kind = (colon < 0 ? type : type.substring(0, colon)).trim().toUpperCase(Locale.ROOT);
            String arg = colon < 0 ? "" : type.substring(colon + 1).trim();
            switch (kind) {
                case "GROUPS" -> {
                    Map<String, Integer> ranks = new HashMap<>();
                    String[] entries = arg.split(",");
                    for (int i = 0; i < entries.length; i++) {
                        for (String alt : entries[i].split("\\|")) {
                            if (!alt.isBlank()) {
                                ranks.putIfAbsent(alt.trim().toLowerCase(Locale.ROOT), i);
                            }
                        }
                    }
                    s.sorting.add(new Settings.GroupSorting(s.group, ranks, entries.length));
                }
                case "PERMISSIONS" -> {
                    List<PlaceholderDef> nodes = new ArrayList<>();
                    for (String node : arg.split(",")) {
                        if (!node.isBlank()) {
                            nodes.add(registry.permission(node.trim()));
                        }
                    }
                    s.sorting.add(new Settings.PermissionSorting(nodes));
                }
                case "PLACEHOLDER_A_TO_Z" -> s.sorting.add(new Settings.AlphabeticalSorting(compiler.text(arg, where), caseSensitive));
                default -> s.warnings.add(where + " : type de tri non pris en charge (GROUPS, PERMISSIONS, PLACEHOLDER_A_TO_Z)");
            }
        }
    }

    private static void loadBars(Settings s, Compiler compiler, Map<String, Object> b) {
        s.bars = bool(b, "enabled", false);
        s.barsRemembered = bool(b, "remember-toggle-choice", true);
        s.barsHiddenByDefault = bool(b, "hidden-by-default", false);
        s.barList = new ArrayList<>();
        Map<String, Object> bars = section(b, "bars");
        if (bars == null) {
            return;
        }
        for (String name : bars.keySet()) {
            String where = "config.yml bossbar.bars." + name;
            Map<String, Object> m = entry(s.warnings, where, bars, name,
                    "style", "color", "progress", "text", "display-condition", "announcement-bar");
            if (m == null) {
                continue;
            }
            Template style = compiler.text(string(m, "style", "PROGRESS"), where + ".style");
            Template color = compiler.text(string(m, "color", "PURPLE"), where + ".color");
            checkFixed(s, style, BAR_STYLES, where + ".style");
            checkFixed(s, color, BAR_COLORS, where + ".color");
            s.barList.add(new Settings.Bar(name, style, color,
                    compiler.text(string(m, "progress", "100"), where + ".progress"),
                    compiler.text(string(m, "text", ""), where + ".text"),
                    compiler.display(string(m, "display-condition", null), where + ".display-condition"),
                    bool(m, "announcement-bar", false)));
        }
    }

    /** Valeur écrite en dur (sans placeholder) hors de la liste permise : signalée tout de suite. */
    private static void checkFixed(Settings s, Template t, Set<String> allowed, String where) {
        String fixed = t.literal();
        if (fixed != null && !allowed.contains(fixed.trim().toUpperCase(Locale.ROOT))) {
            s.warnings.add(where + " : « " + fixed + " » inconnu (" + String.join(", ", allowed) + ")");
        }
    }

    private static void loadScoreboard(Settings s, Compiler compiler, Map<String, Object> sb) {
        s.scoreboard = bool(sb, "enabled", false);
        s.scoreboardRemembered = bool(sb, "remember-toggle-choice", true);
        s.scoreboardHiddenByDefault = bool(sb, "hidden-by-default", false);
        s.scoreboardJoinDelay = Math.max(0, orDefault(number(sb, "delay-on-join-milliseconds"), 0L));
        s.boards = new ArrayList<>();
        Map<String, Object> boards = section(sb, "scoreboards");
        if (boards == null) {
            return;
        }
        for (String name : boards.keySet()) {
            String where = "config.yml scoreboard.scoreboards." + name;
            Map<String, Object> m = entry(s.warnings, where, boards, name, "title", "lines", "display-condition");
            if (m == null) {
                continue;
            }
            List<Settings.Line> lines = new ArrayList<>();
            List<String> raw = strings(m, "lines");
            if (raw.size() > BOARD_LINES) {
                s.warnings.add(where + ".lines : " + raw.size() + " lignes, le jeu ne montre que les " + BOARD_LINES + " premières");
            }
            for (int i = 0; i < raw.size(); i++) {
                String line = raw.get(i);
                int split = line.indexOf("||");
                String at = where + ".lines #" + (i + 1);
                lines.add(split < 0
                        ? new Settings.Line(compiler.text(line, at), null)
                        : new Settings.Line(compiler.text(line.substring(0, split), at),
                        compiler.text(line.substring(split + 2), at)));
            }
            Condition condition = compiler.display(string(m, "display-condition", null), where + ".display-condition");
            s.boards.add(new Settings.Board(name, condition, compiler.text(string(m, "title", ""), where + ".title"),
                    List.copyOf(lines)));
        }
    }
}
