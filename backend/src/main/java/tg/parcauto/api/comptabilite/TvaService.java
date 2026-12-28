package tg.parcauto.api.comptabilite;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * TVA collectee et deductible d'une periode.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class TvaService {

    private final LigneEcritureRepository lignes;

    public record LigneTva(Long ecritureId, String numero, LocalDate date, String libelle, String compte, BigDecimal montant) {
    }

    public record Tva(String mois, BigDecimal collectee, BigDecimal deductible, BigDecimal aPayer, BigDecimal credit,
                      List<LigneTva> collectees, List<LigneTva> deductibles) {
    }

    @Transactional(readOnly = true)
    public Tva tva(YearMonth mois) {
        LocalDate du = mois.atDay(1);
        LocalDate au = mois.atEndOfMonth();
        List<LigneTva> collectees = new ArrayList<>();
        List<LigneTva> deductibles = new ArrayList<>();
        BigDecimal collectee = BigDecimal.ZERO;
        BigDecimal deductible = BigDecimal.ZERO;
        for (LigneEcriture l : lignes.desComptes("443%", du, au)) {
            BigDecimal m = l.getCredit().subtract(l.getDebit());
            collectee = collectee.add(m);
            collectees.add(ligneTva(l, m));
        }
        for (LigneEcriture l : lignes.desComptes("445%", du, au)) {
            BigDecimal m = l.getDebit().subtract(l.getCredit());
            deductible = deductible.add(m);
            deductibles.add(ligneTva(l, m));
        }
        BigDecimal ecart = collectee.subtract(deductible);
        return new Tva(mois.toString(), collectee, deductible, ecart.max(BigDecimal.ZERO), ecart.min(BigDecimal.ZERO).negate(),
                collectees, deductibles);
    }

    private static LigneTva ligneTva(LigneEcriture l, BigDecimal m) {
        EcritureComptable e = l.getEcriture();
        return new LigneTva(e.getId(), e.getNumero(), e.getDateEcriture(), e.getLibelle(), l.getCompte(), m);
    }
}
