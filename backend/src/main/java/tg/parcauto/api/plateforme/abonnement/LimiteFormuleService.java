package tg.parcauto.api.plateforme.abonnement;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.util.HashMap;
import java.util.Map;

/**
 * Garde-fous de la formule payee : volumes a ne pas depasser et modules autorises.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class LimiteFormuleService {

    private final AbonnementRepository abonnements;
    private final JdbcTemplate jdbc;
    private final tg.parcauto.api.plateforme.installation.InstallationPrivee installation;

    /** Consommation d'une ressource face a la limite de la formule (nulle = illimitee). */
    public record Usage(String ressource, String libelle, long utilise, Integer limite) {
    }

    /**
     * Refuse la creation au-dela de la limite de la formule de l'entreprise
     * courante. Pendant l'essai, ou sans formule, rien n'est limite.
     */
    @Transactional(readOnly = true)
    public void verifierLimite(Ressource ressource) {
        Long entrepriseId = ContexteEntreprise.courante().orElse(null);
        if (entrepriseId == null) {
            return;
        }
        abonnements.findByEntrepriseId(entrepriseId)
                .filter(a -> !a.isEssai() && a.getFormule() != null)
                .ifPresent(a -> {
                    Integer limite = a.getFormule().limite(ressource);
                    if (limite != null) {
                        // Verrou par entreprise et par ressource jusqu'a la fin de la transaction de
                        // l'appelant : deux creations simultanees ne depassent pas la limite payee.
                        jdbc.query("select pg_advisory_xact_lock(?, ?)", rs -> null,
                                entrepriseId.intValue(), ressource.ordinal() + 1000);
                    }
                    if (limite != null && compter(ressource, entrepriseId) >= limite) {
                        throw new BusinessException("Votre formule " + a.getFormule().getNom() + " est limitee a "
                                + limite + " " + ressource.getLibelle().toLowerCase()
                                + " : passez a une formule superieure depuis Mon abonnement");
                    }
                });
    }

    /** Une fois l'abonnement paye, seuls les modules payes (compris ou en option) s'activent. */
    @Transactional(readOnly = true)
    public void verifierModuleAutorise(Long entrepriseId, ModuleApplicatif module) {
        if (installation.active()) {
            // Installation privee : la liste des modules de l'installation decide (ModuleService).
            return;
        }
        abonnements.findByEntrepriseId(entrepriseId)
                .filter(a -> !a.isEssai())
                .filter(a -> !a.modulesPayes().contains(module))
                .ifPresent(a -> {
                    throw new BusinessException("Le module " + module.getLibelle()
                            + " ne fait pas partie de votre abonnement : ajoutez-le depuis Mon abonnement");
                });
    }

    public long compter(Ressource r, Long entrepriseId) {
        Long n = jdbc.queryForObject(r.requeteComptage(), Long.class, entrepriseId);
        return n == null ? 0 : n;
    }

    public Map<Long, Long> compterParEntreprise(Ressource r) {
        Map<Long, Long> comptes = new HashMap<>();
        jdbc.query(r.requeteParEntreprise(), rs -> {
            comptes.put(rs.getLong(1), rs.getLong(2));
        });
        return comptes;
    }
}
