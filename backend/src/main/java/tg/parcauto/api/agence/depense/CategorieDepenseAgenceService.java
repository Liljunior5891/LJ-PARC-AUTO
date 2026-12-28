package tg.parcauto.api.agence.depense;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.agence.InitialisationAgence;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;

import java.util.List;

/**
 * Categories de depenses des agences.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CategorieDepenseAgenceService {

    /** Categories du cahier des charges, posees a la premiere utilisation. */
    private static final List<String> CATEGORIES = List.of("Loyer", "Eau", "Électricité", "Transport", "Internet", "Salaires",
            "Fournitures", "Maintenance", "Frais bancaires", "Frais financiers", "Autres charges");

    private final CategorieDepenseAgenceRepository categories;
    private final InitialisationAgence initialisation;

    public record CategorieRequete(@NotBlank @Size(max = 80) String nom, Integer ordre, Boolean actif) {
    }

    public record CategorieDto(Long id, String nom, int ordre, boolean actif) {
    }

    public List<CategorieDto> categories() {
        initialisation.assurer();
        if (categories.count() == 0) {
            int ordre = 0;
            for (String nom : CATEGORIES) {
                CategorieDepenseAgence c = new CategorieDepenseAgence();
                c.setNom(nom);
                c.setOrdre(ordre += 10);
                categories.save(c);
            }
        }
        return categories.findAllByOrderByOrdreAscNomAsc().stream().map(c -> new CategorieDto(c.getId(), c.getNom(), c.getOrdre(), c.isActif())).toList();
    }

    public CategorieDto enregistrerCategorie(Long id, CategorieRequete r) {
        String nom = r.nom().trim();
        if (id == null ? categories.existsByNomIgnoreCase(nom) : categories.existsByNomIgnoreCaseAndIdNot(nom, id)) {
            throw new BusinessException("La catégorie " + nom + " existe déjà");
        }
        CategorieDepenseAgence c = id == null ? new CategorieDepenseAgence()
                : categories.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Catégorie", id));
        c.setNom(nom);
        if (r.ordre() != null) {
            c.setOrdre(r.ordre());
        } else if (id == null) {
            c.setOrdre(categories.findAll().stream().mapToInt(CategorieDepenseAgence::getOrdre).max().orElse(0) + 10);
        }
        if (r.actif() != null) {
            c.setActif(r.actif());
        }
        c = categories.save(c);
        return new CategorieDto(c.getId(), c.getNom(), c.getOrdre(), c.isActif());
    }
}
