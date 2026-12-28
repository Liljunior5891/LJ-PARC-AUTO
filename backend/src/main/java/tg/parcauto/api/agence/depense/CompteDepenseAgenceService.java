package tg.parcauto.api.agence.depense;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.agence.Agence;
import tg.parcauto.api.agence.PerimetreAgence;
import tg.parcauto.api.agence.ReglageAgence;
import tg.parcauto.api.agence.ReglageAgenceRepository;
import tg.parcauto.api.agence.tresorerie.CompteAgence;
import tg.parcauto.api.agence.tresorerie.CompteAgenceRepository;
import tg.parcauto.api.agence.tresorerie.RegistreService;
import tg.parcauto.api.agence.tresorerie.TypeCompte;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Compte qui paie une depense d'agence : celui que l'on choisit, ou la petite caisse du caissier.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CompteDepenseAgenceService {

    private final PerimetreAgence perimetre;
    private final CompteAgenceRepository comptes;
    private final ReglageAgenceRepository reglages;

    /** Petite caisse de depenses du caissier dans une agence, et le plafond d'une depense. */
    public record PetiteCaisse(Long compteId, String libelle, long solde, long plafond) {
    }

    /**
     * Compte debite : la petite caisse de depenses affectee au caissier (dans la
     * limite du plafond), le compte choisi sinon.
     */
    CompteAgence compteDebite(Agence agence, Long compteId, long montant, UtilisateurPrincipal auteur) {
        if (caissierSeul()) {
            ReglageAgence reglage = reglages.findFirstByOrderByIdAsc().orElseGet(ReglageAgence::new);
            if (montant > reglage.getPlafondDepenseCaissier()) {
                throw new BusinessException("Une dépense de caissier est limitée à " + RegistreService.francs(reglage.getPlafondDepenseCaissier())
                        + " : demandez à votre superviseur");
            }
            return petiteCaisseDe(agence.getId(), auteur.getId())
                    .orElseThrow(() -> new BusinessException("Aucune petite caisse de dépenses ne vous est affectée à "
                            + agence.getNom() + " : demandez à l'administrateur de vous en ouvrir une"));
        }
        if (compteId == null) {
            throw new BusinessException("Choisissez le compte qui paie la dépense");
        }
        CompteAgence c = comptes.findById(compteId).orElseThrow(() -> ResourceNotFoundException.of("Compte", compteId));
        if (!c.getAgenceId().equals(agence.getId())) {
            throw new BusinessException("Le compte " + c.getLibelle() + " n'appartient pas à l'agence " + agence.getNom());
        }
        if (!c.isActif()) {
            throw new BusinessException("Le compte " + c.getLibelle() + " est désactivé");
        }
        return c;
    }

    private java.util.Optional<CompteAgence> petiteCaisseDe(Long agenceId, Long caissierId) {
        return comptes.findByAgenceIdIn(List.of(agenceId)).stream()
                .filter(c -> c.getType() == TypeCompte.PETITE_CAISSE && c.isActif() && caissierId.equals(c.getUtilisateurId()))
                .findFirst();
    }

    /** Petite caisse de depenses de l'utilisateur dans l'agence, nulle s'il n'en a pas. */
    @Transactional(readOnly = true)
    public PetiteCaisse petiteCaisse(Long agenceId, UtilisateurPrincipal u) {
        Agence agence = perimetre.exiger(agenceId);
        long plafond = reglages.findFirstByOrderByIdAsc().orElseGet(ReglageAgence::new).getPlafondDepenseCaissier();
        return petiteCaisseDe(agence.getId(), u.getId())
                .map(c -> new PetiteCaisse(c.getId(), c.getLibelle(), c.getSolde(), plafond)).orElse(null);
    }

    static boolean caissierSeul() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return true;
        }
        Set<String> roles = auth.getAuthorities().stream().map(a -> a.getAuthority()).collect(Collectors.toSet());
        return !roles.contains("ROLE_ADMIN") && !roles.contains("ROLE_SUPERVISEUR_AGENCE");
    }
}
