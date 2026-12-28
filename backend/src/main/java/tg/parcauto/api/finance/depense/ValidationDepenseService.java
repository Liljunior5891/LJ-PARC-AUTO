package tg.parcauto.api.finance.depense;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Validation des depenses du parc par l'administrateur.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ValidationDepenseService {

    private final DepenseRepository repository;
    private final ReglementFournisseurParcRepository reglements;
    private final com.fasterxml.jackson.databind.ObjectMapper json;
    private final DepenseService depenses;

    @Transactional(readOnly = true)
    public List<DepenseDto.Reponse> aValider() {
        List<Depense> liste = repository.enAttente();
        Map<Long, BigDecimal> regles = depenses.regles(liste.stream().filter(Depense::isAPayer).map(Depense::getId).toList());
        return liste.stream().map(d -> DepenseDto.Reponse.de(d, regles.get(d.getId()))).toList();
    }

    @Transactional(readOnly = true)
    public long nombreAValider() {
        return repository.countByStatut(StatutDepense.ATTENTE_ADMIN) + repository.countByCorrectionEnAttenteIsNotNull();
    }

    /** Approbation de l'administrateur : la depense compte dans les resultats. */
    public DepenseDto.Reponse valider(Long id) {
        Depense correction = depenses.charger(id);
        if (correction.getCorrectionEnAttente() != null) {
            // Correction approuvee : elle s'applique maintenant a la depense validee.
            DepenseDto.Requete requete;
            try {
                requete = json.readValue(correction.getCorrectionEnAttente(), DepenseDto.Requete.class);
            } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
                throw new BusinessException("Correction illisible : refusez-la et faites-la ressaisir");
            }
            correction.setCorrectionEnAttente(null);
            if (correction.getStatut() != StatutDepense.VALIDEE) {
                throw new BusinessException("La depense " + correction.getNumero() + " n'est plus validee :"
                        + " la correction ne s'applique pas. Refusez-la.");
            }
            depenses.appliquer(correction, requete);
            // Memes controles qu'une modification directe : des reglements ont pu arriver entre-temps.
            BigDecimal dejaRegle = reglements.regle(id);
            if (!correction.isAPayer() && dejaRegle.signum() > 0) {
                throw new BusinessException("Des reglements sont enregistres : la depense reste a payer");
            }
            if (dejaRegle.compareTo(correction.getMontant()) > 0) {
                throw new BusinessException("Le montant corrige est inferieur au total deja regle ("
                        + dejaRegle.setScale(0, RoundingMode.HALF_UP).toPlainString() + " F) : refusez la correction");
            }
            UtilisateurPrincipal admin = DepenseService.courant();
            correction.setApprouveePar(admin == null ? null : admin.getNomComplet());
            correction.setApprouveeLe(Instant.now());
            depenses.mettreAJourCompteurCamion(correction);
            return depenses.reponse(repository.save(correction));
        }
        Depense depense = enAttente(id);
        UtilisateurPrincipal admin = DepenseService.courant();
        depense.setStatut(StatutDepense.VALIDEE);
        depense.setApprouveePar(admin == null ? null : admin.getNomComplet());
        depense.setApprouveeLe(Instant.now());
        depenses.mettreAJourCompteurCamion(depense);
        return depenses.reponse(depense);
    }

    /** Refus de l'administrateur : un acompte saisi avec la depense est annule avec elle. */
    public DepenseDto.Reponse refuser(Long id, String motif) {
        Depense correction = depenses.charger(id);
        if (correction.getCorrectionEnAttente() != null) {
            // Correction refusee : la depense validee et ses reglements ne bougent pas.
            correction.setCorrectionEnAttente(null);
            UtilisateurPrincipal admin = DepenseService.courant();
            correction.setRefuseePar(admin == null ? null : admin.getNomComplet());
            correction.setRefuseeLe(Instant.now());
            correction.setMotifRefus("Correction refusee : " + motif.trim());
            return depenses.reponse(correction);
        }
        Depense depense = enAttente(id);
        UtilisateurPrincipal admin = DepenseService.courant();
        String nom = admin == null ? null : admin.getNomComplet();
        for (ReglementFournisseurParc r : reglements.findByDepenseIdOrderByDateReglementAscIdAsc(id)) {
            if (r.getStatut() == ReglementFournisseurParc.Statut.VALIDE) {
                r.setStatut(ReglementFournisseurParc.Statut.ANNULE);
                r.setAnnuleLe(Instant.now());
                r.setAnnulePar(nom);
                r.setMotifAnnulation("Depense refusee : " + motif.trim());
            }
        }
        depense.setStatut(StatutDepense.REFUSEE);
        depense.setRefuseePar(nom);
        depense.setRefuseeLe(Instant.now());
        depense.setMotifRefus(motif.trim());
        return depenses.reponse(depense);
    }

    private Depense enAttente(Long id) {
        Depense d = depenses.charger(id);
        if (d.getStatut() != StatutDepense.ATTENTE_ADMIN) {
            throw new BusinessException("La depense " + d.getNumero() + " n'attend pas de validation");
        }
        return d;
    }
}
