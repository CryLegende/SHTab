package org.Cry_Legende.sHTab.data;

import org.Cry_Legende.sHTab.config.Yml;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Choix des joueurs (tableau et barres affichés ou non), gardés par uuid dans {@code bascules.yml} : seuls ceux qui
 * diffèrent du réglage par défaut y sont. Un pseudo de {@code pseudos-en-attente} devient un uuid à la prochaine connexion du
 * joueur.
 */
public final class Toggles {

    /** Les deux choses qu'un joueur peut cacher. */
    public enum Feature {
        SCOREBOARD("scoreboard"), BOSSBAR("bossbar");

        final String key;

        Feature(String key) {
            this.key = key;
        }
    }

    private final File file;
    private final Logger log;
    private final Map<Feature, Set<UUID>> off = new ConcurrentHashMap<>();
    private final Map<Feature, Set<UUID>> on = new ConcurrentHashMap<>();
    private final Map<Feature, Set<String>> pendingNames = new ConcurrentHashMap<>();
    private final Object saveLock = new Object();
    /** Fichier illisible au démarrage : il n'est plus réécrit, les choix qu'il contient seraient perdus. */
    private boolean unreadable;

    public Toggles(File dataFolder, Logger log) {
        this.file = new File(dataFolder, "bascules.yml");
        this.log = log;
        for (Feature f : Feature.values()) {
            off.put(f, ConcurrentHashMap.newKeySet());
            on.put(f, ConcurrentHashMap.newKeySet());
            pendingNames.put(f, ConcurrentHashMap.newKeySet());
        }
    }

    public void load() {
        if (!file.exists()) {
            return;
        }
        try {
            Map<String, Object> m = Yml.parse(file.getName(), Files.readString(file.toPath(), StandardCharsets.UTF_8));
            for (Feature f : Feature.values()) {
                readUuids(Yml.strings(m, f.key + "-off"), off.get(f));
                readUuids(Yml.strings(m, f.key + "-on"), on.get(f));
                for (String name : Yml.strings(Yml.section(m, "pseudos-en-attente"), f.key + "-off")) {
                    pendingNames.get(f).add(name.toLowerCase(Locale.ROOT));
                }
            }
        } catch (IOException | RuntimeException e) {
            unreadable = true;
            log.warning("bascules.yml illisible, les choix des joueurs reviennent au réglage par défaut et les nouveaux ne sont pas"
                    + " enregistrés. Corrigez-le (ou supprimez-le) puis redémarrez : " + e.getMessage());
        }
    }

    private void readUuids(List<String> list, Set<UUID> into) {
        for (String s : list) {
            try {
                into.add(UUID.fromString(s.trim()));
            } catch (IllegalArgumentException ignored) {
                // entrée abîmée : ignorée
            }
        }
    }

    /** Choix du joueur ; un pseudo en attente devient son uuid. Rend vrai si affiché. */
    public boolean visible(Feature f, UUID id, String name, boolean hiddenByDefault) {
        if (name != null && !pendingNames.get(f).isEmpty() && pendingNames.get(f).remove(name.toLowerCase(Locale.ROOT))) {
            off.get(f).add(id);
            on.get(f).remove(id);
            saveLater();
        }
        if (off.get(f).contains(id)) {
            return false;
        }
        if (on.get(f).contains(id)) {
            return true;
        }
        return !hiddenByDefault;
    }

    /** Retient le choix (seulement s'il diffère du réglage par défaut). */
    public void set(Feature f, UUID id, boolean visible, boolean hiddenByDefault) {
        off.get(f).remove(id);
        on.get(f).remove(id);
        if (visible == hiddenByDefault) {
            (visible ? on : off).get(f).add(id);
        }
        saveLater();
    }

    private void saveLater() {
        Thread.ofVirtual().name("SHTab bascules").start(this::save);
    }

    /** Écrit le fichier (une écriture à la fois). */
    public void save() {
        if (unreadable) {
            return;
        }
        synchronized (saveLock) {
            StringBuilder b = new StringBuilder("# Choix des joueurs (tableau, barres de boss) qui diffèrent du réglage par défaut.\n");
            for (Feature f : Feature.values()) {
                list(b, f.key + "-off", off.get(f));
                list(b, f.key + "-on", on.get(f));
            }
            boolean pending = false;
            for (Feature f : Feature.values()) {
                pending |= !pendingNames.get(f).isEmpty();
            }
            if (pending) {
                b.append("# Pseudos pas encore revenus : changés en uuid à leur connexion.\npseudos-en-attente:\n");
                for (Feature f : Feature.values()) {
                    List<String> names = new ArrayList<>(new TreeSet<>(pendingNames.get(f)));
                    b.append("  ").append(f.key).append("-off:");
                    if (names.isEmpty()) {
                        b.append(" []\n");
                    } else {
                        b.append('\n');
                        for (String n : names) {
                            b.append("  - '").append(n.replace("'", "''")).append("'\n");
                        }
                    }
                }
            }
            try {
                File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
                file.getParentFile().mkdirs();
                Files.writeString(tmp.toPath(), b.toString(), StandardCharsets.UTF_8);
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException e) {
                log.warning("bascules.yml non enregistré : " + e.getMessage());
            }
        }
    }

    private static void list(StringBuilder b, String key, Set<UUID> ids) {
        b.append(key).append(':');
        if (ids.isEmpty()) {
            b.append(" []\n");
            return;
        }
        b.append('\n');
        for (String id : new TreeSet<>(ids.stream().map(UUID::toString).toList())) {
            b.append("- ").append(id).append('\n');
        }
    }
}
