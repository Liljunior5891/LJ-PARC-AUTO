package tg.parcauto.api.agence.depense;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.agence.Agence;
import tg.parcauto.api.agence.PerimetreAgence;
import tg.parcauto.api.agence.tresorerie.RegistreService;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Totaux des depenses d'agence, par categorie et par mois.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class SyntheseDepenseAgenceService {

    private final DepenseAgenceRepository repository;
    private final CategorieDepenseAgenceRepository categories;
    private final PerimetreAgence perimetre;
    private final RegistreService registre;
    private final DepenseAgenceService depenses;

    public record TotalCategorie(Long categorieId, String categorie, long total, long nombre) {
    }

    public record TotalMois(String mois, String libelle, long total) {
    }

    /** Suivi mensuel : total du mois, repartition par categorie, comparaison avec les mois precedents. */
    public record Synthese(String mois, long total, List<TotalCategorie> parCategorie, List<TotalMois> mois6) {
    }

    @Transactional(readOnly = true)
    /** Chiffres de la liste filtree : total, repartition, moyenne, annulees et pieces manquantes. */
    public record Resume(long total, long nombre, long moyenne, long annulees, long montantAnnule, long sansJustificatif,
                         List<TotalCategorie> parCategorie) {
    }

    @Transactional(readOnly = true)
    public Resume resume(DepenseAgenceService.Filtres f) {
        List<DepenseAgence> lignes = repository.findAll(depenses.specification(f));
        Map<Long, String> noms = categories.findAll().stream()
                .collect(Collectors.toMap(CategorieDepenseAgence::getId, CategorieDepenseAgence::getNom));
        List<DepenseAgence> validees = lignes.stream().filter(d -> d.getStatut() == DepenseAgence.Statut.VALIDEE).toList();
        long total = validees.stream().mapToLong(DepenseAgence::getMontant).sum();
        List<DepenseAgence> annulees = lignes.stream().filter(d -> d.getStatut() == DepenseAgence.Statut.ANNULEE).toList();
        List<TotalCategorie> parCategorie = validees.stream()
                .collect(Collectors.groupingBy(DepenseAgence::getCategorieId)).entrySet().stream()
                .map(e -> new TotalCategorie(e.getKey(), noms.getOrDefault(e.getKey(), "?"),
                        e.getValue().stream().mapToLong(DepenseAgence::getMontant).sum(), e.getValue().size()))
                .sorted(java.util.Comparator.comparingLong(TotalCategorie::total).reversed())
                .toList();
        return new Resume(total, validees.size(), validees.isEmpty() ? 0 : Math.round((double) total / validees.size()),
                annulees.size(), annulees.stream().mapToLong(DepenseAgence::getMontant).sum(),
                validees.stream().filter(d -> d.getJustificatifChemin() == null).count(), parCategorie);
    }

    /** Total du mois, par categorie, et les six derniers mois pour comparer. */
    @Transactional(readOnly = true)
    public Synthese synthese(Long agenceId, String mois) {
        Set<Long> agences = agences(agenceId);
        YearMonth m = mois == null || mois.isBlank() ? YearMonth.from(registre.journee(Instant.now())) : YearMonth.parse(mois);
        Map<Long, String> noms = categories.findAll().stream().collect(Collectors.toMap(CategorieDepenseAgence::getId, CategorieDepenseAgence::getNom));
        if (agences.isEmpty()) {
            return new Synthese(m.toString(), 0, List.of(), List.of());
        }
        List<TotalCategorie> parCategorie = repository.parCategorie(agences, m.atDay(1), m.atEndOfMonth()).stream()
                .map(r -> new TotalCategorie((Long) r[0], noms.getOrDefault((Long) r[0], "?"), ((Number) r[1]).longValue(), ((Number) r[2]).longValue()))
                .sorted((a, b) -> Long.compare(b.total(), a.total()))
                .toList();
        List<TotalMois> mois6 = new ArrayList<>();
        for (int i = 5; i >= 0; i--) {
            YearMonth x = m.minusMonths(i);
            mois6.add(new TotalMois(x.toString(), libelleMois(x), repository.total(agences, x.atDay(1), x.atEndOfMonth())));
        }
        return new Synthese(m.toString(), parCategorie.stream().mapToLong(TotalCategorie::total).sum(), parCategorie, mois6);
    }

    /** Total des depenses validees, pour le tableau de bord. */
    @Transactional(readOnly = true)
    public long total(Set<Long> agences, LocalDate du, LocalDate au) {
        return agences.isEmpty() ? 0 : repository.total(agences, du, au);
    }

    static String libelleMois(YearMonth m) {
        String nom = m.getMonth().getDisplayName(TextStyle.FULL, Locale.FRANCE);
        return Character.toUpperCase(nom.charAt(0)) + nom.substring(1) + " " + m.getYear();
    }

    private Set<Long> agences(Long agenceId) {
        return agenceId != null ? Set.of(perimetre.exiger(agenceId).getId())
                : perimetre.visibles().stream().map(Agence::getId).collect(Collectors.toSet());
    }
}
