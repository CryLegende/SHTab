package org.Cry_Legende.sHTab.engine;

/** Ce qui produit le texte d'un élément affiché, à partir des valeurs d'un joueur. */
@FunctionalInterface
public interface Renderer {

    void render(Values values, StringBuilder out);
}
