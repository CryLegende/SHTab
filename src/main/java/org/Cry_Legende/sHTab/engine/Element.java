package org.Cry_Legende.sHTab.engine;

/**
 * Un texte affiché chez un joueur (une ligne de tableau, l'en-tête, le nom dans la liste…) : son dernier rendu et
 * ce dont il dépendait (placeholders lus, images d'animation montrées). Il n'est refait que si l'un d'eux a changé.
 */
public final class Element {

    private static final int[] NO_INTS = new int[0];
    private static final Animation[] NO_ANIMATIONS = new Animation[0];

    int[] deps = NO_INTS;
    int depCount;
    Animation[] animations = NO_ANIMATIONS;
    int[] frames = NO_INTS;
    int animationCount;
    /** Passage du dernier rendu, -1 : jamais rendu. */
    long rendered = -1;
    String last;

    /** Dernier texte rendu (null : jamais rendu). */
    public String last() {
        return last;
    }

    /**
     * Le prochain passage le refait quoi qu'il arrive (un texte identique compte toujours comme inchangé). Ses
     * dépendances sont oubliées : elles seront relevées au rendu (elles peuvent venir d'une autre configuration).
     */
    public void invalidate() {
        rendered = -1;
        depCount = 0;
        java.util.Arrays.fill(animations, 0, animationCount, null);
        animationCount = 0;
    }

    /** Le prochain passage le refait et le compte comme changé, même identique (ce qu'il pilotait a été retiré). */
    public void reset() {
        invalidate();
        last = null;
    }

    public boolean neverRendered() {
        return rendered < 0;
    }
}
