package tg.parcauto.api.agence;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import tg.parcauto.api.agence.tresorerie.CompteService;
import tg.parcauto.api.plateforme.entreprise.Entreprise;
import tg.parcauto.api.plateforme.entreprise.EntrepriseRepository;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.text.Normalizer;
import java.util.Locale;

/**
 * A l'activation du module Agences (inscription, super-administrateur ou administrateur),
 * l'entreprise qui n'a encore aucune agence en recoit une, a son nom, avec ses comptes.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AgenceParDefaut {

    private final AgenceRepository agences;
    private final EntrepriseRepository entreprises;
    private final InitialisationAgence initialisation;
    private final CompteService comptes;
    private final PlatformTransactionManager transactions;

    /** Apres validation de l'activation : nouvelle transaction, ouverte dans le contexte de l'entreprise. */
    @TransactionalEventListener(fallbackExecution = true)
    public void apresActivation(ModuleService.ModuleActive evenement) {
        if (evenement.module() != ModuleApplicatif.AGENCES) {
            return;
        }
        Long entrepriseId = evenement.entrepriseId();
        try {
            TransactionTemplate tx = new TransactionTemplate(transactions);
            tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            String nom = ContexteEntreprise.enModeSysteme(() -> tx.execute(statut ->
                    entreprises.findById(entrepriseId).map(Entreprise::getNom).orElse(null)));
            if (nom == null || nom.isBlank()) {
                return;
            }
            ContexteEntreprise.pourEntreprise(entrepriseId, () -> tx.execute(statut -> {
                initialisation.assurer();
                if (agences.count() > 0) {
                    return null;
                }
                Agence agence = new Agence();
                agence.setCode(code(nom));
                agence.setNom(nom.trim().length() > 120 ? nom.trim().substring(0, 120) : nom.trim());
                agence = agences.saveAndFlush(agence);
                comptes.synchroniser(agence);
                return null;
            }));
        } catch (RuntimeException e) {
            // L'activation est deja validee : l'administrateur pourra creer l'agence lui-meme.
            log.warn("Agence par defaut non creee pour l'entreprise {} : {}", entrepriseId, e.getMessage());
        }
    }

    /** Code court tire du nom : lettres et chiffres en majuscules, 20 caracteres au plus. */
    static String code(String nom) {
        String sansAccents = Normalizer.normalize(nom, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        String code = sansAccents.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "-").replaceAll("^-|-$", "");
        if (code.length() > 20) {
            code = code.substring(0, 20).replaceAll("-$", "");
        }
        return code.isEmpty() ? "AGENCE-1" : code;
    }
}
