package tg.parcauto.api.marketplace;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.marketplace.CommandeEnLigne.Statut;
import tg.parcauto.api.marketplace.paiement.PaiementService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.pointdevente.restauration.Commande;

import java.math.BigDecimal;
import java.util.List;

/**
 * Etat des paiements PayGate des commandes en ligne. Les echanges avec PayGate se font
 * hors transaction, dans PayGateCommandes.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PaiementPayGateCommandeService {

    private final CommandeEnLigneRepository repository;
    private final BoutiqueService boutiqueService;
    private final PaiementService paiementService;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final CommandeEnLigneCaisseService commandesEnCaisse;
    private final SuiviCommandeEnLigneService suiviCommande;

    @Transactional(readOnly = true)
    public long enCours() {
        return repository.countByStatut(Statut.CONFIRMEE) + repository.countByStatut(Statut.PRETE)
                + repository.countByStatut(Statut.EN_LIVRAISON);
    }

    /** Demande PayGate a envoyer pour une commande, ou null si elle n'en attend pas. */
    public record DemandePayGate(Long id, String identifiant, String telephone, String reseau, long montant,
                                 String description) {
    }

    @Transactional(readOnly = true)
    public DemandePayGate demandePayGate(String jeton) {
        CommandeEnLigne c = suiviCommande.parJeton(jeton);
        if (!suiviCommande.attendPaiement(c) || c.getStatutPaiement() != CommandeEnLigne.StatutPaiement.EN_ATTENTE
                || c.getReferencePaiement() == null || !c.getReferencePaiement().startsWith("MKT")) {
            return null;
        }
        return new DemandePayGate(c.getId(), c.getReferencePaiement(), c.getTelephonePaiement(), c.getReseauPaiement(),
                c.getTotal().longValueExact(), "Commande " + c.getNumero() + " - " + boutiqueService.courante().getNom());
    }

    /** Demande PayGate enregistree avant son envoi : elle est suivie jusqu'a son etat final. */
    public void noterDemandePayGate(DemandePayGate d) {
        jdbc.update("""
                insert into mkt_paiement_paygate (reference, entreprise_id, commande_id, montant)
                values (?, ?, ?, ?) on conflict (reference) do nothing
                """, d.identifiant(), ContexteEntreprise.exiger(), d.id(), BigDecimal.valueOf(d.montant()));
    }

    /**
     * La demande n'a pas abouti chez PayGate : le client pourra relancer. Refusee, elle est close ;
     * sans reponse (delai depasse), elle a pu etre enregistree et reste suivie.
     */
    public void paiementNonEnvoye(Long id, String identifiant, boolean refusee) {
        if (refusee) {
            jdbc.update("update mkt_paiement_paygate set etat = 'NON_ENVOYE' where reference = ? and etat = 'EN_COURS'",
                    identifiant);
        }
        repository.findById(id).filter(c -> identifiant.equals(c.getReferencePaiement())
                        && c.getStatutPaiement() == CommandeEnLigne.StatutPaiement.EN_ATTENTE)
                .ifPresent(c -> c.setStatutPaiement(CommandeEnLigne.StatutPaiement.ECHOUEE));
    }

    /**
     * Etat d'une demande redemande a PayGate (rappel, verification periodique ou visite du client).
     * La demande et la commande sont verrouillees : un paiement n'est compte qu'une fois, meme si
     * le rappel, la page de suivi et la verification periodique arrivent ensemble.
     */
    public void appliquerEtatPayGate(Long id, String identifiant, int statut) {
        String etat = switch (statut) {
            case tg.parcauto.api.plateforme.abonnement.paygate.PayGateClient.PAYE -> "PAYE";
            case tg.parcauto.api.plateforme.abonnement.paygate.PayGateClient.EXPIRE -> "EXPIRE";
            case tg.parcauto.api.plateforme.abonnement.paygate.PayGateClient.ANNULE -> "ANNULE";
            default -> null;
        };
        if (etat == null) {
            return;
        }
        List<String> enCours = jdbc.queryForList("""
                select etat from mkt_paiement_paygate where reference = ? and commande_id = ? for update
                """, String.class, identifiant, id);
        if (enCours.isEmpty() || !"EN_COURS".equals(enCours.get(0))) {
            return;
        }
        CommandeEnLigne c = repository.verrouiller(id).orElse(null);
        if (c == null) {
            return;
        }
        boolean aRembourser = false;
        if ("PAYE".equals(etat)) {
            if (c.isPayeeEnLigne() || c.getStatutPaiement() == CommandeEnLigne.StatutPaiement.PAYEE) {
                // Deja payee par une autre demande, ou reglee en caisse : cet argent est rendu au client.
                aRembourser = true;
                org.slf4j.LoggerFactory.getLogger(CommandeEnLigneService.class).warn(
                        "Commande {} deja reglee : le paiement PayGate {} est a rembourser", c.getNumero(), identifiant);
            } else {
                // Montant demande a PayGate = total de la commande, fixe par le serveur. Une commande
                // deja annulee devient « payee puis annulee » : Nova rembourse le client.
                paiementService.confirmer(c, identifiant, c.getTotal());
                commandesEnCaisse.apresPaiement(c);
            }
        } else if (identifiant.equals(c.getReferencePaiement())
                && c.getStatutPaiement() == CommandeEnLigne.StatutPaiement.EN_ATTENTE) {
            c.setStatutPaiement(CommandeEnLigne.StatutPaiement.ECHOUEE);
        }
        jdbc.update("update mkt_paiement_paygate set etat = ?, a_rembourser = ? where reference = ?",
                etat, aRembourser, identifiant);
    }
}
