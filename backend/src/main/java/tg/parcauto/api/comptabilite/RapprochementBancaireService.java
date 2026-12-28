package tg.parcauto.api.comptabilite;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Rapprochement des comptes de tresorerie avec les releves.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class RapprochementBancaireService {

    private final LigneEcritureRepository lignes;

    public record Pointage(@NotEmpty @Size(max = 2000) List<Long> lignes, LocalDate date) {
    }

    @Transactional(readOnly = true)
    public List<MouvementRapprochement> rapprochement(String compte, LocalDate du, LocalDate au) {
        if (compte == null || !compte.matches("5[0-9]{1,11}")) {
            throw new BusinessException("Choisissez un compte de tresorerie (classe 5)");
        }
        return lignes.duCompte(compte, du, au).stream().map(l -> new MouvementRapprochement(l.getId(), l.getEcriture().getNumero(),
                l.getEcriture().getDateEcriture(), l.getEcriture().getLibelle(), l.getDebit(), l.getCredit(), l.getRapprocheLe())).toList();
    }

    public record MouvementRapprochement(Long id, String numero, LocalDate date, String libelle, BigDecimal debit, BigDecimal credit,
                                         LocalDate rapprocheLe) {
    }

    public record SoldeCompte(String compte, BigDecimal solde, BigDecimal soldePointe) {
    }

    @Transactional(readOnly = true)
    public SoldeCompte soldeCompte(String compte, LocalDate au) {
        BigDecimal solde = BigDecimal.ZERO;
        BigDecimal pointe = BigDecimal.ZERO;
        for (LigneEcriture l : lignes.duCompte(compte, LocalDate.of(1900, 1, 1), au)) {
            BigDecimal m = l.getDebit().subtract(l.getCredit());
            solde = solde.add(m);
            if (l.getRapprocheLe() != null && !l.getRapprocheLe().isAfter(au)) {
                pointe = pointe.add(m);
            }
        }
        return new SoldeCompte(compte, solde, pointe);
    }

    /** Pointe les lignes avec la date du releve, ou les depointe si la date est vide. */
    public int pointer(Pointage p) {
        int n = 0;
        for (LigneEcriture l : lignes.findAllById(p.lignes())) {
            if (!l.getCompte().startsWith("5")) {
                continue;
            }
            l.setRapprocheLe(p.date());
            n++;
        }
        return n;
    }
}
