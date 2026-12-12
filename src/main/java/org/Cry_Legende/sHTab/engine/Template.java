package org.Cry_Legende.sHTab.engine;

/**
 * Texte de la configuration découpé une fois pour toutes : morceaux fixes, placeholders, animations, conditions.
 * Le rendu remplace chaque morceau par sa valeur du moment ; une valeur n'est jamais relue comme un placeholder (un
 * {@code %} venu d'un placeholder reste du texte).
 */
public final class Template implements Renderer {

    public static final Template EMPTY = new Template(new Object[0]);

    /** Animation dans un texte, avec ses remplacements de sortie éventuels. */
    record AnimationRef(Animation animation, Replacements replacements) {
    }

    /** Condition dans un texte ({@code %condition:x%}), avec ses remplacements de sortie éventuels. */
    record ConditionRef(Condition condition, Replacements replacements) {
    }

    private final Object[] parts;
    private final String literal;

    Template(Object[] parts) {
        this.parts = parts;
        StringBuilder b = new StringBuilder();
        boolean fixed = true;
        for (Object p : parts) {
            if (p instanceof String s) {
                b.append(s);
            } else {
                fixed = false;
            }
        }
        this.literal = fixed ? b.toString() : null;
    }

    /** Texte sans aucune partie variable. */
    public static Template literal(String text) {
        return text.isEmpty() ? EMPTY : new Template(new Object[]{text});
    }

    /** Le texte s'il ne contient rien de variable, sinon null. */
    public String literal() {
        return literal;
    }

    @Override
    public void render(Values v, StringBuilder out) {
        if (literal != null) {
            out.append(literal);
            return;
        }
        for (Object p : parts) {
            switch (p) {
                case String s -> out.append(s);
                case PlaceholderDef d -> out.append(v.get(d));
                case AnimationRef a -> {
                    Template frame = a.animation().frame(v);
                    if (a.replacements() == null) {
                        v.nested(frame, out);
                    } else {
                        StringBuilder tmp = new StringBuilder();
                        v.nested(frame, tmp);
                        out.append(a.replacements().apply(tmp.toString()));
                    }
                }
                case ConditionRef c -> {
                    if (c.replacements() == null) {
                        c.condition().render(v, out);
                    } else {
                        StringBuilder tmp = new StringBuilder();
                        c.condition().render(v, tmp);
                        out.append(c.replacements().apply(tmp.toString()));
                    }
                }
                default -> throw new IllegalStateException(String.valueOf(p));
            }
        }
    }

    /** Rendu dans une nouvelle chaîne (conditions, tests). */
    public String render(Values v) {
        if (literal != null) {
            return literal;
        }
        StringBuilder b = new StringBuilder();
        render(v, b);
        return b.toString();
    }

    Object[] parts() {
        return parts;
    }
}
