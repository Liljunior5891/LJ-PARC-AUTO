package tg.parcauto.api.examen.epreuve;

/**
 * Brouillon : modifiable, invisible des eleves. Publie : visible, passable dans sa
 * fenetre ; ses questions ne changent plus des qu'une copie existe. Clos : plus
 * aucune copie ne peut commencer.
 */
public enum StatutExamen {
    BROUILLON, PUBLIE, CLOS
}
