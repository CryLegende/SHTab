package org.Cry_Legende.sHTab.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Remplacements de sortie d'un placeholder ({@code placeholder-output-replacements}) : valeur exacte, plage
 * numérique {@code a-b} ou {@code a~b}, puis {@code else}. Une clé {@code true} vaut aussi pour {@code yes} et
 * {@code Yes}, une clé {@code false} pour {@code no} et {@code No} (les clés {@code yes}/{@code no} non entourées de
 * guillemets deviennent {@code true}/{@code false} en YAML). {@code %value%} dans le remplacement = valeur d'origine.
 */
public final class Replacements {

    private final Map<String, String> exact;
    private final double[] min;
    private final double[] max;
    private final String[] rangeOut;
    private final String otherwise;

    private Replacements(Map<String, String> exact, double[] min, double[] max, String[] rangeOut, String otherwise) {
        this.exact = exact;
        this.min = min;
        this.max = max;
        this.rangeOut = rangeOut;
        this.otherwise = otherwise;
    }

    /** Remplacements d'une section (clé = valeur lue, valeur = texte rendu) ; null s'il n'y en a aucun. */
    public static Replacements of(Map<String, String> raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        Map<String, String> exact = new HashMap<>();
        List<double[]> ranges = new ArrayList<>();
        List<String> outs = new ArrayList<>();
        String otherwise = null;
        for (Map.Entry<String, String> e : raw.entrySet()) {
            String key = e.getKey();
            String out = e.getValue() == null ? "" : e.getValue();
            if (key.equals("else")) {
                otherwise = out;
                continue;
            }
            double[] range = range(key);
            if (range != null) {
                ranges.add(range);
                outs.add(out);
            }
            exact.put(key, out);
        }
        alias(exact, raw, "true", "yes", "Yes");
        alias(exact, raw, "false", "no", "No");
        double[] min = new double[ranges.size()];
        double[] max = new double[ranges.size()];
        for (int i = 0; i < ranges.size(); i++) {
            min[i] = ranges.get(i)[0];
            max[i] = ranges.get(i)[1];
        }
        return new Replacements(exact, min, max, outs.toArray(new String[0]), otherwise);
    }

    private static void alias(Map<String, String> exact, Map<String, String> raw, String key, String... others) {
        if (!raw.containsKey(key)) {
            return;
        }
        for (String o : others) {
            exact.putIfAbsent(o, exact.get(key));
        }
    }

    /** {@code a-b} ou {@code a~b} : les deux bornes, ou null. */
    static double[] range(String key) {
        int sep = key.indexOf('~');
        if (sep < 0) {
            sep = key.indexOf('-', 1);
        }
        if (sep <= 0 || sep == key.length() - 1) {
            return null;
        }
        try {
            double a = Double.parseDouble(key.substring(0, sep).trim());
            double b = Double.parseDouble(key.substring(sep + 1).trim());
            return new double[]{Math.min(a, b), Math.max(a, b)};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public String apply(String value) {
        String out = exact.get(value);
        if (out == null && min.length > 0) {
            double v = Numbers.parse(value, Double.NaN);
            if (!Double.isNaN(v)) {
                for (int i = 0; i < min.length; i++) {
                    if (v >= min[i] && v <= max[i]) {
                        out = rangeOut[i];
                        break;
                    }
                }
            }
        }
        if (out == null) {
            out = otherwise;
        }
        if (out == null) {
            return value;
        }
        return out.contains("%value%") ? out.replace("%value%", value) : out;
    }
}
