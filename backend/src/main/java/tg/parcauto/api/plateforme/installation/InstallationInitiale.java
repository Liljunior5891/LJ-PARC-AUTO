package tg.parcauto.api.plateforme.installation;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tg.parcauto.api.plateforme.abonnement.AbonnementService;
import tg.parcauto.api.plateforme.entreprise.Entreprise;
import tg.parcauto.api.plateforme.entreprise.EntrepriseRepository;
import tg.parcauto.api.plateforme.inscription.InscriptionService;
import tg.parcauto.api.plateforme.module.EntrepriseModuleRepository;
import tg.parcauto.api.plateforme.module.ModuleService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.util.ArrayList;
import java.util.List;

/**
 * Demarrage d'une installation privee.
 * <p>
 * Au premier demarrage, cree l'entreprise du client comme une inscription :
 * fiche societe, administrateur (mot de passe provisoire, a changer a la
 * premiere connexion) et modules de l'installation avec leur type d'activite.
 * <p>
 * A chaque demarrage ensuite, l'abonnement reste permanent et les modules
 * ajoutes a NOVA_MODULES depuis la derniere fois s'activent (pas ceux que
 * l'administrateur a lui-meme desactives). Un module retire
 * de la liste n'est pas desactive (ses donnees restent), mais ne peut plus
 * etre reactive.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InstallationInitiale implements ApplicationRunner {

    private final InstallationPrivee installation;
    private final EntrepriseRepository entreprises;
    private final InscriptionService inscription;
    private final ModuleService modules;
    private final EntrepriseModuleRepository souscriptions;
    private final AbonnementService abonnements;
    private final TransactionTemplate transaction;

    @Override
    public void run(ApplicationArguments args) {
        if (!installation.active()) {
            return;
        }
        ContexteEntreprise.enModeSysteme(() -> {
            transaction.executeWithoutResult(statut -> preparer());
            return null;
        });
    }

    private void preparer() {
        List<Entreprise> existantes = entreprises.findAll();
        if (existantes.size() > 1) {
            throw new IllegalStateException("Installation privee : la base contient " + existantes.size()
                    + " entreprises, une seule est attendue. Cette base vient-elle du service en ligne ?");
        }
        Long entrepriseId;
        if (existantes.isEmpty()) {
            String email = inscription.inscrire(new InscriptionService.Demande(installation.entreprise(), null, null,
                    "Administrateur", null, installation.adminEmail(), installation.adminMotDePasse(),
                    new ArrayList<>(installation.modules().keySet()), installation.modules()), null, true);
            entrepriseId = entreprises.findAll().get(0).getId();
            log.warn("Installation privee : entreprise « {} » creee avec l'administrateur {} ;"
                    + " son mot de passe provisoire est a changer a la premiere connexion", installation.entreprise(), email);
        } else {
            entrepriseId = existantes.get(0).getId();
            installation.modules().forEach((module, variante) -> {
                // Seulement un module jamais souscrit : celui que l'administrateur a desactive le reste.
                if (souscriptions.findByEntrepriseIdAndModule(entrepriseId, module).isEmpty()) {
                    modules.activer(entrepriseId, module, variante);
                    log.info("Installation privee : module {} active", module.getLibelle());
                }
            });
        }
        abonnements.rendrePermanent(entrepriseId, installation.modules().keySet());
    }
}
