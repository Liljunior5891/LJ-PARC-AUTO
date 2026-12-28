package tg.parcauto.api.marketplace;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.marketplace.CommandeEnLigne.Statut;
import tg.parcauto.api.marketplace.paiement.PaiementService;
import tg.parcauto.api.pointdevente.restauration.Commande;

import java.util.List;

/**
 * Page de suivi du client : etat de sa commande et relance du paiement.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class SuiviCommandeEnLigneService {

    private final CommandeEnLigneRepository repository;
    private final BoutiqueService boutiqueService;
    private final PaiementService paiementService;
    private final tg.parcauto.api.common.LimiteurRequetes limiteur;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final CommandeEnLigneCaisseService commandesEnCaisse;

    /** Faux pour le jeton d'une demande de location : la meme adresse suit les deux. */
    @Transactional(readOnly = true)
    public boolean existe(String jeton) {
        return repository.findByJeton(jeton).isPresent();
    }

    public MarketplaceDto.Suivi suivi(String jeton) {
        CommandeEnLigne commande = parJeton(jeton);
        commandesEnCaisse.synchroniser(List.of(commande));
        String url = attendPaiement(commande) && commande.getReferencePaiement() != null
                && paiementService.simule() ? "/suivi/" + jeton + "?paiement=simulation" : null;
        return suivi(boutiqueService.courante(), commande, url);
    }

    /** Relance le paiement en ligne d'une commande qui l'attend encore. */
    public MarketplaceDto.Suivi relancerPaiement(String jeton, MarketplaceDto.RelancePaiement relance) {
        limiteur.exiger("relance:" + jeton, 5, java.time.Duration.ofMinutes(15),
                "Trop de relances du paiement : patientez quelques minutes, un paiement deja fait sera pris en compte");
        CommandeEnLigne commande = parJeton(jeton);
        if (!attendPaiement(commande)) {
            throw new BusinessException("Cette commande n'attend pas de paiement en ligne");
        }
        // Une demande encore sur le telephone : en relancer une autre ferait payer deux fois.
        Integer recentes = jdbc.queryForObject("""
                select count(*) from mkt_paiement_paygate
                where commande_id = ? and etat = 'EN_COURS' and cree_le > now() - interval '5 minutes'
                """, Integer.class, commande.getId());
        if (commande.getStatutPaiement() == CommandeEnLigne.StatutPaiement.EN_ATTENTE && recentes != null && recentes > 0) {
            throw new BusinessException("Une demande de paiement attend deja sur votre telephone : validez-la avec votre"
                    + " code secret, ou reessayez dans quelques minutes si elle n'est pas arrivee");
        }
        if (relance != null && relance.reseau() != null && !relance.reseau().isBlank()) {
            payeurMobileMoney(commande, relance.reseau(), relance.telephone());
        }
        String url = paiementService.initier(commande);
        repository.save(commande);
        return suivi(boutiqueService.courante(), commande, url);
    }

    /** Paiement de demonstration : le client confirme lui-meme (fournisseur « simulation » seulement). */
    public MarketplaceDto.Suivi confirmerPaiementSimule(String jeton) {
        if (!paiementService.simule()) {
            throw new BusinessException("Le paiement de demonstration n'est pas active");
        }
        CommandeEnLigne commande = parJeton(jeton);
        if (!attendPaiement(commande)) {
            throw new BusinessException("Cette commande n'attend pas de paiement en ligne");
        }
        paiementService.confirmer(commande, commande.getReferencePaiement(), commande.getTotal());
        commandesEnCaisse.apresPaiement(commande);
        return suivi(boutiqueService.courante(), repository.save(commande), null);
    }

    /** Reseau et numero qui recevront la demande mobile money ; par defaut, le telephone du client. */
    static void payeurMobileMoney(CommandeEnLigne commande, String reseau, String telephone) {
        commande.setReseauPaiement(reseau == null || reseau.isBlank() ? null : reseau.trim().toUpperCase());
        String tel = telephone == null || telephone.isBlank() ? commande.getClientTelephone() : telephone.trim();
        commande.setTelephonePaiement(tel.length() > 20 ? tel.substring(0, 20) : tel);
    }

    boolean attendPaiement(CommandeEnLigne c) {
        return c.getModePaiement() == CommandeEnLigne.ModePaiement.MOBILE_MONEY
                && c.getStatutPaiement() != CommandeEnLigne.StatutPaiement.PAYEE
                && c.getStatut() != Statut.ANNULEE;
    }

    MarketplaceDto.Suivi suivi(Boutique boutique, CommandeEnLigne commande, String urlPaiement) {
        return new MarketplaceDto.Suivi("COMMANDE", boutique.getNom(), boutique.getSlug(), boutique.getTelephone(),
                boutique.getWhatsapp(), boutique.getMessageConfirmation(), MarketplaceDto.CommandeReponse.de(commande).publique(),
                null, urlPaiement, paiementService.simule());
    }

    CommandeEnLigne parJeton(String jeton) {
        return repository.findByJeton(jeton).orElseThrow(() -> new ResourceNotFoundException("Commande introuvable"));
    }
}
