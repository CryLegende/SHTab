package org.Cry_Legende.sHTab.engine;

/** Donne la valeur brute d'un placeholder pour un joueur (PlaceholderAPI, valeurs internes). */
@FunctionalInterface
public interface Source {

    /** Valeur avant remplacements ; null : le texte du placeholder reste tel quel. */
    String resolve(PlaceholderDef def);
}
