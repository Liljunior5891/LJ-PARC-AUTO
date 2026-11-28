package tg.parcauto.api.examen.epreuve;

/** Ce qui arrive quand l'eleve depasse les sorties tolerees. */
public enum ReactionSortie {
    /** Les sorties sont seulement notees dans le journal, l'eleve est averti. */
    AVERTIR,
    /** La copie se bloque jusqu'a ce qu'un surveillant la debloque. */
    VERROUILLER,
    /** La copie est remise d'office. */
    SOUMETTRE
}
