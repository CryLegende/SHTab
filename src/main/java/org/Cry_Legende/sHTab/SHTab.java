package org.Cry_Legende.sHTab;

import com.github.retrooper.packetevents.PacketEvents;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.Cry_Legende.sHTab.api.SHTabAPI;
import org.Cry_Legende.socle.FichierConfig;
import org.Cry_Legende.socle.FichierYaml;
import org.Cry_Legende.socle.Socle;
import org.Cry_Legende.sHTab.config.Settings;
import org.Cry_Legende.sHTab.config.SettingsLoader;
import org.Cry_Legende.sHTab.config.Yml;
import org.Cry_Legende.sHTab.data.Toggles;
import org.Cry_Legende.sHTab.hooks.Hooks;
import org.Cry_Legende.sHTab.hooks.ShTabExpansion;
import org.Cry_Legende.sHTab.player.Host;
import org.Cry_Legende.sHTab.player.PlayerState;
import org.Cry_Legende.sHTab.teams.PacketGuard;
import org.Cry_Legende.sHTab.teams.TeamManager;
import org.Cry_Legende.sHTab.versions.VersionsProbe;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Liste des joueurs (en-tête, pied, noms, tri par équipes), tableau sur le côté de l'écran et barres de boss.
 * <p>
 * Les fils de SHTab ({@link Refresher}) regardent quels joueurs ont un texte qui peut avoir changé (fin d'intervalle
 * d'un placeholder, image suivante d'une animation) et font leur passage, hors des fils du jeu. Rien n'est fait pour un
 * joueur dont rien ne peut changer. Seuls le nom dans la liste et les placeholders de {@code sync-placeholders}
 * passent par le fil du joueur.
 */
public final class SHTab extends JavaPlugin implements Host, Listener, SHTabAPI {

    /** Erreur de lecture d'un fichier : le fichier et la raison (avec la ligne pour le YAML). */
    static final class ConfigError extends Exception {
        final String file;

        ConfigError(String file, String message) {
            super(message);
            this.file = file;
        }
    }

    private volatile Settings settings;
    private volatile Messages messages;
    private Hooks hooks;
    private Stats stats;
    private PacketGuard guard;
    private TeamManager teams;
    private Toggles toggles;
    private final Map<UUID, PlayerState> states = new ConcurrentHashMap<>();
    private final AtomicInteger slots = new AtomicInteger();
    private final AtomicLong stripped = new AtomicLong();
    private final AtomicLong rejoined = new AtomicLong();
    private Refresher refresher;
    private ShTabExpansion expansion;
    private AutoCloseable permissionEvents;
    private volatile long lastPassError;
    private VersionsProbe versionsProbe;

    @Override
    public void onEnable() {
        Socle.demarrer(this);
        stats = new Stats();
        versionsProbe = new VersionsProbe(VersionsProbe.Options.DEFAULTS, m -> getLogger().info(m), m -> getLogger().warning(m));
        hooks = new Hooks(this::onlineCount, versionsProbe::range);
        settings = startSettings();
        versionsProbe.start(settings.versions);
        try {
            messages = loadMessages();
        } catch (ConfigError e) {
            getLogger().severe(e.file + " illisible, textes du jar utilisés : " + e.getMessage());
            messages = jarMessages();
        }
        logWarnings(settings);

        guard = new PacketGuard(PlayerState.OBJECTIVE, line -> stripped.incrementAndGet(), this::released);
        guard.neverYield(settings.neverYieldTeams);
        PacketEvents.getAPI().getEventManager().registerListener(guard);
        teams = new TeamManager(guard, stats, options(settings));

        toggles = new Toggles(getDataFolder(), getLogger());
        toggles.load();

        SHTabAPI.Holder.set(this);
        getServer().getPluginManager().registerEvents(this, this);
        PluginCommand command = getCommand("shtab");
        if (command != null) {
            ShTabCommand executor = new ShTabCommand(this);
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        }
        if (hooks.placeholderApi()) {
            expansion = new ShTabExpansion(getPluginMeta().getVersion(), this::visible, versionsProbe::range);
            expansion.register();
        }
        try {
            permissionEvents = hooks.onPermissionChange(this, id -> {
                PlayerState s = states.get(id);
                if (s != null) {
                    s.permissionsChanged();
                }
            });
        } catch (RuntimeException | LinkageError e) {
            getLogger().warning("LuckPerms ne prévient pas de ses changements, grades et préfixes sont relus toutes les 10 secondes : " + e);
        }
        refresher = new Refresher(settings.refreshThreads, states.values(), this::runPass, this::refresherFailure);
        for (Player p : Bukkit.getOnlinePlayers()) {
            join(p);
        }
    }

