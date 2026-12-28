package tg.parcauto.api.marketplace.paiement;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.LimiteurRequetes;
import tg.parcauto.api.marketplace.PaiementPayGateCommandeService;
import tg.parcauto.api.plateforme.abonnement.paygate.PayGateClient;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Deroule le paiement PayGate d'une commande en ligne, hors transaction : la commande est
 * enregistree d'abord, puis la demande part sur le telephone du client. Le paiement est confirme
 * par l'etat redemande a PayGate : a la visite du suivi, au rappel (identifiant MKT...) et par une
 * verification periodique. Sans identifiant MKT (autre fournisseur), rien ne se passe ici.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PayGateCommandes {

    private final PaiementPayGateCommandeService paiementsPayGateCommande;
    private final PayGateClient payGate;
    private final LimiteurRequetes limiteur;
    private final JdbcTemplate jdbc;

    /**
     * Envoie la demande de paiement d'une commande qui l'attend. Un refus est leve (relance),
     * sauf {@code silencieux} (commande juste passee : son suivi montre alors l'echec).
     */
    public void envoyer(String jeton, boolean silencieux) {
        PaiementPayGateCommandeService.DemandePayGate d = paiementsPayGateCommande.demandePayGate(jeton);
        if (d == null) {
            return;
        }
        paiementsPayGateCommande.noterDemandePayGate(d);
        String motif;
        boolean refusee = true;
        try {
            PayGateClient.Demande r = payGate.demanderPaiement(d.telephone(), d.montant(), d.identifiant(), d.reseau(),
                    d.description());
            if (r.statut() == PayGateClient.DEMANDE_ENREGISTREE) {
                return;
            }
            if (r.statut() == 2) {
                log.error("PayGate refuse la cle configuree (PAYGATE_AUTH_TOKEN)");
            }
            motif = r.statut() == 4 ? "Numero ou reseau refuse par PayGate : verifiez-les"
                    : "Demande de paiement refusee par PayGate : reessayez plus tard";
        } catch (BusinessException e) {
            // Sans reponse, la demande a pu partir quand meme : elle reste suivie.
            refusee = false;
            motif = "PayGate ne repond pas : si la demande arrive sur votre telephone, validez-la ; sinon reessayez";
        }
        paiementsPayGateCommande.paiementNonEnvoye(d.id(), d.identifiant(), refusee);
        if (!silencieux) {
            throw new BusinessException(motif);
        }
    }

    /** Visite du suivi : les demandes encore en cours de la commande sont reverifiees aupres de PayGate. */
    public void verifier(String jeton) {
        if (!payGate.actif()) {
            return;
        }
        List<Map<String, Object>> enCours = jdbc.queryForList("""
                select p.reference, p.entreprise_id, p.commande_id from mkt_paiement_paygate p
                join mkt_commande c on c.id = p.commande_id
                where c.jeton = ? and p.etat = 'EN_COURS'
                """, jeton);
        // L'entreprise de la commande est deja celle du lien de suivi.
        for (Map<String, Object> l : enCours) {
            String identifiant = (String) l.get("reference");
            try {
                limiteur.exiger("mkt-paygate-verif:" + identifiant, 40, Duration.ofMinutes(5), "Verification trop frequente");
                paiementsPayGateCommande.appliquerEtatPayGate(((Number) l.get("commande_id")).longValue(), identifiant,
                        payGate.etat(identifiant).statut());
            } catch (RuntimeException e) {
                log.debug("Verification PayGate {} reportee : {}", identifiant, e.getMessage());
            }
        }
    }

    /** Rappel de PayGate : la demande est retrouvee, puis son etat redemande. */
    public void rappel(String identifiant) {
        if (identifiant == null || !identifiant.matches("^MKT[0-9A-F]{24}$")) {
            return;
        }
        jdbc.queryForList("""
                select reference, entreprise_id, commande_id from mkt_paiement_paygate
                where reference = ? and etat = 'EN_COURS'
                """, identifiant).forEach(this::appliquer);
    }

    /**
     * Filet de securite : toute demande encore en cours depuis moins de 3 jours est reverifiee,
     * y compris apres une relance ou l'annulation de la commande (un paiement tardif est alors
     * a rembourser).
     */
    @Scheduled(fixedDelay = 120_000, initialDelay = 100_000)
    public void verifierEnAttente() {
        if (!payGate.actif()) {
            return;
        }
        jdbc.queryForList("""
                select reference, entreprise_id, commande_id from mkt_paiement_paygate
                where etat = 'EN_COURS' and cree_le > now() - interval '3 days'
                """).forEach(this::appliquer);
    }

    private void appliquer(Map<String, Object> demande) {
        String identifiant = (String) demande.get("reference");
        try {
            int statut = payGate.etat(identifiant).statut();
            ContexteEntreprise.definir(((Number) demande.get("entreprise_id")).longValue());
            paiementsPayGateCommande.appliquerEtatPayGate(((Number) demande.get("commande_id")).longValue(), identifiant, statut);
        } catch (RuntimeException e) {
            log.warn("Verification PayGate {} impossible : {}", identifiant, e.getMessage());
        } finally {
            ContexteEntreprise.effacer();
        }
    }
}
