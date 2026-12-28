package tg.parcauto.api.comptabilite;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Grand livre, balance, compte de resultat et bilan.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class LivreComptableService {

    private final LigneEcritureRepository lignes;
    private final PlanComptableService planComptable;

    public record MouvementCompte(Long ecritureId, String numero, String journal, LocalDate date, String libelle, String piece,
                                  BigDecimal debit, BigDecimal credit, BigDecimal solde) {
    }

    public record CompteDuLivre(String compte, String libelle, BigDecimal ouverture, BigDecimal debit, BigDecimal credit,
                                BigDecimal cloture, List<MouvementCompte> mouvements) {
    }

    @Transactional(readOnly = true)
    public List<CompteDuLivre> grandLivre(LocalDate du, LocalDate au, String compte) {
        Map<String, String> libelles = planComptable.libelles();
        Map<String, BigDecimal> ouverture = soldes(lignes.soldesAvant(du));
        Map<String, List<LigneEcriture>> parCompte = new TreeMap<>();
        for (LigneEcriture l : lignes.periode(du, au)) {
            if (compte == null || compte.isBlank() || l.getCompte().startsWith(compte)) {
                parCompte.computeIfAbsent(l.getCompte(), k -> new ArrayList<>()).add(l);
            }
        }
        List<CompteDuLivre> livre = new ArrayList<>();
        for (Map.Entry<String, List<LigneEcriture>> e : parCompte.entrySet()) {
            BigDecimal depart = ouverture.getOrDefault(e.getKey(), BigDecimal.ZERO);
            BigDecimal solde = depart;
            BigDecimal debit = BigDecimal.ZERO;
            BigDecimal credit = BigDecimal.ZERO;
            List<MouvementCompte> m = new ArrayList<>();
            for (LigneEcriture l : e.getValue()) {
                solde = solde.add(l.getDebit()).subtract(l.getCredit());
                debit = debit.add(l.getDebit());
                credit = credit.add(l.getCredit());
                EcritureComptable x = l.getEcriture();
                m.add(new MouvementCompte(x.getId(), x.getNumero(), x.getJournal(), x.getDateEcriture(),
                        l.getLibelle() != null ? x.getLibelle() + " - " + l.getLibelle() : x.getLibelle(), x.getPiece(),
                        l.getDebit(), l.getCredit(), solde));
            }
            livre.add(new CompteDuLivre(e.getKey(), libelles.get(e.getKey()), depart, debit, credit, solde, m));
        }
        return livre;
    }

    public record LigneBalance(String compte, String libelle, BigDecimal ouvertureDebit, BigDecimal ouvertureCredit,
                               BigDecimal mouvementDebit, BigDecimal mouvementCredit, BigDecimal soldeDebit, BigDecimal soldeCredit) {
    }

    @Transactional(readOnly = true)
    public List<LigneBalance> balance(LocalDate du, LocalDate au) {
        Map<String, String> libelles = planComptable.libelles();
        Map<String, BigDecimal> ouverture = soldes(lignes.soldesAvant(du));
        Map<String, BigDecimal[]> mouvements = new HashMap<>();
        for (Object[] t : lignes.totaux(du, au)) {
            mouvements.put((String) t[0], new BigDecimal[]{(BigDecimal) t[1], (BigDecimal) t[2]});
        }
        TreeMap<String, Boolean> tous = new TreeMap<>();
        ouverture.forEach((k, v) -> {
            if (v.signum() != 0) {
                tous.put(k, true);
            }
        });
        mouvements.keySet().forEach(k -> tous.put(k, true));
        List<LigneBalance> l = new ArrayList<>();
        for (String c : tous.keySet()) {
            BigDecimal o = ouverture.getOrDefault(c, BigDecimal.ZERO);
            BigDecimal[] m = mouvements.getOrDefault(c, new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            BigDecimal fin = o.add(m[0]).subtract(m[1]);
            l.add(new LigneBalance(c, libelles.get(c), o.max(BigDecimal.ZERO), o.min(BigDecimal.ZERO).negate(), m[0], m[1],
                    fin.max(BigDecimal.ZERO), fin.min(BigDecimal.ZERO).negate()));
        }
        return l;
    }

    @Transactional(readOnly = true)
    public List<EtatsFinanciers.Ligne> compteDeResultat(LocalDate du, LocalDate au) {
        Map<String, BigDecimal> s = new HashMap<>();
        for (Object[] t : lignes.totaux(du, au)) {
            s.put((String) t[0], ((BigDecimal) t[1]).subtract((BigDecimal) t[2]));
        }
        return EtatsFinanciers.resultat(s);
    }

    @Transactional(readOnly = true)
    public EtatsFinanciers.Bilan bilan(LocalDate au) {
        return EtatsFinanciers.bilan(soldes(lignes.soldesAvant(au.plusDays(1))));
    }

    static Map<String, BigDecimal> soldes(List<Object[]> totaux) {
        Map<String, BigDecimal> s = new HashMap<>();
        for (Object[] t : totaux) {
            s.put((String) t[0], ((BigDecimal) t[1]).subtract((BigDecimal) t[2]));
        }
        return s;
    }
}
