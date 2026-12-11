package tg.parcauto.api.marketplace.paiement;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.marketplace.CommandeEnLigne;

import java.util.Optional;

/**
 * Point d'entree du paiement en ligne. Sans fournisseur configure, le mobile
 * money n'est simplement pas propose aux clients : seules restent les
 * commandes payees au retrait ou a la livraison.
 */
@Service
public class PaiementService {

    private final Optional<FournisseurPaiement> fournisseur;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    public PaiementService(ObjectProvider<FournisseurPaiement> fournisseurs, org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.fournisseur = Optional.ofNullable(fournisseurs.getIfAvailable());
        this.jdbc = jdbc;
    }

    public boolean disponible() {
        return fournisseur.map(FournisseurPaiement::actif).orElse(false);
    }

    public boolean simule() {
        return fournisseur.map(FournisseurPaiement::simule).orElse(false);
    }

    /** Lance le paiement d'une commande et note sa reference ; renvoie l'adresse de paiement. */
    public String initier(CommandeEnLigne commande) {
        FournisseurPaiement f = fournisseur.orElseThrow(() ->
                new BusinessException("Le paiement en ligne n'est pas disponible pour le moment"));
        FournisseurPaiement.Initiation initiation = f.initier(commande);
        // Relance : l'ancienne transaction peut encore aboutir, sa reference reste reconnue.
        String ancienne = commande.getReferencePaiement();
        if (ancienne != null && !ancienne.equals(initiation.reference())) {
            String liste = commande.getReferencesPrecedentes() == null ? ancienne
                    : commande.getReferencesPrecedentes() + "," + ancienne;
            commande.setReferencesPrecedentes(liste.length() > 1000 ? liste.substring(liste.length() - 1000) : liste);
        }
        commande.setReferencePaiement(initiation.reference());
        // Une relance apres un echec (expire, annule) redevient un paiement en attente.
        commande.setStatutPaiement(CommandeEnLigne.StatutPaiement.EN_ATTENTE);
        return initiation.urlPaiement();
    }

    /**
     * Paiement confirme par le fournisseur : la reference doit etre celle de la
     * transaction lancee pour cette commande.
     */
    public void confirmer(CommandeEnLigne commande, String reference, java.math.BigDecimal montantPaye) {
        // Montant regle compare au total : une transaction partielle ne paie pas la commande.
        // (Au branchement d'un agregateur : verifier aussi la signature du rappel, la devise, et
        // l'unicite de l'identifiant de transaction.)
        if (montantPaye == null || commande.getTotal() == null || montantPaye.compareTo(commande.getTotal()) < 0) {
            throw new BusinessException("Montant paye insuffisant pour la commande " + commande.getNumero());
        }
        boolean courante = reference != null && reference.equals(commande.getReferencePaiement());
        boolean precedente = reference != null && commande.getReferencesPrecedentes() != null
                && java.util.Arrays.asList(commande.getReferencesPrecedentes().split(",")).contains(reference);
        if (!courante && !precedente) {
            throw new BusinessException("Reference de paiement inconnue pour cette commande");
        }
        if (commande.isPayeeEnLigne()) {
            // Deja payee : une seconde transaction confirmee est un double paiement a rembourser.
            org.slf4j.LoggerFactory.getLogger(PaiementService.class).warn(
                    "Commande {} deja payee en ligne : la transaction {} est un double paiement a rembourser",
                    commande.getNumero(), reference);
            return;
        }
        commande.setStatutPaiement(CommandeEnLigne.StatutPaiement.PAYEE);
        commande.setPayeeEnLigne(true);
        // L'argent arrive sur le compte de Nova : la commission est figee ici, le reste sera reverse.
        java.math.BigDecimal taux = jdbc.query(
                "select marketplace_commission_taux from plateforme_parametres where id = 1",
                rs -> rs.next() ? rs.getBigDecimal(1) : java.math.BigDecimal.ZERO);
        commande.setCommissionTaux(taux);
        commande.setCommissionMontant(commande.getTotal().multiply(taux)
                .divide(java.math.BigDecimal.valueOf(100), 0, java.math.RoundingMode.HALF_UP));
    }
}