    @Override
    public void onDisable() {
        if (versionsProbe != null) {
            versionsProbe.stop();
        }
        if (refresher != null) {
            refresher.stop();
        }
        if (permissionEvents != null) {
            try {
                permissionEvents.close();
            } catch (Exception ignored) {
                // abonnement déjà fermé
            }
        }
        SHTabAPI.Holder.set(null);
        boolean stopping = Bukkit.isStopping();
        for (PlayerState s : states.values()) {
            s.dead = true;
            if (!stopping) {
                try {
                    s.clear();
                } catch (RuntimeException ignored) {
                    // joueur en train de partir
                }
            }
        }
        if (teams != null) {
            teams.clear(!stopping);
        }
        states.clear();
        if (guard != null) {
            PacketEvents.getAPI().getEventManager().unregisterListener(guard);
        }
        if (expansion != null) {
            expansion.unregister();
        }
        if (toggles != null) {
            toggles.save();
        }
    }

    // ------------------------------------------------------------------ fichiers

    private Settings loadSettings() throws ConfigError {
        // config.yml complété et vérifié par le socle, puis relu brut : le chargeur de Bukkit couperait ses clés aux points
        load("config.yml", SettingsLoader.CONTENT);
        return SettingsLoader.load(read("config.yml"), read("groups.yml"), read("animations.yml"), hooks.permissionEvents());
    }

    /** Au démarrage : sans config.yml rien n'est affiché ; sans groups.yml ou animations.yml, tout le reste l'est. */
    private Settings startSettings() {
        try {
            load("config.yml", SettingsLoader.CONTENT);
            return SettingsLoader.load(read("config.yml"), readOrNothing("groups.yml"), readOrNothing("animations.yml"), hooks.permissionEvents());
        } catch (ConfigError e) {
            getLogger().severe(e.file + " illisible, rien n'est affiché tant qu'il n'est pas corrigé (puis /shtab reload) : " + e.getMessage());
            return SettingsLoader.load(Map.of(), Map.of(), Map.of());
        }
    }

    private Map<String, Object> readOrNothing(String name) {
        try {
            return read(name);
        } catch (ConfigError e) {
            getLogger().severe(name + " illisible, le reste s'affiche sans lui jusqu'à la correction (puis /shtab reload) : " + e.getMessage());
            return Map.of();
        }
    }

    private Messages loadMessages() throws ConfigError {
        return new Messages(load("messages.yml"));
    }

    private YamlConfiguration load(String name, String... content) throws ConfigError {
        try {
            return FichierConfig.charger(this, name, content);
        } catch (InvalidConfigurationException e) {
            // La cause dit la même chose sans le nom du fichier, donné à part
            throw new ConfigError(name, (e.getCause() == null ? e : e.getCause()).getMessage());
        } catch (IOException e) {
            throw new ConfigError(name, e.getMessage());
        }
    }

    /** Table brute du fichier du serveur (créé depuis le jar s'il manque). */
    private Map<String, Object> read(String name) throws ConfigError {
        File file = new File(getDataFolder(), name);
        if (!file.exists()) {
            saveResource(name, false);
        }
        try {
            return Yml.parse(name, Files.readString(file.toPath(), StandardCharsets.UTF_8));
        } catch (FichierYaml.Illisible e) {
            throw new ConfigError(name, (e.ligne() > 0 ? "ligne " + e.ligne() + " : " : "") + e.probleme());
        } catch (CharacterCodingException e) {
            throw new ConfigError(name, "pas enregistré en UTF-8, ses accents sont illisibles");
        } catch (IOException e) {
            throw new ConfigError(name, e.getMessage());
        }
    }

