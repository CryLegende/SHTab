package org.Cry_Legende.sHTab.config;

import org.Cry_Legende.sHTab.engine.Condition;
import org.Cry_Legende.sHTab.engine.PlaceholderDef;
import org.Cry_Legende.sHTab.engine.Registry;
import org.Cry_Legende.sHTab.engine.Template;
import org.Cry_Legende.sHTab.engine.Values;

import java.util.List;
import java.util.Map;

/**
 * Configuration compilée, en lecture seule : remplacée d'un bloc à chaque rechargement. Les conditions valent
 * {@code null} quand il n'y en a pas (toujours affiché, jamais désactivé).
 */
public final class Settings {

    /** Un en-tête/pied de liste ({@code header-footer.designs}). */
    public record Design(String name, Condition condition, Template header, Template footer) {
    }

    /** Une barre de boss ({@code bossbar.bars}). */
    public record Bar(String name, Template style, Template color, Template progress, Template text,
                      Condition condition, boolean announcement) {
    }

    /** Un tableau ({@code scoreboard.scoreboards}). */
    public record Board(String name, Condition condition, Template title, List<Line> lines) {
    }

    /** Une ligne de tableau : texte de gauche et, avec {@code ||}, texte de droite (null sinon). */
    public record Line(Template left, Template right) {
    }

    /** Clé de tri des équipes : une partie du nom d'équipe. */
    public interface Sorting {
        void append(Values v, StringBuilder out);
    }

    /** {@code GROUPS:a,b|c,d} : un caractère, '0' + rang du groupe principal (après la liste s'il n'y est pas). */
    public record GroupSorting(PlaceholderDef group, Map<String, Integer> ranks, int size) implements Sorting {
        @Override
        public void append(Values v, StringBuilder out) {
            Integer rank = ranks.get(v.get(group).toLowerCase(java.util.Locale.ROOT));
            out.append((char) ('0' + (rank == null ? size : rank)));
        }
    }

    /** {@code PERMISSIONS:a,b} : un caractère, '0' + rang de la première permission tenue. */
    public record PermissionSorting(List<PlaceholderDef> nodes) implements Sorting {
        @Override
        public void append(Values v, StringBuilder out) {
            int rank = nodes.size();
            for (int i = 0; i < nodes.size(); i++) {
                if ("true".equals(v.get(nodes.get(i)))) {
                    rank = i;
                    break;
                }
            }
            out.append((char) ('0' + rank));
        }
    }

    /** {@code PLACEHOLDER_A_TO_Z:%x%} : la valeur telle quelle (en minuscules sans {@code case-sensitive-sorting}). */
    public record AlphabeticalSorting(Template value, boolean caseSensitive) implements Sorting {
        @Override
        public void append(Values v, StringBuilder out) {
            String s = value.render(v);
            out.append(caseSensitive ? s : s.toLowerCase(java.util.Locale.ROOT));
        }
    }

    public Registry registry;
    public int animationCount;
    public boolean miniMessage;
    public List<String> warnings;
    /** Fils de SHTab qui lisent les placeholders et envoient les paquets (pris au démarrage seulement). */
    public int refreshThreads;
    /** Relevé des versions acceptées (section {@code versions}) : source, intervalle, valeurs de secours. */
    public org.Cry_Legende.sHTab.versions.VersionsProbe.Options versions;

    public PlaceholderDef player;
    public PlaceholderDef world;
    public PlaceholderDef group;
    public List<String> primaryGroups;

    public boolean headerFooter;
    public List<Design> designs;

    public boolean tabNames;
    public Condition tabNamesDisabled;
    public Groups groups;

    public boolean teams;
    public boolean invisibleNametags;
    public boolean collision;
    public boolean friendlyInvisibles;
    public Condition teamsDisabled;
    public List<Sorting> sorting;
    /** Débuts de noms d'équipe d'autres plugins auxquelles SHTab ne laisse pas ses joueurs. */
    public List<String> neverYieldTeams;

    public boolean bars;
    public boolean barsRemembered;
    public boolean barsHiddenByDefault;
    public List<Bar> barList;

    public boolean scoreboard;
    public boolean scoreboardRemembered;
    public boolean scoreboardHiddenByDefault;
    public long scoreboardJoinDelay;
    public List<Board> boards;

    /** Nombre de lignes {@code ||} de tous les tableaux (diagnostic). */
    public int splitLines() {
        int n = 0;
        for (Board b : boards) {
            for (Line l : b.lines()) {
                if (l.right() != null) {
                    n++;
                }
            }
        }
        return n;
    }
}
