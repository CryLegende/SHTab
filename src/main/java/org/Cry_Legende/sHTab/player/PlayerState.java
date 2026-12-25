package org.Cry_Legende.sHTab.player;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.Cry_Legende.sHTab.engine.PlaceholderDef;
import org.Cry_Legende.sHTab.engine.Source;
import org.Cry_Legende.sHTab.Stats;
import org.Cry_Legende.sHTab.config.Groups;
import org.Cry_Legende.sHTab.config.Settings;
import org.Cry_Legende.sHTab.engine.Condition;
import org.Cry_Legende.sHTab.engine.Element;
import org.Cry_Legende.sHTab.engine.Numbers;
import org.Cry_Legende.sHTab.engine.Renderer;
import org.Cry_Legende.sHTab.engine.Template;
import org.Cry_Legende.sHTab.engine.Values;
import org.Cry_Legende.sHTab.teams.TeamManager;
import org.Cry_Legende.sHTab.text.Colors;
import org.Cry_Legende.sHTab.text.TabLine;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Tout ce qu'un joueur voit : en-tête et pied de liste, son nom dans la liste, son équipe, ses barres de boss, son
 * tableau. Chaque passage ({@link #pass}) tourne sur le fil de SHTab qui a ce joueur ({@link #shard}) : il relit les
 * seules valeurs échues des textes affichés, refait les textes touchés et n'envoie un paquet que pour un texte rendu
 * différent. Paquets, en-tête et pied, barres de boss partent de ce fil ; le nom dans la liste (qui parcourt les
 * joueurs du serveur) et les placeholders de {@code sync-placeholders} passent par le fil du joueur.
 * <p>
 * Les champs {@code volatile} sont écrits par d'autres fils (commandes, évènements, fil du joueur) ; tout le reste ne
 * bouge que sur le fil de SHTab du joueur.
 */
public final class PlayerState {

    /** Seuil de protocole des clients qui savent afficher un texte à la place du score (1.20.3). */
    public static final int MODERN_PROTOCOL = 765;
    /** Nom de notre objectif de tableau. */
    public static final String OBJECTIVE = Sidebar.OBJECTIVE;

    private static final Set<String> BAD_BAR_VALUES = ConcurrentHashMap.newKeySet();

    /**
     * Une barre de boss du joueur. Afficher ou retirer la barre passe par le fil du joueur (la liste des barres du
     * joueur n'est pas faite pour plusieurs fils) ; texte, avancement, couleur et style changent depuis le fil de
     * SHTab. Tant qu'une tâche est prévue sur le fil du joueur ({@link #busy}), le fil de SHTab ne touche pas à la barre :
     * la tâche pose les dernières valeurs voulues.
     */
    private static final class BarState {
        final Settings.Bar def;
        final Element visible = new Element();
        final Element text = new Element();
        final Element progress = new Element();
        final Element color = new Element();
        final Element style = new Element();
        final Renderer condition;
        /** Voulue affichée (fil de SHTab). */
        boolean shown;
        volatile boolean wantShown;
        volatile Component wantName = Component.empty();
        volatile float wantProgress = 1f;
        volatile BossBar.Color wantColor = BossBar.Color.PURPLE;
        volatile BossBar.Overlay wantOverlay = BossBar.Overlay.PROGRESS;
        volatile BossBar bar;
        /** Affichée chez le joueur (posé sur son fil). */
        volatile boolean applied;
        volatile boolean busy;

        BarState(Settings.Bar def) {
            this.def = def;
            this.condition = (v, out) -> out.append(test(v, def.condition()) ? '1' : '0');
        }

        void invalidate() {
            visible.invalidate();
            text.invalidate();
            progress.invalidate();
            color.invalidate();
            style.invalidate();
        }
    }

    /** Nom dans la liste à remettre à celui du jeu. */
    private static final Component DEFAULT_NAME = Component.text("\u0000");

    private final Host host;
    public final Player player;
    public final UUID id;
    /** Fil de SHTab qui fait les passages de ce joueur. */
    public final int shard;
    private final SyncValues sync = new SyncValues();
    private final AtomicReference<Component> pendingListName = new AtomicReference<>();
    private final long phase;
    private final boolean legacy;
    private final long joinedAt;
    private final Sidebar sidebar;

    /** Prochain instant (ms) où un texte affiché peut changer : le fil de SHTab fait un passage à partir de là. */
    public volatile long nextDue;
    public volatile boolean dead;
    private volatile boolean refreshAll;
    private volatile boolean permissionsChanged;
    private volatile boolean structure;
    private volatile boolean scoreboardOn;
    private volatile boolean bossbarOn;

    private Settings settings;
    private Values values;
    /** Lectures de placeholder du dernier passage et leur durée (ns). */
    private long lastEvaluations;
    private long lastEvaluationNanos;
    private final List<Element> active = new ArrayList<>();
    private boolean activeDirty = true;

    private final Element design = new Element();
    private int designIndex = -2;
    private Element header;
    private Element footer;
    private boolean headerSent;

    private final Element tabDisabled = new Element();
    private final Element tabName = new Element();
    private boolean tabNameSet;

    private final Element teamDisabled = new Element();
    private final Element teamSort = new Element();
    private final Element teamPrefix = new Element();
    private final Element teamSuffix = new Element();
    private boolean teamViewer;
    private boolean teamOff;

    private BarState[] bars = new BarState[0];

    private final Element boardChoice = new Element();
    private int boardIndex = -1;
    private Element boardTitle;
    private Element[] boardLines = new Element[0];
    private Renderer[] lineRenderers = new Renderer[0];

    private final Renderer designRenderer = this::chooseDesign;
    private final Renderer tabDisabledRenderer = (v, out) -> out.append(disabled(v, settings.tabNamesDisabled) ? '1' : '0');
    private final Renderer tabNameRenderer = this::renderTabName;
    private final Renderer teamDisabledRenderer = (v, out) -> out.append(disabled(v, settings.teamsDisabled) ? '1' : '0');
    private final Renderer sortRenderer = this::renderSort;
    private final Renderer tagPrefixRenderer = (v, out) -> prop(v, out, Groups.Prop.TAGPREFIX);
    private final Renderer tagSuffixRenderer = (v, out) -> prop(v, out, Groups.Prop.TAGSUFFIX);
    private final Renderer boardRenderer = this::chooseBoard;

    /**
     * @param slot rang d'arrivée : décale les animations de ce joueur pour étaler les passages sur les ticks
     */
    public PlayerState(Host host, Player player, int slot, int shard, int protocol, boolean scoreboardOn, boolean bossbarOn) {
        this.host = host;
        this.player = player;
        this.id = player.getUniqueId();
        this.shard = shard;
        this.phase = (slot % 20) * 50L;
        this.legacy = protocol > 0 && protocol < MODERN_PROTOCOL;
        this.joinedAt = System.currentTimeMillis();
        this.sidebar = new Sidebar(player, legacy, host.guard(), host.stats());
        this.scoreboardOn = scoreboardOn;
        this.bossbarOn = bossbarOn;
        this.nextDue = joinedAt + 50;
    }

    public boolean legacy() {
        return legacy;
    }

    public boolean scoreboardOn() {
        return scoreboardOn;
    }

    public boolean bossbarOn() {
        return bossbarOn;
    }

    /** Bascule du tableau (depuis n'importe quel fil) : appliquée au prochain tick. */
    public void scoreboard(boolean on) {
        scoreboardOn = on;
        structure = true;
        nextDue = 0;
    }

    /** Bascule des barres (depuis n'importe quel fil) : appliquée au prochain tick. */
    public void bossbar(boolean on) {
        bossbarOn = on;
        structure = true;
        nextDue = 0;
    }

    /** Tout relire au prochain tick (changement de monde, rechargement). */
    public void refreshAll() {
        refreshAll = true;
        nextDue = 0;
    }

    /** Groupe, préfixe ou permissions changés (annoncé par le gestionnaire de permissions, n'importe quel fil). */
    public void permissionsChanged() {
        permissionsChanged = true;
        nextDue = 0;
    }

    /** Lectures de placeholder du dernier passage. */
    public long lastEvaluations() {
        return lastEvaluations;
    }

    /** Durée (ns) des lectures de placeholder du dernier passage. */
    public long lastEvaluationNanos() {
        return lastEvaluationNanos;
    }

    /** Un passage, sur le fil de SHTab du joueur. */
    public void pass() {
        lastEvaluations = 0;
        lastEvaluationNanos = 0;
        if (dead) {
            nextDue = Long.MAX_VALUE;
            return;
        }
        Settings current = host.settings();
        if (current != settings) {
            rebuild(current);
        }
        Values before = values;
        long evaluated = values.evaluations();
        long evaluatedNanos = values.evaluationNanos();
        if (refreshAll) {
            refreshAll = false;
            values.expireAll();
        }
        if (permissionsChanged) {
            permissionsChanged = false;
            values.expirePermissions();
        }
        if (structure) {
            structure = false;
            activeDirty = true;
        }
        long now = System.currentTimeMillis();
        values.begin(now);
        Map<String, String> arrived = sync.arrived();
        if (arrived != null) {
            for (Map.Entry<String, String> e : arrived.entrySet()) {
                PlaceholderDef d = settings.registry.find(e.getKey());
                if (d != null && d.sync) {
                    values.offer(d, e.getValue());
                }
            }
        }
        if (activeDirty) {
            collectActive(now);
        }
        for (Element e : active) {
            values.expire(e);
        }
        headerFooter();
        tabName();
        team();
        bars();
        scoreboard(now);
        if (activeDirty) {
            collectActive(now);
        }
        long due = Long.MAX_VALUE;
        for (Element e : active) {
            due = Math.min(due, values.nextDue(e));
        }
        long boardFrom = joinedAt + settings.scoreboardJoinDelay;
        if (settings.scoreboard && scoreboardOn && now < boardFrom) {
            due = Math.min(due, boardFrom);
        }
        nextDue = due;
        lastEvaluations = values.evaluations() - evaluated;
        lastEvaluationNanos = values.evaluationNanos() - evaluatedNanos;
    }

    /** Nouvelle configuration : tout est refait, seuls les textes différents repartent. */
    private void rebuild(Settings s) {
        for (BarState b : bars) {
            if (b.shown || b.applied) {
                b.shown = false;
                requestVisibility(b);
            }
        }
        settings = s;
        Source direct = host.hooks().source(player, s.primaryGroups);
        values = new Values(s.registry, s.animationCount,
                def -> def.sync ? sync.read(def.text, this::scheduleSync) : direct.resolve(def), phase);
        sidebar.miniMessage(s.miniMessage);
        bars = new BarState[s.barList.size()];
        for (int i = 0; i < bars.length; i++) {
            bars[i] = new BarState(s.barList.get(i));
        }
        design.reset();
        designIndex = -2;
        header = null;
        footer = null;
        tabDisabled.invalidate();
        tabName.invalidate();
        teamDisabled.invalidate();
        teamSort.invalidate();
        teamPrefix.invalidate();
        teamSuffix.invalidate();
        teamOff = false;
        if (!s.teams) {
            teamViewer = false;
        }
        dropBoard();
        if (!s.headerFooter && headerSent) {
            player.sendPlayerListHeaderAndFooter(Component.empty(), Component.empty());
            headerSent = false;
            host.stats().packet(Stats.Kind.HEADER_FOOTER);
        }
        if (!s.tabNames && tabNameSet) {
            listName(null);
            tabNameSet = false;
        }
        if (!s.scoreboard) {
            sidebar.hide();
        }
        activeDirty = true;
    }

    /** Éléments en usage : leurs valeurs sont relues à leur échéance. */
    private void collectActive(long now) {
        active.clear();
        if (settings.headerFooter) {
            active.add(design);
            if (header != null) {
                active.add(header);
                active.add(footer);
            }
        }
        if (settings.tabNames) {
            active.add(tabDisabled);
            if (!"1".equals(tabDisabled.last())) {
                active.add(tabName);
            }
        }
        if (settings.teams) {
            active.add(teamDisabled);
            if (!"1".equals(teamDisabled.last())) {
                active.add(teamSort);
                active.add(teamPrefix);
                active.add(teamSuffix);
            }
        }
        if (settings.bars && bossbarOn) {
            for (BarState b : bars) {
                if (b.def.announcement()) {
                    continue;
                }
                active.add(b.visible);
                if (b.shown) {
                    active.add(b.text);
                    active.add(b.progress);
                    active.add(b.color);
                    active.add(b.style);
                }
            }
        }
        if (boardAllowed(now)) {
            active.add(boardChoice);
            if (boardIndex >= 0) {
                active.add(boardTitle);
                for (Element e : boardLines) {
                    active.add(e);
                }
            }
        }
        activeDirty = false;
    }

    private boolean boardAllowed(long now) {
        return settings.scoreboard && scoreboardOn && now >= joinedAt + settings.scoreboardJoinDelay;
    }

    /** Condition d'affichage : vraie sans condition. */
    static boolean test(Values v, Condition c) {
        return c == null || c.test(v);
    }

    /** Condition de désactivation : fausse sans condition. */
    static boolean disabled(Values v, Condition c) {
        return c != null && c.test(v);
    }

    private Component parse(String raw) {
        return Colors.parse(raw, settings.miniMessage);
    }

    // ------------------------------------------------------------------ en-tête et pied

    private void chooseDesign(Values v, StringBuilder out) {
        List<Settings.Design> designs = settings.designs;
        for (int i = 0; i < designs.size(); i++) {
            Condition c = designs.get(i).condition();
            if (c == null || c.test(v)) {
                out.append(i);
                return;
            }
        }
        out.append(-1);
    }

    private void headerFooter() {
        if (!settings.headerFooter) {
            return;
        }
        boolean changed = false;
        if (values.update(design, designRenderer)) {
            int index = Integer.parseInt(design.last());
            if (index != designIndex) {
                designIndex = index;
                header = index >= 0 ? new Element() : null;
                footer = index >= 0 ? new Element() : null;
                activeDirty = true;
                changed = true;
            }
        }
        if (designIndex >= 0) {
            Settings.Design d = settings.designs.get(designIndex);
            changed |= values.update(header, d.header());
            changed |= values.update(footer, d.footer());
        }
        if (!changed) {
            return;
        }
        if (designIndex < 0) {
            if (headerSent) {
                player.sendPlayerListHeaderAndFooter(Component.empty(), Component.empty());
                headerSent = false;
                host.stats().packet(Stats.Kind.HEADER_FOOTER);
            }
            return;
        }
        player.sendPlayerListHeaderAndFooter(parse(header.last()), parse(footer.last()));
        headerSent = true;
        host.stats().packet(Stats.Kind.HEADER_FOOTER);
    }

    // ------------------------------------------------------------------ nom dans la liste

    private void renderTabName(Values v, StringBuilder out) {
        Template name = prop(v, Groups.Prop.CUSTOMTABNAME);
        Template prefix = prop(v, Groups.Prop.TABPREFIX);
        Template suffix = prop(v, Groups.Prop.TABSUFFIX);
        if (prefix != null) {
            prefix.render(v, out);
        }
        if (name != null) {
            name.render(v, out);
        } else {
            out.append(v.get(settings.player));
        }
        if (suffix != null) {
            suffix.render(v, out);
        }
        Template right = prop(v, Groups.Prop.TABRIGHT);
        if (right != null && roomForRight(v)) {
            int end = out.length();
            right.render(v, out.append(TabLine.RIGHT));
            if (out.length() == end + 1) {
                out.setLength(end);
            }
        }
    }

    /** Assez peu de joueurs pour que le jeu garde des colonnes larges. */
    private boolean roomForRight(Values v) {
        int max = settings.tabRightMaxPlayers;
        return max == 0 || Integer.parseInt(v.get(settings.online)) <= max;
    }

    private Template prop(Values v, Groups.Prop p) {
        Groups g = settings.groups;
        String group = g.usesGroup() ? v.get(settings.group) : null;
        String world = g.usesWorld() ? v.get(settings.world) : null;
        return g.get(p, group, world);
    }

    private void prop(Values v, StringBuilder out, Groups.Prop p) {
        Template t = prop(v, p);
        if (t != null) {
            t.render(v, out);
        }
    }

    private void tabName() {
        if (!settings.tabNames) {
            return;
        }
        if (values.update(tabDisabled, tabDisabledRenderer)) {
            activeDirty = true;
        }
        if ("1".equals(tabDisabled.last())) {
            if (tabNameSet) {
                listName(null);
                tabNameSet = false;
                tabName.invalidate();
            }
            return;
        }
        if (values.update(tabName, tabNameRenderer) || !tabNameSet) {
            listName(TabLine.parse(tabName.last(), settings.miniMessage, settings.tabRightWidth));
            tabNameSet = true;
        }
    }

    /**
     * Nom dans la liste (null : celui du jeu), posé au tick suivant sur le fil du joueur : il parcourt les joueurs du
     * serveur. Un seul envoi pour plusieurs changements rapprochés : seul le dernier compte.
     */
    private void listName(Component name) {
        if (pendingListName.getAndSet(name == null ? DEFAULT_NAME : name) == null) {
            host.onPlayerThread(player, this::applyListName, () -> pendingListName.set(null));
        }
    }

    /** Sur le fil du joueur. */
    private void applyListName() {
        Component name = pendingListName.getAndSet(null);
        if (name != null && !dead) {
            player.playerListName(name == DEFAULT_NAME ? null : name);
            host.stats().packet(Stats.Kind.TAB_NAME);
        }
    }

    // ------------------------------------------------------------------ placeholders lus sur le fil du joueur

    private void scheduleSync() {
        host.onPlayerThread(player, this::evaluateSync, sync::taskDropped);
    }

    /** Sur le fil du joueur : lit les placeholders demandés, le passage suivant les prend. */
    private void evaluateSync() {
        Settings current = host.settings();
        Source direct = host.hooks().source(player, current.primaryGroups);
        sync.evaluate(text -> resolveHere(current, direct, text));
        nextDue = 0;
    }

    /** À l'arrivée, sur le fil du joueur : les placeholders de {@code sync-placeholders} sont lus tout de suite. */
    public void seedSync() {
        Settings current = host.settings();
        List<String> texts = new ArrayList<>();
        for (PlaceholderDef d : current.registry.defs()) {
            if (d.sync) {
                texts.add(d.text);
            }
        }
        if (!texts.isEmpty()) {
            Source direct = host.hooks().source(player, current.primaryGroups);
            sync.seed(texts, text -> resolveHere(current, direct, text));
        }
    }

    private static String resolveHere(Settings current, Source direct, String text) {
        PlaceholderDef d = current.registry.find(text);
        if (d == null) {
            return null;
        }
        try {
            String raw = direct.resolve(d);
            return raw == null ? d.text : raw;
        } catch (RuntimeException | LinkageError e) {
            return d.text;
        }
    }

    // ------------------------------------------------------------------ équipe

    private void renderSort(Values v, StringBuilder out) {
        for (Settings.Sorting s : settings.sorting) {
            s.append(v, out);
        }
        if (out.isEmpty()) {
            out.append(v.get(settings.player));
        }
    }

    private void team() {
        if (!settings.teams) {
            return;
        }
        TeamManager teams = host.teams();
        if (!teamViewer) {
            teams.viewerReady(player);
            teamViewer = true;
        }
        boolean flipped = values.update(teamDisabled, teamDisabledRenderer);
        if (flipped) {
            activeDirty = true;
        }
        if ("1".equals(teamDisabled.last())) {
            if (!teamOff) {
                teams.disable(player);
                teamOff = true;
                teamSort.invalidate();
                teamPrefix.invalidate();
                teamSuffix.invalidate();
            }
            return;
        }
        boolean changed = flipped | teamOff;
        teamOff = false;
        changed |= values.update(teamSort, sortRenderer);
        changed |= values.update(teamPrefix, tagPrefixRenderer);
        changed |= values.update(teamSuffix, tagSuffixRenderer);
        if (changed) {
            String prefix = teamPrefix.last();
            teams.update(player, teamSort.last(), parse(prefix), parse(teamSuffix.last()), Colors.teamColor(prefix));
        }
    }

    // ------------------------------------------------------------------ barres de boss

    private void bars() {
        if (!settings.bars) {
            return;
        }
        boolean on = bossbarOn;
        for (BarState b : bars) {
            boolean want = on && !b.def.announcement();
            if (want) {
                if (values.update(b.visible, b.condition)) {
                    activeDirty = true;
                }
                want = "1".equals(b.visible.last());
            }
            if (!want) {
                if (b.shown) {
                    b.shown = false;
                    activeDirty = true;
                }
                if (b.applied || b.busy) {
                    // encore affichée chez le joueur, ou tâche en cours qui l'affichait : à retirer
                    requestVisibility(b);
                }
                if (!on) {
                    b.visible.invalidate();
                }
                b.text.invalidate();
                b.progress.invalidate();
                b.color.invalidate();
                b.style.invalidate();
                continue;
            }
            if (values.update(b.text, b.def.text())) {
                b.wantName = parse(b.text.last());
            }
            if (values.update(b.progress, b.def.progress())) {
                b.wantProgress = progress(b.progress.last());
            }
            if (values.update(b.color, b.def.color())) {
                b.wantColor = color(b.color.last());
            }
            if (values.update(b.style, b.def.style())) {
                b.wantOverlay = overlay(b.style.last());
            }
            if (!b.shown) {
                b.shown = true;
                activeDirty = true;
                requestVisibility(b);
                continue;
            }
            BossBar bar = b.bar;
            if (b.busy || bar == null) {
                continue;
            }
            if (b.applied != b.shown) {
                requestVisibility(b);
                continue;
            }
            // affichée, aucune tâche en cours : les changements partent d'ici (seule cette barre est touchée)
            int sent = 0;
            if (!b.wantName.equals(bar.name())) {
                bar.name(b.wantName);
                sent++;
            }
            if (b.wantProgress != bar.progress()) {
                bar.progress(b.wantProgress);
                sent++;
            }
            if (b.wantColor != bar.color()) {
                bar.color(b.wantColor);
                sent++;
            }
            if (b.wantOverlay != bar.overlay()) {
                bar.overlay(b.wantOverlay);
                sent++;
            }
            host.stats().packets(Stats.Kind.BOSSBAR, sent);
        }
    }

    /** Affiche ou retire la barre selon {@code b.shown}, sur le fil du joueur (une tâche à la fois par barre). */
    private void requestVisibility(BarState b) {
        b.wantShown = b.shown;
        if (b.busy) {
            return;
        }
        b.busy = true;
        host.onPlayerThread(player, () -> applyBar(b), () -> b.busy = false);
    }

    /** Sur le fil du joueur : dernières valeurs voulues posées, barre affichée ou retirée. */
    private void applyBar(BarState b) {
        try {
            if (b.wantShown && !dead) {
                BossBar bar = b.bar;
                if (bar == null) {
                    bar = BossBar.bossBar(b.wantName, b.wantProgress, b.wantColor, b.wantOverlay);
                    b.bar = bar;
                } else if (!b.applied) {
                    bar.name(b.wantName);
                    bar.progress(b.wantProgress);
                    bar.color(b.wantColor);
                    bar.overlay(b.wantOverlay);
                }
                if (!b.applied) {
                    player.showBossBar(bar);
                    b.applied = true;
                    host.stats().packet(Stats.Kind.BOSSBAR);
                }
            } else if (b.applied) {
                player.hideBossBar(b.bar);
                b.applied = false;
                host.stats().packet(Stats.Kind.BOSSBAR);
            }
        } finally {
            b.busy = false;
            if (b.wantShown != b.applied) {
                nextDue = 0;
            }
        }
    }

    /** Avancement 0-100 (un texte illisible vaut 100, comme une barre pleine). */
    static float progress(String raw) {
        double d = Numbers.parse(raw, 100);
        if (Double.isNaN(d)) {
            d = 0;
        }
        return (float) Math.max(0, Math.min(1, d / 100));
    }

    private BossBar.Color color(String raw) {
        String key = raw.trim().toUpperCase(Locale.ROOT);
        try {
            return BossBar.Color.valueOf(key);
        } catch (IllegalArgumentException e) {
            if (BAD_BAR_VALUES.add("color:" + key)) {
                host.logger().warning("Barre de boss : couleur « " + raw + " » inconnue (PINK, BLUE, RED, GREEN, YELLOW, PURPLE, WHITE), PURPLE à la place");
            }
            return BossBar.Color.PURPLE;
        }
    }

    private BossBar.Overlay overlay(String raw) {
        String key = raw.trim().toUpperCase(Locale.ROOT);
        switch (key) {
            case "PROGRESS":
                return BossBar.Overlay.PROGRESS;
            case "NOTCHED_6":
                return BossBar.Overlay.NOTCHED_6;
            case "NOTCHED_10":
                return BossBar.Overlay.NOTCHED_10;
            case "NOTCHED_12":
                return BossBar.Overlay.NOTCHED_12;
            case "NOTCHED_20":
                return BossBar.Overlay.NOTCHED_20;
            default:
                if (BAD_BAR_VALUES.add("style:" + key)) {
                    host.logger().warning("Barre de boss : style « " + raw + " » inconnu (PROGRESS, NOTCHED_6, NOTCHED_10, NOTCHED_12, NOTCHED_20), PROGRESS à la place");
                }
                return BossBar.Overlay.PROGRESS;
        }
    }

    // ------------------------------------------------------------------ tableau

    private void chooseBoard(Values v, StringBuilder out) {
        List<Settings.Board> boards = settings.boards;
        for (int i = 0; i < boards.size(); i++) {
            Condition c = boards.get(i).condition();
            if (c == null || c.test(v)) {
                out.append(i);
                return;
            }
        }
        out.append(-1);
    }

    private void dropBoard() {
        boardChoice.reset();
        boardIndex = -1;
        boardTitle = null;
        boardLines = new Element[0];
        lineRenderers = new Renderer[0];
    }

    private void scoreboard(long now) {
        if (!settings.scoreboard) {
            return;
        }
        if (!boardAllowed(now)) {
            if (boardIndex != -1 || sidebar.shown()) {
                sidebar.hide();
                dropBoard();
                activeDirty = true;
            }
            return;
        }
        boolean changed = false;
        if (values.update(boardChoice, boardRenderer)) {
            int index = Integer.parseInt(boardChoice.last());
            if (index != boardIndex) {
                boardIndex = index;
                if (index >= 0) {
                    List<Settings.Line> lines = settings.boards.get(index).lines();
                    boardTitle = new Element();
                    boardLines = new Element[lines.size()];
                    lineRenderers = new Renderer[lines.size()];
                    for (int i = 0; i < lines.size(); i++) {
                        boardLines[i] = new Element();
                        lineRenderers[i] = renderer(lines.get(i));
                    }
                } else {
                    boardTitle = null;
                    boardLines = new Element[0];
                    lineRenderers = new Renderer[0];
                }
                activeDirty = true;
                changed = true;
            }
        }
        if (boardIndex < 0) {
            sidebar.hide();
            return;
        }
        Settings.Board board = settings.boards.get(boardIndex);
        changed |= values.update(boardTitle, board.title());
        for (int i = 0; i < boardLines.length; i++) {
            changed |= values.update(boardLines[i], lineRenderers[i]);
        }
        if (changed || !sidebar.shown()) {
            String[] lines = new String[boardLines.length];
            for (int i = 0; i < lines.length; i++) {
                lines[i] = boardLines[i].last();
            }
            sidebar.update(boardTitle.last(), lines);
        }
    }

    private static Renderer renderer(Settings.Line line) {
        if (line.right() == null) {
            return line.left();
        }
        Template left = line.left();
        Template right = line.right();
        return (v, out) -> {
            left.render(v, out);
            out.append(Sidebar.SPLIT);
            right.render(v, out);
        };
    }

    // ------------------------------------------------------------------ fin

    /** Retire ce que le joueur voit (désactivation à chaud ; pas à l'arrêt du serveur). */
    public void clear() {
        for (BarState b : bars) {
            if (b.applied && b.bar != null) {
                player.hideBossBar(b.bar);
                b.applied = false;
            }
            b.shown = false;
        }
        sidebar.hide();
        if (headerSent) {
            player.sendPlayerListHeaderAndFooter(Component.empty(), Component.empty());
            headerSent = false;
        }
        if (tabNameSet) {
            player.playerListName(null);
            tabNameSet = false;
        }
    }
}