    private static Messages jarMessages() {
        YamlConfiguration y = new YamlConfiguration();
        try {
            y.loadFromString(FichierYaml.duJar("messages.yml"));
        } catch (IOException | InvalidConfigurationException ignored) {
            // fichier du jar toujours valide
        }
        return new Messages(y);
    }

    private void logWarnings(Settings s) {
        for (String w : s.warnings) {
            getLogger().warning(w);
        }
    }

    private static TeamManager.Options options(Settings s) {
        return new TeamManager.Options(s.invisibleNametags, s.collision, s.friendlyInvisibles);
    }

    /**
     * Relit tous les fichiers ; à la moindre erreur l'ancienne configuration reste. Rend null si tout va bien, sinon
     * le fichier fautif et la raison.
     */
    String[] reload(org.bukkit.command.CommandSender sender) {
        Settings next;
        Messages nextMessages;
        try {
            next = loadSettings();
            nextMessages = loadMessages();
        } catch (ConfigError e) {
            getLogger().severe("Rechargement annulé, " + e.file + " illisible (l'ancienne configuration reste) : " + e.getMessage());
            return new String[]{e.file, e.getMessage()};
        }
        boolean teamsBefore = settings.teams;
        settings = next;
        messages = nextMessages;
        versionsProbe.start(next.versions);
        teams.options(options(next));
        guard.neverYield(next.neverYieldTeams);
        if (teamsBefore && !next.teams) {
            teams.clear(true);
        }
        logWarnings(next);
        if (next.refreshThreads != refresher.threads()) {
            messages.send(sender, "reload-restart-needed", "keys", "refresh-threads");
        }
        for (PlayerState s : states.values()) {
            s.refreshAll();
        }
        return null;
    }

