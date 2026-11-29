package tg.parcauto.api.examen.passation;

/** Ou en est la correction d'une copie remise. */
public enum EtatCorrection {
    /** Questions a corriger a la main ; en double correction, aucun tour termine. */
    A_CORRIGER,
    /** Double correction : un tour termine, le second attend un autre correcteur. */
    SECOND_TOUR,
    /** Les deux corrections s'ecartent trop : le prof ou l'administrateur tranche. */
    ARBITRAGE,
    CORRIGEE
}
