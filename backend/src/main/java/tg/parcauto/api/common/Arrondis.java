package tg.parcauto.api.common;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Arrondis communs : le franc CFA n'a pas de centimes, une quantite a trois decimales au plus. */
public final class Arrondis {

    private static final BigDecimal BRUIT = new BigDecimal("0.000001");

    private Arrondis() {
    }

    /** Montant au franc le plus proche ; zero si absent. L'ecran applique la meme regle (francs, montant.ts). */
    public static BigDecimal francs(BigDecimal montant) {
        return montant == null ? BigDecimal.ZERO.setScale(2) : montant.setScale(0, RoundingMode.HALF_UP).setScale(2);
    }

    /** Quantite a trois decimales, comme en base ; une quantite plus fine est refusee, sauf le bruit de calcul du navigateur. */
    public static BigDecimal quantite(BigDecimal saisie, String objet) {
        if (saisie == null || saisie.scale() <= 3) {
            return saisie;
        }
        BigDecimal arrondie = saisie.setScale(3, RoundingMode.HALF_UP);
        if (saisie.subtract(arrondie).abs().compareTo(BRUIT) > 0) {
            throw new BusinessException(objet + " : la quantite " + texte(saisie)
                    + " a trop de decimales, 3 au plus (ex. " + texte(arrondie) + ")");
        }
        return arrondie;
    }

    private static String texte(BigDecimal n) {
        return n.stripTrailingZeros().toPlainString().replace('.', ',');
    }
}
