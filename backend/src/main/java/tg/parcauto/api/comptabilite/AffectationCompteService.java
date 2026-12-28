package tg.parcauto.api.comptabilite;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.finance.depense.CategorieChargeRepository;
import tg.parcauto.api.finance.depense.CategorieDepense;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.pointdevente.depense.CategorieDepensePdvRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Compte de charge de chaque categorie de depenses.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class AffectationCompteService {

    private final AffectationCompteRepository affectations;
    private final CategorieDepensePdvRepository categoriesPdv;
    private final CategorieChargeRepository categoriesCharge;
    private final ModuleService modules;

    public record Affectation(String cle, String module, String categorie, String compte) {
    }

    public record AffectationRequete(@NotBlank @Size(max = 40) String cle,
                                     @NotBlank @Pattern(regexp = "6[0-9]{1,11}", message = "Choisissez un compte de charge (classe 6)") String compte) {
    }

    public List<Affectation> affectations() {
        Long entreprise = ContexteEntreprise.exiger();
        Map<String, String> choisis = affectations.findAll().stream()
                .collect(Collectors.toMap(AffectationCompte::getCle, AffectationCompte::getCompte));
        List<Affectation> l = new ArrayList<>();
        if (modules.estActif(entreprise, ModuleApplicatif.POINT_DE_VENTE)) {
            categoriesPdv.findAllByOrderByOrdreAscNomAsc().forEach(c -> l.add(new Affectation("PDV:" + c.getId(), "Point de vente",
                    c.getNom(), choisis.getOrDefault("PDV:" + c.getId(), PlanSyscohada.CHARGES_DIVERSES))));
        }
        if (modules.estActif(entreprise, ModuleApplicatif.GESTION_PARC)) {
            for (CategorieDepense c : CategorieDepense.values()) {
                if (c == CategorieDepense.CHARGE_GENERALE) {
                    continue;
                }
                l.add(new Affectation("PARC:" + c.name(), "Parc automobile", c.getLibelle(), choisis.getOrDefault("PARC:" + c.name(),
                        PlanSyscohada.CHARGES_PARC.getOrDefault(c.name(), PlanSyscohada.CHARGES_DIVERSES))));
            }
            categoriesCharge.findAllByOrderByOrdreAscNomAsc().forEach(c -> l.add(new Affectation("CHARGE:" + c.getId(),
                    "Parc automobile", c.getNom(), choisis.getOrDefault("CHARGE:" + c.getId(), PlanSyscohada.CHARGES_DIVERSES))));
        }
        return l;
    }

    public void affecter(AffectationRequete r) {
        if (!r.cle().matches("(PDV|CHARGE):[0-9]+|PARC:[A-Z_]+")) {
            throw new BusinessException("Categorie inconnue");
        }
        AffectationCompte a = affectations.findByCle(r.cle()).orElseGet(AffectationCompte::new);
        a.setCle(r.cle());
        a.setCompte(r.compte());
        affectations.save(a);
    }
}
