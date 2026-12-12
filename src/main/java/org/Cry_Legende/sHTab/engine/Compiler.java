package org.Cry_Legende.sHTab.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Découpe les textes de la configuration en {@link Template}, compile conditions et animations. Les erreurs (animation
 * ou condition inconnue, test sans opérateur, boucle de conditions) vont dans la liste d'avertissements, avec l'endroit
 * du fichier ; le texte fautif reste affiché tel quel.
 */
public final class Compiler {

    /** Condition telle qu'écrite dans {@code conditions:}. */
    public record ConditionSource(List<String> tests, boolean or, String yes, String no) {
    }

    /** Animation telle qu'écrite dans {@code animations.yml}. */
    public record AnimationSource(long interval, List<String> texts) {
    }

    private final Registry registry;
    private final List<String> warnings;
    private final Map<String, Animation> animations = new LinkedHashMap<>();
    private final Map<String, ConditionSource> conditionSources = new HashMap<>();
    private final Map<String, Condition> conditions = new HashMap<>();
    private final Set<String> compiling = new HashSet<>();

    public Compiler(Registry registry, List<String> warnings) {
        this.registry = registry;
        this.warnings = warnings;
    }

    public Registry registry() {
        return registry;
    }

    /** Déclare les animations puis compile leurs images (une image peut citer une autre animation). */
    public void animations(Map<String, AnimationSource> sources) {
        for (Map.Entry<String, AnimationSource> e : sources.entrySet()) {
            animations.put(e.getKey(), new Animation(e.getKey(), animations.size(), e.getValue().interval()));
        }
        for (Map.Entry<String, AnimationSource> e : sources.entrySet()) {
            Animation a = animations.get(e.getKey());
            List<String> texts = e.getValue().texts();
            Template[] frames = new Template[texts.size()];
            for (int i = 0; i < frames.length; i++) {
                frames[i] = text(texts.get(i), "animations.yml " + e.getKey() + " #" + (i + 1));
            }
            a.frames = frames.length == 0 ? new Template[]{Template.EMPTY} : frames;
        }
    }

    /** Déclare les conditions ; chacune est compilée à sa première citation (ou par {@link #compileAllConditions}). */
    public void conditions(Map<String, ConditionSource> sources) {
        conditionSources.putAll(sources);
    }

    public void compileAllConditions() {
        for (String name : conditionSources.keySet()) {
            condition(name, "config.yml conditions." + name);
        }
    }

    public int animationCount() {
        return animations.size();
    }

    public Map<String, Animation> animationMap() {
        return animations;
    }

    /** Condition nommée (compilée à la demande) ; null si elle n'existe pas ou boucle sur elle-même. */
    public Condition condition(String name, String where) {
        Condition c = conditions.get(name);
        if (c != null) {
            return c;
        }
        ConditionSource src = conditionSources.get(name);
        if (src == null) {
            return null;
        }
        if (!compiling.add(name)) {
            warnings.add(where + " : la condition « " + name + " » se cite elle-même (boucle), ignorée");
            return null;
        }
        try {
            c = new Condition(name);
            List<Condition.Test> tests = new ArrayList<>();
            for (String t : src.tests()) {
                tests.add(test(t, "config.yml conditions." + name));
            }
            c.tests = tests.toArray(new Condition.Test[0]);
            c.or = src.or();
            if (src.yes() != null) {
                c.yes = text(src.yes(), "config.yml conditions." + name + ".true");
            }
            if (src.no() != null) {
                c.no = text(src.no(), "config.yml conditions." + name + ".false");
            }
            conditions.put(name, c);
            return c;
        } finally {
            compiling.remove(name);
        }
    }

    /**
     * {@code display-condition} : nom d'une condition de {@code conditions:}, ou tests en ligne séparés par
     * {@code ;} (tous doivent être vrais). Null : pas de condition (toujours affiché).
     */
    public Condition display(String expression, String where) {
        if (expression == null || expression.isBlank()) {
            return null;
        }
        String trimmed = expression.trim();
        if (conditionSources.containsKey(trimmed)) {
            Condition named = condition(trimmed, where);
            return named != null ? named : Condition.of(trimmed, new Condition.Test[]{Condition.NEVER}, false);
        }
        List<Condition.Test> tests = new ArrayList<>();
        for (String part : splitOutside(trimmed, ';')) {
            if (!part.isBlank()) {
                tests.add(test(part, where));
            }
        }
        return Condition.of(trimmed, tests.toArray(new Condition.Test[0]), false);
    }

