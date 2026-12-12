package org.Cry_Legende.sHTab.engine;

/**
 * Condition : des tests reliés par ET ou par OU, et deux textes (vrai, faux). Sert aussi aux
 * {@code display-condition} écrites en ligne ({@code a=b;c>1} : ET, sans textes).
 * <p>
 * Tests : {@code permission:<nœud>}, nombres {@code >= <= > <}, textes {@code = !=}, contient {@code <-}, commence
 * par {@code |-}, finit par {@code -|}. Un côté qui n'est pas un nombre vaut 0. Évaluation paresseuse : un ET s'arrête
 * au premier test faux, un OU au premier vrai (les placeholders des tests suivants ne sont pas lus).
 */
public final class Condition {

    /** Un test. */
    public interface Test {
        boolean test(Values v);
    }

    /** Opérateurs, dans l'ordre où ils sont cherchés dans un test. */
    public enum Op {
        GE(">="), LE("<="), NE("!="), CONTAINS("<-"), STARTS("|-"), ENDS("-|"), GT(">"), LT("<"), EQ("=");

        public final String symbol;

        Op(String symbol) {
            this.symbol = symbol;
        }

        boolean numeric() {
            return this == GE || this == LE || this == GT || this == LT;
        }
    }

    record Permission(PlaceholderDef def) implements Test {
        @Override
        public boolean test(Values v) {
            return "true".equals(v.get(def));
        }
    }

    record Compare(Template left, Op op, Template right) implements Test {
        @Override
        public boolean test(Values v) {
            String l = v.renderSide(left);
            String r = v.renderSide(right);
            if (op.numeric()) {
                double a = Numbers.parse(l, 0);
                double b = Numbers.parse(r, 0);
                return switch (op) {
                    case GE -> a >= b;
                    case LE -> a <= b;
                    case GT -> a > b;
                    default -> a < b;
                };
            }
            return switch (op) {
                case EQ -> l.equals(r);
                case NE -> !l.equals(r);
                case CONTAINS -> l.contains(r);
                case STARTS -> l.startsWith(r);
                default -> l.endsWith(r);
            };
        }
    }

    /** Test toujours faux (test illisible, déjà signalé au chargement). */
    static final Test NEVER = v -> false;

    public final String name;
    Test[] tests = new Test[0];
    boolean or;
    Template yes = Template.literal("true");
    Template no = Template.literal("false");

    Condition(String name) {
        this.name = name;
    }

    /** Condition faite d'autres tests (affichage), sans textes. */
    static Condition of(String name, Test[] tests, boolean or) {
        Condition c = new Condition(name);
        c.tests = tests;
        c.or = or;
        return c;
    }

    public boolean test(Values v) {
        if (or) {
            for (Test t : tests) {
                if (t.test(v)) {
                    return true;
                }
            }
            return tests.length == 0;
        }
        for (Test t : tests) {
            if (!t.test(v)) {
                return false;
            }
        }
        return true;
    }

    void render(Values v, StringBuilder out) {
        v.nested(test(v) ? yes : no, out);
    }

    public int testCount() {
        return tests.length;
    }

    public boolean isOr() {
        return or;
    }
}
