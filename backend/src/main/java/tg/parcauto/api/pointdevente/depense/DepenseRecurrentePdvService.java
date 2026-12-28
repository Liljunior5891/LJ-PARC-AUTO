package tg.parcauto.api.pointdevente.depense;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Depenses recurrentes du point de vente, proposees chaque mois tant qu'elles ne sont pas payees.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class DepenseRecurrentePdvService {

    private static final ZoneId FUSEAU = ZoneId.of("Africa/Lome");
    /** Mois en arriere examines pour les depenses recurrentes restees impayees. */
    private static final int MOIS_EN_ARRIERE = 12;
    private static final String[] MOIS = {"janvier", "fevrier", "mars", "avril", "mai", "juin", "juillet", "aout",
            "septembre", "octobre", "novembre", "decembre"};

    private final DepensePdvRepository repository;
    private final DepenseRecurrenteRepository recurrenteRepository;
    private final CategorieDepensePdvService categoriesDepense;

    public record RecurrenteRequete(
            @NotBlank @Size(max = 150) String libelle,
            @NotNull Long categorieId,
            @Size(max = 150) String beneficiaire,
            @NotNull @Positive BigDecimal montant,
            @Min(1) @Max(28) Integer jourEcheance,
            ModeSortie mode,
            /** Premier mois du (AAAA-MM). */
            @NotBlank @Size(min = 7, max = 7) String debut,
            /** Dernier mois du (AAAA-MM), vide si sans fin. */
            @Size(max = 7) String fin,
            Boolean actif,
            @Size(max = 255) String note) {
    }

    public record RecurrenteReponse(Long id, String libelle, Long categorieId, String categorieNom,
                                    String categorieIcone, String beneficiaire, BigDecimal montant, int jourEcheance,
                                    ModeSortie mode, String debut, String fin, boolean actif, String note,
                                    long paiements) {
    }

    /** Mois d'une depense recurrente encore a payer. */
    public record APayer(Long recurrenteId, String libelle, Long categorieId, String categorieNom,
                         String categorieIcone, String beneficiaire, BigDecimal montant, ModeSortie mode,
                         String periode, String periodeLibelle, LocalDate echeance, boolean enRetard) {
    }

    @Transactional(readOnly = true)
    public List<RecurrenteReponse> recurrentes() {
        return recurrenteRepository.toutes().stream().map(this::recurrente).toList();
    }

    public RecurrenteReponse creerRecurrente(RecurrenteRequete r) {
        DepenseRecurrente m = new DepenseRecurrente();
        appliquer(m, r);
        return recurrente(recurrenteRepository.saveAndFlush(m));
    }

    public RecurrenteReponse modifierRecurrente(Long id, RecurrenteRequete r) {
        DepenseRecurrente m = recurrenteRepository.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("Depense recurrente", id));
        appliquer(m, r);
        recurrenteRepository.flush();
        return recurrente(m);
    }

    public void supprimerRecurrente(Long id) {
        DepenseRecurrente m = recurrenteRepository.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("Depense recurrente", id));
        if (repository.countByRecurrenteId(id) > 0) {
            throw new BusinessException("Des paiements sont rattaches a " + m.getLibelle() + " : desactivez-la plutot");
        }
        recurrenteRepository.delete(m);
    }

    /** Mois dus et non payes des depenses recurrentes actives, jusqu'au mois en cours, les plus anciens d'abord. */
    @Transactional(readOnly = true)
    public List<APayer> aPayer() {
        LocalDate aujourdhui = LocalDate.now(FUSEAU);
        YearMonth courant = YearMonth.from(aujourdhui);
        Set<String> payes = new HashSet<>();
        for (Object[] l : repository.moisPayes()) {
            payes.add(l[0] + "/" + l[1]);
        }
        List<APayer> dus = new ArrayList<>();
        for (DepenseRecurrente m : recurrenteRepository.actives()) {
            YearMonth premier = YearMonth.from(m.getDebut());
            YearMonth borne = courant.minusMonths(MOIS_EN_ARRIERE - 1L);
            if (premier.isBefore(borne)) {
                premier = borne;
            }
            YearMonth dernier = m.getFin() == null ? courant : YearMonth.from(m.getFin());
            if (dernier.isAfter(courant)) {
                dernier = courant;
            }
            for (YearMonth mois = premier; !mois.isAfter(dernier); mois = mois.plusMonths(1)) {
                if (payes.contains(m.getId() + "/" + mois)) {
                    continue;
                }
                LocalDate echeance = mois.atDay(Math.min(m.getJourEcheance(), mois.lengthOfMonth()));
                dus.add(new APayer(m.getId(), m.getLibelle(), m.getCategorie().getId(), m.getCategorie().getNom(),
                        m.getCategorie().getIcone(), m.getBeneficiaire(), m.getMontant(), m.getMode(),
                        mois.toString(), libelleMois(mois), echeance, echeance.isBefore(aujourdhui)));
            }
        }
        dus.sort(java.util.Comparator.comparing(APayer::echeance).thenComparing(APayer::libelle));
        return dus;
    }

    private RecurrenteReponse recurrente(DepenseRecurrente m) {
        return new RecurrenteReponse(m.getId(), m.getLibelle(), m.getCategorie().getId(), m.getCategorie().getNom(),
                m.getCategorie().getIcone(), m.getBeneficiaire(), m.getMontant(), m.getJourEcheance(), m.getMode(),
                YearMonth.from(m.getDebut()).toString(), m.getFin() == null ? null : YearMonth.from(m.getFin()).toString(),
                m.isActif(), m.getNote(), repository.countByRecurrenteId(m.getId()));
    }

    private void appliquer(DepenseRecurrente m, RecurrenteRequete r) {
        if (r.mode() == ModeSortie.RESERVE) {
            throw new BusinessException("Une depense recurrente ne se paie pas par le fonds de reserve : "
                    + "choisissez ce moyen au moment de la payer");
        }
        YearMonth debut = mois(r.debut(), "premier mois");
        YearMonth fin = r.fin() == null || r.fin().isBlank() ? null : mois(r.fin(), "dernier mois");
        if (fin != null && fin.isBefore(debut)) {
            throw new BusinessException("Le dernier mois precede le premier");
        }
        if (m.getCategorie() == null || !m.getCategorie().getId().equals(r.categorieId())) {
            m.setCategorie(categoriesDepense.categorieActive(r.categorieId()));
        }
        m.setLibelle(r.libelle().trim());
        m.setBeneficiaire(vide(r.beneficiaire()));
        m.setMontant(r.montant().setScale(2, RoundingMode.HALF_UP));
        m.setJourEcheance(r.jourEcheance() == null ? 1 : r.jourEcheance());
        m.setMode(r.mode());
        m.setDebut(debut.atDay(1));
        m.setFin(fin == null ? null : fin.atDay(1));
        m.setActif(r.actif() == null || r.actif());
        m.setNote(vide(r.note()));
    }

    private static YearMonth mois(String valeur, String champ) {
        try {
            return YearMonth.parse(valeur.trim());
        } catch (RuntimeException e) {
            throw new BusinessException("Le " + champ + " doit etre au format AAAA-MM");
        }
    }

    static String libelleMois(YearMonth mois) {
        return MOIS[mois.getMonthValue() - 1] + " " + mois.getYear();
    }

    private static String vide(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
