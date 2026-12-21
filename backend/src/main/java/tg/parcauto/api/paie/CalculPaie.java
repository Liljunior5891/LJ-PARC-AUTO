package tg.parcauto.api.paie;

import tg.parcauto.api.paie.LigneBulletin.Nature;
import tg.parcauto.api.paie.LigneBulletin.Origine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;

/**
 * Calcul d'un bulletin, sans base de donnees :
 * <ol>
 *   <li>brut = gains - deductions (absences, retards) ;</li>
 *   <li>cotisations sur la base cotisable, plafonnee par cotisation ;</li>
 *   <li>base imposable = gains imposables - deductions - cotisations salariales - abattement
 *       pour frais professionnels - charges de famille ;</li>
 *   <li>IRPP : bareme annuel progressif applique a la base x 12, puis divise par 12 ;</li>
 *   <li>net = brut - cotisations salariales - IRPP - retenues (avances...).</li>
 * </ol>
 * Montants en francs entiers, arrondis au plus proche.
 */
public final class CalculPaie {

    public record Cotisation(String libelle, BigDecimal tauxSalarie, BigDecimal tauxEmployeur, BigDecimal plafond) {
    }

    public record Tranche(BigDecimal seuil, BigDecimal taux) {
    }

    public record Parametres(BigDecimal abattementTaux, BigDecimal abattementPlafond, BigDecimal deductionParCharge,
                             int chargesMax, List<Cotisation> cotisations, List<Tranche> tranches) {
    }

    private static final BigDecimal CENT = BigDecimal.valueOf(100);
    private static final BigDecimal DOUZE = BigDecimal.valueOf(12);

    private CalculPaie() {
    }

    /** Refait les lignes de cotisations et d'impot, puis les totaux du bulletin. */
    public static void calculer(BulletinPaie b, boolean soumisCotisations, boolean soumisIrpp, Parametres p) {
        b.getLignes().removeIf(l -> l.getOrigine() == Origine.CALCUL);
        BigDecimal gains = somme(b, Nature.GAIN, false, false);
        BigDecimal deductions = somme(b, Nature.DEDUCTION, false, false);
        BigDecimal brut = positif(gains.subtract(deductions));
        BigDecimal baseCotisable = positif(somme(b, Nature.GAIN, false, true).subtract(deductions));

        int ordre = 1000;
        BigDecimal salariales = BigDecimal.ZERO;
        BigDecimal patronales = BigDecimal.ZERO;
        if (soumisCotisations) {
            for (Cotisation c : p.cotisations()) {
                BigDecimal base = c.plafond() == null ? baseCotisable : baseCotisable.min(c.plafond());
                BigDecimal sal = pourcent(base, c.tauxSalarie());
                BigDecimal emp = pourcent(base, c.tauxEmployeur());
                LigneBulletin l = LigneBulletin.de(Nature.COTISATION, Origine.CALCUL, c.libelle(), sal, false, false);
                l.setBase(base);
                l.setTaux(c.tauxSalarie());
                l.setMontantEmployeur(emp);
                ajouter(b, l, ordre++);
                salariales = salariales.add(sal);
                patronales = patronales.add(emp);
            }
        }

        BigDecimal imposable = positif(somme(b, Nature.GAIN, true, false).subtract(deductions).subtract(salariales));
        BigDecimal abattement = pourcent(imposable, p.abattementTaux());
        if (p.abattementPlafond() != null) {
            abattement = abattement.min(p.abattementPlafond());
        }
        BigDecimal charges = p.deductionParCharge().multiply(BigDecimal.valueOf(Math.min(b.getPersonnesACharge(), p.chargesMax())));
        BigDecimal baseImposable = positif(imposable.subtract(abattement).subtract(charges));

        BigDecimal irpp = BigDecimal.ZERO;
        if (soumisIrpp) {
            irpp = impotAnnuel(baseImposable.multiply(DOUZE), p.tranches()).divide(DOUZE, 0, RoundingMode.HALF_UP);
            LigneBulletin l = LigneBulletin.de(Nature.IMPOT, Origine.CALCUL, "IRPP", irpp, false, false);
            l.setBase(baseImposable);
            ajouter(b, l, ordre);
        }

        BigDecimal retenues = somme(b, Nature.RETENUE, false, false);
        b.setBrut(brut);
        b.setCotisationsSalariales(salariales);
        b.setCotisationsPatronales(patronales);
        b.setBaseImposable(baseImposable);
        b.setIrpp(irpp);
        b.setRetenues(retenues);
        b.setNetAPayer(brut.subtract(salariales).subtract(irpp).subtract(retenues));
    }

    /** Impot d'une annee selon le bareme progressif : chaque tranche taxe la part du revenu entre son seuil et le suivant. */
    static BigDecimal impotAnnuel(BigDecimal revenu, List<Tranche> bareme) {
        List<Tranche> tranches = bareme.stream().sorted(Comparator.comparing(Tranche::seuil)).toList();
        BigDecimal impot = BigDecimal.ZERO;
        for (int i = 0; i < tranches.size(); i++) {
            BigDecimal bas = tranches.get(i).seuil();
            if (revenu.compareTo(bas) <= 0) {
                break;
            }
            BigDecimal haut = i + 1 < tranches.size() ? tranches.get(i + 1).seuil().min(revenu) : revenu;
            impot = impot.add(haut.subtract(bas).multiply(tranches.get(i).taux()).divide(CENT, 2, RoundingMode.HALF_UP));
        }
        return impot;
    }

    static BigDecimal pourcent(BigDecimal base, BigDecimal taux) {
        return base.multiply(taux).divide(CENT, 0, RoundingMode.HALF_UP);
    }

    private static BigDecimal somme(BulletinPaie b, Nature nature, boolean imposableSeul, boolean cotisableSeul) {
        return b.getLignes().stream()
                .filter(l -> l.getNature() == nature && (!imposableSeul || l.isImposable()) && (!cotisableSeul || l.isCotisable()))
                .map(LigneBulletin::getMontant).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal positif(BigDecimal v) {
        return v.signum() < 0 ? BigDecimal.ZERO : v;
    }

    private static void ajouter(BulletinPaie b, LigneBulletin l, int ordre) {
        l.setOrdre(ordre);
        l.setBulletin(b);
        b.getLignes().add(l);
    }
}