    /** Un test : {@code permission:<nœud>} ou {@code gauche<opérateur>droite}. */
    Condition.Test test(String line, String where) {
        String t = line.trim();
        if (t.startsWith("permission:")) {
            return new Condition.Permission(registry.permission(t.substring("permission:".length()).trim()));
        }
        for (Condition.Op op : Condition.Op.values()) {
            int at = indexOutside(t, op.symbol);
            if (at >= 0) {
                return new Condition.Compare(text(t.substring(0, at), where), op,
                        text(t.substring(at + op.symbol.length()), where));
            }
        }
        warnings.add(where + " : test sans opérateur « " + line + " » (toujours faux)");
        return Condition.NEVER;
    }

    /** Position de {@code symbol} hors des {@code %…%}, ou -1. */
    static int indexOutside(String s, String symbol) {
        int i = 0;
        int n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c == '%') {
                int end = placeholderEnd(s, i);
                if (end > 0) {
                    i = end + 1;
                    continue;
                }
            }
            if (s.startsWith(symbol, i)) {
                return i;
            }
            i++;
        }
        return -1;
    }

    private static List<String> splitOutside(String s, char sep) {
        List<String> out = new ArrayList<>();
        int start = 0;
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '%') {
                int end = placeholderEnd(s, i);
                if (end > 0) {
                    i = end + 1;
                    continue;
                }
            }
            if (c == sep) {
                out.add(s.substring(start, i));
                start = i + 1;
            }
            i++;
        }
        out.add(s.substring(start));
        return out;
    }

    /**
     * Fin ({@code %} fermant) du placeholder qui commence à {@code start}, ou -1 : il faut un nom non vide qui ne
     * commence pas par une espace et ne passe pas à la ligne (« 100 % sûr » n'est pas un placeholder).
     */
    static int placeholderEnd(String s, int start) {
        int end = s.indexOf('%', start + 1);
        if (end < 0 || end == start + 1) {
            return -1;
        }
        char first = s.charAt(start + 1);
        if (Character.isWhitespace(first)) {
            return -1;
        }
        for (int i = start + 1; i < end; i++) {
            if (s.charAt(i) == '\n') {
                return -1;
            }
        }
        return end;
    }

    /** Texte de la configuration découpé en morceaux. */
    public Template text(String text, String where) {
        if (text == null || text.isEmpty()) {
            return Template.EMPTY;
        }
        List<Object> parts = new ArrayList<>();
        StringBuilder literal = new StringBuilder();
        int i = 0;
        int n = text.length();
        while (i < n) {
            char c = text.charAt(i);
            if (c == '%') {
                int end = placeholderEnd(text, i);
                if (end > 0) {
                    Object part = part(text.substring(i, end + 1), where);
                    if (part != null) {
                        if (literal.length() > 0) {
                            parts.add(literal.toString());
                            literal.setLength(0);
                        }
                        parts.add(part);
                        i = end + 1;
                        continue;
                    }
                }
            }
            literal.append(c);
            i++;
        }
        if (literal.length() > 0) {
            parts.add(literal.toString());
        }
        return parts.isEmpty() ? Template.EMPTY : new Template(parts.toArray());
    }

    /** Morceau variable pour {@code %…%}, ou null : le texte reste tel quel. */
    private Object part(String token, String where) {
        String inner = token.substring(1, token.length() - 1);
        String lower = inner.toLowerCase(Locale.ROOT);
        if (lower.startsWith("animation:")) {
            String name = inner.substring("animation:".length());
            Animation a = animations.get(name);
            if (a == null) {
                a = byIgnoreCase(animations, name);
            }
            if (a == null) {
                warnings.add(where + " : animation inconnue « " + name + " »");
                return null;
            }
            return new Template.AnimationRef(a, registry.replacementsOf(token));
        }
        if (lower.startsWith("condition:")) {
            String name = inner.substring("condition:".length());
            if (!conditionSources.containsKey(name)) {
                String found = null;
                for (String k : conditionSources.keySet()) {
                    if (k.equalsIgnoreCase(name)) {
                        found = k;
                        break;
                    }
                }
                if (found == null) {
                    warnings.add(where + " : condition inconnue « " + name + " »");
                    return null;
                }
                name = found;
            }
            Condition cond = condition(name, where);
            return cond == null ? null : new Template.ConditionRef(cond, registry.replacementsOf(token));
        }
        return registry.placeholder(token);
    }

    private static <T> T byIgnoreCase(Map<String, T> map, String name) {
        for (Map.Entry<String, T> e : map.entrySet()) {
            if (e.getKey().equalsIgnoreCase(name)) {
                return e.getValue();
            }
        }
        return null;
    }
}