    // ------------------------------------------------------------------ joueurs

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent e) {
        join(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        PlayerState s = states.remove(id);
        if (s != null) {
            s.dead = true;
        }
        // Un tick plus tard : après les retraits d'équipe que le serveur fait au départ
        Bukkit.getGlobalRegionScheduler().runDelayed(this, t -> {
            if (!states.containsKey(id)) {
                teams.quit(id);
            }
        }, 1);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorld(PlayerChangedWorldEvent e) {
        PlayerState s = states.get(e.getPlayer().getUniqueId());
        if (s != null) {
            s.refreshAll();
        }
    }

    private void join(Player p) {
        long start = System.nanoTime();
        Settings s = settings;
        UUID id = p.getUniqueId();
        boolean scoreboard = choice(Toggles.Feature.SCOREBOARD, p, s.scoreboardRemembered, s.scoreboardHiddenByDefault);
        boolean bossbar = choice(Toggles.Feature.BOSSBAR, p, s.barsRemembered, s.barsHiddenByDefault);
        int slot = slots.getAndIncrement();
        PlayerState state = new PlayerState(this, p, slot, slot % refresher.threads(), hooks.protocol(p), scoreboard, bossbar);
        state.seedSync();
        states.put(id, state);
        stats.gameThread(System.nanoTime() - start);
    }

    /** Joueurs connectés hors vanish ({@code %online%}), lisible depuis n'importe quel fil. */
    private int onlineCount() {
        int n = 0;
        for (PlayerState s : states.values()) {
            if (!s.dead && !Hooks.vanished(s.player)) {
                n++;
            }
        }
        return n;
    }

    private boolean choice(Toggles.Feature f, Player p, boolean remembered, boolean hiddenByDefault) {
        return remembered ? toggles.visible(f, p.getUniqueId(), p.getName(), hiddenByDefault) : !hiddenByDefault;
    }

    /** Choix du joueur pour « scoreboard » ou « bossbar » (placeholders). */
    boolean visible(UUID id, String feature) {
        PlayerState s = states.get(id);
        boolean scoreboard = feature.equals("scoreboard");
        if (s != null) {
            return scoreboard ? s.scoreboardOn() : s.bossbarOn();
        }
        Settings set = settings;
        return toggles.visible(scoreboard ? Toggles.Feature.SCOREBOARD : Toggles.Feature.BOSSBAR, id, null,
                scoreboard ? set.scoreboardHiddenByDefault : set.barsHiddenByDefault);
    }

    /** Bascule d'un joueur connecté ; rend le nouvel état. */
    boolean toggle(Player p, Toggles.Feature f, Boolean wanted) {
        PlayerState s = states.get(p.getUniqueId());
        if (s == null) {
            return false;
        }
        Settings set = settings;
        boolean scoreboard = f == Toggles.Feature.SCOREBOARD;
        boolean now = scoreboard ? s.scoreboardOn() : s.bossbarOn();
        boolean next = wanted == null ? !now : wanted;
        if (scoreboard) {
            s.scoreboard(next);
        } else {
            s.bossbar(next);
        }
        if (scoreboard ? set.scoreboardRemembered : set.barsRemembered) {
            toggles.set(f, p.getUniqueId(), next, scoreboard ? set.scoreboardHiddenByDefault : set.barsHiddenByDefault);
        }
        return next;
    }

    /** Passage d'un joueur, sur le fil de SHTab qui l'a. */
    private void runPass(PlayerState s) {
        long start = System.nanoTime();
        try {
            s.pass();
        } catch (RuntimeException | LinkageError e) {
            s.nextDue = System.currentTimeMillis() + 1000;
            long now = System.currentTimeMillis();
            if (now - lastPassError > 60_000) {
                lastPassError = now;
                getLogger().log(java.util.logging.Level.WARNING, "Mise à jour de l'affichage de " + s.player.getName() + " en échec", e);
            }
        } finally {
            stats.pass(System.nanoTime() - start, s.lastEvaluations(), s.lastEvaluationNanos());
        }
    }

    private void refresherFailure(Throwable t) {
        long now = System.currentTimeMillis();
        if (now - lastPassError > 60_000) {
            lastPassError = now;
            getLogger().log(java.util.logging.Level.WARNING, "Passage des joueurs en échec", t);
        }
    }

    int refreshThreads() {
        return refresher.threads();
    }

    @Override
    public void onPlayerThread(Player player, Runnable task, Runnable retired) {
        ScheduledTask scheduled = null;
        try {
            scheduled = player.getScheduler().run(this, t -> {
                long start = System.nanoTime();
                try {
                    task.run();
                } catch (RuntimeException | LinkageError e) {
                    long now = System.currentTimeMillis();
                    if (now - lastPassError > 60_000) {
                        lastPassError = now;
                        getLogger().log(java.util.logging.Level.WARNING, "Tâche en échec pour " + player.getName(), e);
                    }
                } finally {
                    stats.gameThread(System.nanoTime() - start);
                }
            }, retired);
        } catch (RuntimeException ignored) {
            // plugin en cours d'arrêt
        }
        if (scheduled == null) {
            retired.run();
        }
    }

    /**
     * Un autre plugin a sorti ce joueur de son équipe chez ce joueur qui voit (fil réseau) : retour dans son équipe
     * SHTab au tick suivant.
     */
    private void released(UUID viewer, String name) {
        rejoined.incrementAndGet();
        if (!isEnabled()) {
            return;
        }
        try {
            Bukkit.getGlobalRegionScheduler().runDelayed(this, t -> teams.rejoin(viewer, name), 1);
        } catch (RuntimeException ignored) {
            // plugin en cours d'arrêt
        }
    }

    long rejoinedCount() {
        return rejoined.get();
    }

    Collection<PlayerState> states() {
        return states.values();
    }

    long strippedCount() {
        return stripped.get();
    }

    Messages messages() {
        return messages;
    }

    // ------------------------------------------------------------------ Host

    @Override
    public Settings settings() {
        return settings;
    }

    @Override
    public TeamManager teams() {
        return teams;
    }

    @Override
    public PacketGuard guard() {
        return guard;
    }

    @Override
    public Stats stats() {
        return stats;
    }

    @Override
    public Hooks hooks() {
        return hooks;
    }

    @Override
    public java.util.logging.Logger logger() {
        return getLogger();
    }

    // ------------------------------------------------------------------ API

    @Override
    public void pauseTeams(Player player) {
        teams.pause(player);
    }

    @Override
    public void resumeTeams(Player player) {
        teams.resume(player);
    }

    @Override
    public boolean isTeamsPaused(Player player) {
        return teams.paused(player);
    }
}
