package tg.parcauto.api.examen.passation;

public enum StatutCopie {
    EN_COURS,
    /** Trop de sorties : l'eleve attend qu'un surveillant la debloque. */
    VERROUILLEE,
    REMISE
}
