package tg.parcauto.api.pointdevente.depense;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;

import java.util.List;

/**
 * Categories de depenses du point de vente : liste de base, puis celle de l'entreprise.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CategorieDepensePdvService {

    /** Liste de base proposee a chaque entreprise ; l'administrateur la complete ensuite. */
    private static final String[][] CATEGORIES_DE_BASE = {
            {"Salaires", "👥"}, {"Loyer", "🏠"}, {"Electricite", "⚡"}, {"Eau", "💧"},
            {"Internet et telephone", "📶"}, {"Transport et carburant", "⛽"}, {"Entretien et reparations", "🔧"},
            {"Fournitures et emballages", "📦"}, {"Impots et taxes", "🏛"}, {"Marketing et publicite", "📣"},
            {"Frais bancaires et mobile money", "🏦"}, {"Securite et gardiennage", "🛡"}, {"Autres depenses", "🧾"}
    };

    private final DepensePdvRepository repository;
    private final CategorieDepensePdvRepository categorieRepository;
    private final DepenseRecurrenteRepository recurrenteRepository;

    public record CategorieRequete(@NotBlank @Size(max = 80) String nom, @Size(max = 16) String icone,
                                   Integer ordre, Boolean actif) {
    }

    public record CategorieReponse(Long id, String nom, String icone, int ordre, boolean actif, long depenses) {
    }

    /** Categories de l'entreprise ; la liste de base est creee a la premiere consultation. */
    public List<CategorieReponse> categories() {
        List<CategorieDepensePdv> liste = categorieRepository.findAllByOrderByOrdreAscNomAsc();
        if (liste.isEmpty()) {
            int ordre = 0;
            for (String[] base : CATEGORIES_DE_BASE) {
                CategorieDepensePdv c = new CategorieDepensePdv();
                c.setNom(base[0]);
                c.setIcone(base[1]);
                c.setOrdre(ordre += 10);
                categorieRepository.save(c);
            }
            categorieRepository.flush();
            liste = categorieRepository.findAllByOrderByOrdreAscNomAsc();
        }
        return liste.stream().map(c -> new CategorieReponse(c.getId(), c.getNom(), c.getIcone(), c.getOrdre(),
                c.isActif(), repository.countByCategorieId(c.getId()))).toList();
    }

    public CategorieReponse creerCategorie(CategorieRequete r) {
        if (!categorieRepository.parNom(r.nom()).isEmpty()) {
            throw new BusinessException("La categorie " + r.nom().trim() + " existe deja");
        }
        CategorieDepensePdv c = new CategorieDepensePdv();
        appliquer(c, r);
        if (r.ordre() == null) {
            c.setOrdre(categorieRepository.findAllByOrderByOrdreAscNomAsc().stream()
                    .mapToInt(CategorieDepensePdv::getOrdre).max().orElse(0) + 10);
        }
        categorieRepository.saveAndFlush(c);
        return new CategorieReponse(c.getId(), c.getNom(), c.getIcone(), c.getOrdre(), c.isActif(), 0);
    }

    public CategorieReponse modifierCategorie(Long id, CategorieRequete r) {
        CategorieDepensePdv c = categorieRepository.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("Categorie de depense", id));
        if (categorieRepository.parNom(r.nom()).stream().anyMatch(o -> !o.getId().equals(id))) {
            throw new BusinessException("Une autre categorie s'appelle deja " + r.nom().trim());
        }
        appliquer(c, r);
        categorieRepository.flush();
        return new CategorieReponse(c.getId(), c.getNom(), c.getIcone(), c.getOrdre(), c.isActif(),
                repository.countByCategorieId(id));
    }

    /** Suppression d'une categorie jamais utilisee ; sinon, on la desactive. */
    public void supprimerCategorie(Long id) {
        CategorieDepensePdv c = categorieRepository.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("Categorie de depense", id));
        if (repository.countByCategorieId(id) > 0
                || recurrenteRepository.toutes().stream().anyMatch(r -> r.getCategorie().getId().equals(id))) {
            throw new BusinessException("La categorie " + c.getNom() + " est deja utilisee : desactivez-la plutot");
        }
        categorieRepository.delete(c);
    }

    private static void appliquer(CategorieDepensePdv c, CategorieRequete r) {
        c.setNom(r.nom().trim());
        c.setIcone(vide(r.icone()));
        if (r.ordre() != null) {
            c.setOrdre(r.ordre());
        }
        if (r.actif() != null) {
            c.setActif(r.actif());
        }
    }

    CategorieDepensePdv categorieActive(Long id) {
        CategorieDepensePdv c = categorieRepository.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("Categorie de depense", id));
        if (!c.isActif()) {
            throw new BusinessException("La categorie " + c.getNom() + " est desactivee");
        }
        return c;
    }

    private static String vide(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
