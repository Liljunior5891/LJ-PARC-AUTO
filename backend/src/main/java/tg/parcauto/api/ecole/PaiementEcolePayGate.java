package tg.parcauto.api.ecole;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.LimiteurRequetes;
import tg.parcauto.api.plateforme.abonnement.paygate.PayGateClient;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.time.Duration;
import java.util.List;

/**
 * Deroule le paiement de la scolarite chez PayGate, hors transaction. Seul l'etat
 * redemande a PayGate compte : quand le parent attend, au rappel (identifiant
 * ECO...) et par une verification periodique.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PaiementEcolePayGate {

    private final EnLigneEcoleService service;
    private final PayGateClient payGate;
    private final LimiteurRequetes limiteur;
    private final JdbcTemplate jdbc;

    public EnLigneEcoleService.Etat payer(Long parentId, Long eleveId, EnLigneEcoleService.Demande d) {
        limiteur.exiger("ecole-paiement:" + parentId, 10, Duration.ofMinutes(10), "Trop d'essais : patientez quelques minutes");
        EnLigneEcoleService.Preparee p = service.preparer(parentId, eleveId, d);
        PayGateClient.Demande reponse;
        try {
            reponse = payGate.demanderPaiement(p.telephone(), p.montant(), p.identifiant(), p.reseau(), p.description());
        } catch (PayGateClient.SansReponse e) {
            // La demande a pu partir quand meme : elle reste en attente, la verification periodique tranche.
            return service.etat(parentId, p.identifiant());
        } catch (BusinessException e) {
            service.echouer(p.identifiant());
            throw e;
        }
        if (reponse.statut() != PayGateClient.DEMANDE_ENREGISTREE) {
            service.echouer(p.identifiant());
            throw new BusinessException(reponse.statut() == 4 ? "Numero ou reseau refuse par PayGate : verifiez-les"
                    : "Demande de paiement refusee par PayGate : reessayez plus tard");
        }
        return service.etat(parentId, p.identifiant());
    }

    /** Le parent attend sur sa page : l'etat est redemande a PayGate. */
    public EnLigneEcoleService.Etat suivre(Long parentId, String identifiant) {
        EnLigneEcoleService.Etat e = service.etat(parentId, identifiant);
        if (EnLigneEcoleService.ATTENTE.equals(e.statut()) && payGate.actif()) {
            try {
                limiteur.exiger("ecole-verif:" + identifiant, 60, Duration.ofMinutes(5), "Verification trop frequente");
                PayGateClient.Etat etat = payGate.etat(identifiant);
                service.appliquer(identifiant, etat.statut(), etat.txReference());
            } catch (RuntimeException x) {
                log.debug("Verification PayGate {} reportee : {}", identifiant, x.getMessage());
            }
        }
        return service.etat(parentId, identifiant);
    }

    public void rappel(String identifiant) {
        if (identifiant == null || !identifiant.matches("^ECO[0-9A-F]{24}$")) {
            return;
        }
        jdbc.queryForList("select entreprise_id from ecl_paiement_en_ligne where identifiant = ? and statut <> 'PAYE'", Long.class, identifiant)
                .stream().findFirst().ifPresent(e -> verifier(e, identifiant, false));
    }

    /** Filet de securite ; sans paiement deux heures apres, et PayGate l'ayant confirme, la demande est close. */
    @Scheduled(fixedDelay = 120_000, initialDelay = 110_000)
    public void verifierEnAttente() {
        if (!payGate.actif()) {
            return;
        }
        List<Object[]> enAttente = jdbc.query("""
                select entreprise_id, identifiant, cree_le < now() - interval '2 hours'
                from ecl_paiement_en_ligne
                where statut = 'ATTENTE' or (statut = 'ECHOUE' and cree_le > now() - interval '1 hour')
                """, (rs, i) -> new Object[]{rs.getLong(1), rs.getString(2), rs.getBoolean(3)});
        enAttente.forEach(l -> verifier((Long) l[0], (String) l[1], (Boolean) l[2]));
    }

    private void verifier(Long entrepriseId, String identifiant, boolean clore) {
        try {
            PayGateClient.Etat etat = payGate.etat(identifiant);
            ContexteEntreprise.definir(entrepriseId);
            service.appliquer(identifiant, etat.statut(), etat.txReference());
            if (clore) {
                service.echouer(identifiant);
            }
        } catch (RuntimeException e) {
            log.warn("Verification PayGate {} impossible : {}", identifiant, e.getMessage());
        } finally {
            ContexteEntreprise.effacer();
        }
    }
}
