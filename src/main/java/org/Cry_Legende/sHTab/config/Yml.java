package org.Cry_Legende.sHTab.config;

import org.Cry_Legende.socle.FusionYaml;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lecture brute d'un fichier YAML en tables, clés gardées telles quelles. Les clés de ces fichiers contiennent des
 * points ({@code '%luckperms_check_permission_tag.topvote%'}) : le chargeur de Bukkit les couperait en sections.
 * Une clé {@code true}/{@code yes} sans guillemets devient « true », comme partout ailleurs.
 */
public final class Yml {

    private Yml() {
    }

    /** Table du fichier ; une erreur de syntaxe sort avec sa ligne et sa colonne. */
    public static Map<String, Object> parse(String text) {
        if (!text.isEmpty() && text.charAt(0) == '﻿') {
            text = text.substring(1);
        }
        LoaderOptions options = new LoaderOptions();
        options.setMaxAliasesForCollections(Integer.MAX_VALUE);
        options.setCodePointLimit(Integer.MAX_VALUE);
        Object root = new Yaml(options).load(FusionYaml.lecteur(text));
        if (root == null) {
            return new LinkedHashMap<>();
        }
        if (!(root instanceof Map<?, ?> m)) {
            throw new IllegalArgumentException("le fichier n'est pas une suite d'options");
        }
        return normalize(m);
    }

    private static Map<String, Object> normalize(Map<?, ?> m) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : m.entrySet()) {
            out.put(String.valueOf(e.getKey()), normalizeValue(e.getValue()));
        }
        return out;
    }

    private static Object normalizeValue(Object v) {
        if (v instanceof Map<?, ?> m) {
            return normalize(m);
        }
        if (v instanceof List<?> l) {
            List<Object> out = new ArrayList<>(l.size());
            for (Object o : l) {
                out.add(normalizeValue(o));
            }
            return out;
        }
        return v;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> section(Map<String, Object> m, String key) {
        Object v = m == null ? null : m.get(key);
        return v instanceof Map<?, ?> ? (Map<String, Object>) v : null;
    }

    public static boolean has(Map<String, Object> m, String key) {
        return m != null && m.containsKey(key);
    }

    public static String string(Map<String, Object> m, String key, String def) {
        Object v = m == null ? null : m.get(key);
        if (v == null || v instanceof Map || v instanceof List) {
            return def;
        }
        return String.valueOf(v);
    }

    public static boolean bool(Map<String, Object> m, String key, boolean def) {
        Object v = m == null ? null : m.get(key);
        if (v instanceof Boolean b) {
            return b;
        }
        if (v instanceof String s) {
            if (s.equalsIgnoreCase("true") || s.equalsIgnoreCase("yes")) {
                return true;
            }
            if (s.equalsIgnoreCase("false") || s.equalsIgnoreCase("no")) {
                return false;
            }
        }
        return def;
    }

    /** Nombre entier ; null s'il manque ou n'en est pas un. */
    public static Long number(Map<String, Object> m, String key) {
        Object v = m == null ? null : m.get(key);
        if (v instanceof Number n) {
            return n.longValue();
        }
        if (v instanceof String s) {
            try {
                return Long.parseLong(s.trim());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    /** Liste de textes ; un texte seul compte pour une liste d'un élément. */
    public static List<String> strings(Map<String, Object> m, String key) {
        Object v = m == null ? null : m.get(key);
        List<String> out = new ArrayList<>();
        if (v instanceof List<?> l) {
            for (Object o : l) {
                if (o != null && !(o instanceof Map) && !(o instanceof List)) {
                    out.add(String.valueOf(o));
                }
            }
        } else if (v != null && !(v instanceof Map)) {
            out.add(String.valueOf(v));
        }
        return out;
    }
}
