package org.Cry_Legende.sHTab.versions;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Plage de versions de Minecraft acceptées par le réseau, lue dans le texte de version de la réponse de statut du
 * proxy (« §cSkyHand supporte 1.19.4 à 26.4.1 » : premier numéro = minimum, dernier = maximum).
 */
public record VersionRange(String min, String max) {

    private static final Pattern NUMBER = Pattern.compile("\\d+(?:\\.\\d+)+");

    /** Plage lue dans un texte, ou null si le texte ne contient aucun numéro de version. */
    public static VersionRange parse(String text) {
        if (text == null) {
            return null;
        }
        String clean = text.replaceAll("§x(?:§[0-9a-fA-F]){6}", "").replaceAll("§.", "");
        Matcher m = NUMBER.matcher(clean);
        String first = null;
        String last = null;
        while (m.find()) {
            if (first == null) {
                first = m.group();
            }
            last = m.group();
        }
        return first == null ? null : new VersionRange(first, last);
    }

    /** Valeur valide (« 1.19.4 »), sinon {@code orElse}. */
    public static String valid(String value, String orElse) {
        return value != null && NUMBER.matcher(value.trim()).matches() ? value.trim() : orElse;
    }

    /** « 26.4.1 » donne « 26.4 », « 1.19.4 » donne « 1.19 » : les deux premiers nombres. */
    public static String shortForm(String version) {
        int first = version.indexOf('.');
        if (first < 0) {
            return version;
        }
        int second = version.indexOf('.', first + 1);
        return second < 0 ? version : version.substring(0, second);
    }

    public String minShort() {
        return shortForm(min);
    }

    public String maxShort() {
        return shortForm(max);
    }

    /** Valeur d'un jeton : {@code min}, {@code max}, {@code min-short}, {@code max-short} ; null sinon. */
    public String token(String name) {
        return switch (name) {
            case "min" -> min;
            case "max" -> max;
            case "min-short" -> minShort();
            case "max-short" -> maxShort();
            default -> null;
        };
    }
}
