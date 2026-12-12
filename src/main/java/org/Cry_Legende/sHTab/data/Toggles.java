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
 * diffèrent du réglage par défaut y sont. Reprise unique de {@code reprise/playerdata.yml} (listes
 * {@code scoreboard-off} et {@code bossbar-off}, pseudos ou uuid) : les uuid sont repris tout de suite, les pseudos à la
 * prochaine connexion du joueur ; le fichier devient ensuite {@code playerdata.yml.importe}.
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
            Map<String, Object> m = Yml.parse(Files.readString(file.toPath(), StandardCharsets.UTF_8));
            for (Feature f : Feature.values()) {
                readUuids(Yml.strings(m, f.key + "-off"), off.get(f));
                readUuids(Yml.strings(m, f.key + "-on"), on.get(f));
                for (String name : Yml.strings(Yml.section(m, "pseudos-en-attente"), f.key + "-off")) {
                    pendingNames.get(f).add(name.toLowerCase(Locale.ROOT));
                }
            }
        } catch (IOException | RuntimeException e) {
            log.warning("bascules.yml unreadable (" + e.getMessage() + "), every player starts with the defaults");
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

    /**
     * Reprise unique : {@code reprise/playerdata.yml} lu puis renommé {@code .importe}. Rend le nombre d'entrées
     * reprises (-1 : pas de fichier).
     */
    public int importOnce(File dataFolder) {
        File source = new File(new File(dataFolder, "reprise"), "playerdata.yml");
        if (!source.isFile()) {
            return -1;
        }
        int count = 0;
        try {
            Map<String, Object> m = Yml.parse(Files.readString(source.toPath(), StandardCharsets.UTF_8));
            for (Feature f : Feature.values()) {
                for (String entry : Yml.strings(m, f.key + "-off")) {
                    String e = entry.trim();
                    if (e.isEmpty()) {
                        continue;
                    }
                    try {
                        UUID id = UUID.fromString(e);
                        off.get(f).add(id);
                        on.get(f).remove(id);
                    } catch (IllegalArgumentException notUuid) {
                        pendingNames.get(f).add(e.toLowerCase(Locale.ROOT));
                    }
                    count++;
                }
            }
            save();
            Files.move(source.toPath(), new File(source.getParentFile(), "playerdata.yml.importe").toPath(),
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            log.warning("reprise/playerdata.yml not imported (" + e.getMessage() + "), it stays for the next start");
            return -1;
        }
        return count;
    }

    /** Choix du joueur ; un pseudo en attente de la reprise devient son uuid. Rend vrai si affiché. */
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
                b.append("# Pseudos de la reprise pas encore revenus : changés en uuid à leur connexion.\npseudos-en-attente:\n");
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
                log.warning("bascules.yml not saved: " + e.getMessage());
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
