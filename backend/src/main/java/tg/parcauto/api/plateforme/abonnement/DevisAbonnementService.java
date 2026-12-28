package tg.parcauto.api.plateforme.abonnement;

import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Calcul du prix : la somme des modules choisis dans la formule, moins la remise de duree.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class DevisAbonnementService {

    private static final BigDecimal CENT = BigDecimal.valueOf(100);

    private final FormuleService formulesAbonnement;
    private final ParametresAbonnementService parametresAbonnement;

    /** Ligne de devis ou de facture : un module et son prix mensuel dans la formule. */
    public record Ligne(String module, String libelle, BigDecimal prixMensuel) {
    }

    public record DemandeDevis(@NotNull Long formuleId, @NotNull Periodicite periodicite,
                               List<ModuleApplicatif> modules) {
    }

    public record Devis(Long formuleId, String formuleNom, String periodicite, int mois,
                        List<String> modules, List<Ligne> lignes, BigDecimal mensualite,
                        BigDecimal sousTotal, BigDecimal remisePourcent, BigDecimal remise,
                        BigDecimal montant, String devise) {
    }

    public Devis devis(DemandeDevis d) {
        return devis(formulesAbonnement.formuleOuverte(d.formuleId()), d.periodicite(), d.modules());
    }

    Devis devis(Formule f, Periodicite periodicite, List<ModuleApplicatif> demandes) {
        return devis(f, periodicite, demandes, periodicite.getMois());
    }

    /** Devis sur {@code mois} mois, avec la remise de la periodicite atteinte. */
    Devis devis(Formule f, Periodicite periodicite, List<ModuleApplicatif> demandes, int mois) {
        Set<ModuleApplicatif> modules = demandes == null ? EnumSet.noneOf(ModuleApplicatif.class)
                : demandes.stream().filter(ModuleApplicatif::isDisponible)
                        .collect(Collectors.toCollection(() -> EnumSet.noneOf(ModuleApplicatif.class)));
        if (modules.isEmpty()) {
            throw new BusinessException("Choisissez au moins un module");
        }
        // Un module que la formule ne tarifie pas n'y est pas propose : jamais facture 0 par defaut.
        modules.stream().filter(m -> f.getPrix() == null || !f.getPrix().containsKey(m)).findFirst()
                .ifPresent(m -> {
                    throw new BusinessException("Le module " + m.getLibelle() + " n'est pas propose dans la formule "
                            + f.getNom());
                });
        // Chaque module se paie a son prix dans la formule choisie.
        List<Ligne> lignes = modules.stream()
                .map(m -> new Ligne(m.name(), m.getLibelle(), f.prixDe(m)))
                .toList();
        BigDecimal mensualite = lignes.stream().map(Ligne::prixMensuel).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal sousTotal = mensualite.multiply(BigDecimal.valueOf(mois));
        ParametresAbonnement p = parametresAbonnement.parametres();
        BigDecimal pourcent = p.remise(periodicite);
        BigDecimal remise = sousTotal.multiply(pourcent).divide(CENT, 0, RoundingMode.HALF_UP);
        return new Devis(f.getId(), f.getNom(), periodicite.name(), mois,
                modules.stream().map(Enum::name).toList(), lignes, mensualite, sousTotal, pourcent, remise,
                sousTotal.subtract(remise), p.getDevise());
    }
}
