package tg.parcauto.api.marketplace;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.marketplace.CommandeEnLigne.Statut;
import tg.parcauto.api.pointdevente.restauration.Commande;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Commandes en ligne vues par l'entreprise : liste, statut et expiration.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CommandeEnLigneService {

    private static final Map<Statut, Set<Statut>> TRANSITIONS = Map.of(
            Statut.NOUVELLE, EnumSet.of(Statut.CONFIRMEE, Statut.ANNULEE),
            Statut.CONFIRMEE, EnumSet.of(Statut.PRETE, Statut.EN_LIVRAISON, Statut.LIVREE, Statut.ANNULEE),
            Statut.PRETE, EnumSet.of(Statut.EN_LIVRAISON, Statut.LIVREE, Statut.ANNULEE),
            Statut.EN_LIVRAISON, EnumSet.of(Statut.LIVREE, Statut.ANNULEE),
            Statut.LIVREE, EnumSet.noneOf(Statut.class),
            Statut.ANNULEE, EnumSet.noneOf(Statut.class));

    private final CommandeEnLigneRepository repository;
    private final tg.parcauto.api.common.audit.JournalActiviteService journal;
    private final CommandeEnLigneCaisseService commandesEnCaisse;
    private final ReservationStockEnLigneService stockReserve;

    public Page<MarketplaceDto.CommandeReponse> lister(String filtre, Pageable pageable) {
        commandesEnCaisse.synchroniser(repository.findByStatutInOrderByDateCommandeDesc(
                EnumSet.of(Statut.NOUVELLE, Statut.CONFIRMEE, Statut.PRETE, Statut.EN_LIVRAISON),
                Pageable.unpaged()).getContent());
        Page<CommandeEnLigne> page = switch (filtre == null ? "" : filtre) {
            case "en-cours" -> repository.findByStatutInOrderByDateCommandeDesc(
                    EnumSet.of(Statut.NOUVELLE, Statut.CONFIRMEE, Statut.PRETE, Statut.EN_LIVRAISON), pageable);
            case "terminees" -> repository.findByStatutInOrderByDateCommandeDesc(
                    EnumSet.of(Statut.LIVREE, Statut.ANNULEE), pageable);
            default -> repository.findAllByOrderByDateCommandeDesc(pageable);
        };
        return page.map(MarketplaceDto.CommandeReponse::de);
    }

    public MarketplaceDto.CommandeReponse detail(Long id) {
        CommandeEnLigne commande = charger(id);
        commandesEnCaisse.synchroniser(List.of(commande));
        return MarketplaceDto.CommandeReponse.de(commande);
    }

    public MarketplaceDto.CommandeReponse changerStatut(Long id, MarketplaceDto.ChangementStatut changement) {
        CommandeEnLigne commande = charger(id);
        Statut cible = changement.statut();
        if (commande.getPdvCommandeId() != null) {
            throw new BusinessException("Cette commande se traite a la caisse, comme une commande sur place : "
                    + "validez-la, servez-la et encaissez-la depuis l'ecran des commandes");
        }
        if (commande.isEnCaisse() && cible == Statut.LIVREE) {
            throw new BusinessException("Encaissez cette commande a la caisse pour la remettre au client");
        }
        if (!TRANSITIONS.get(commande.getStatut()).contains(cible)) {
            throw new BusinessException("Une commande « " + commande.getStatut().getLibelle()
                    + " » ne peut pas passer a « " + cible.getLibelle() + " »");
        }
        if (cible == Statut.EN_LIVRAISON && commande.getModeRemise() != CommandeEnLigne.ModeRemise.LIVRAISON) {
            throw new BusinessException("Cette commande est a retirer sur place, pas a livrer");
        }
        if (cible == Statut.ANNULEE) {
            stockReserve.liberer(commande);
            commande.setMotifAnnulation(vide(changement.motif()));
        }
        // Remise en main propre d'une commande payable a la remise : elle est reglee a ce moment-la.
        if (cible == Statut.LIVREE && commande.getModePaiement() == CommandeEnLigne.ModePaiement.A_LA_REMISE) {
            commande.setStatutPaiement(CommandeEnLigne.StatutPaiement.PAYEE);
        }
        commande.setStatut(cible);
        return MarketplaceDto.CommandeReponse.de(repository.save(commande));
    }

    /**
     * Commande jamais confirmee ou jamais payee : annulee automatiquement, et le stock
     * qu'elle retenait revient. Appelee par {@link ExpirationCommandesEnLigne}.
     */
    public void expirer(Long id, String motif) {
        CommandeEnLigne commande = repository.findById(id).orElse(null);
        if (commande == null || commande.getStatut() != Statut.NOUVELLE || commande.getPdvCommandeId() != null
                || commande.getStatutPaiement() == CommandeEnLigne.StatutPaiement.PAYEE) {
            return;
        }
        stockReserve.liberer(commande);
        commande.setStatut(Statut.ANNULEE);
        commande.setMotifAnnulation(motif);
        repository.save(commande);
    }

    /** Paiement constate a la main (mobile money recu hors plateforme, especes a l'avance...). */
    public MarketplaceDto.CommandeReponse marquerPayee(Long id) {
        CommandeEnLigne commande = charger(id);
        if (commande.getStatut() == Statut.ANNULEE) {
            throw new BusinessException("Cette commande est annulee");
        }
        commande.setStatutPaiement(CommandeEnLigne.StatutPaiement.PAYEE);
        // Paiement constate a la main : trace au journal (qui, quand, quelle commande).
        journal.administration(commande.getEntrepriseId(), "PAIEMENT_MANUEL", "CommandeEnLigne", "Commande en ligne",
                commande.getId(), "Commande " + commande.getNumero() + " marquee payee a la main ("
                        + commande.getTotal().stripTrailingZeros().toPlainString() + " F)", null, null);
        return MarketplaceDto.CommandeReponse.de(repository.save(commande));
    }

    @Transactional(readOnly = true)
    public long compter(Statut statut) {
        return repository.countByStatut(statut);
    }

    private static String vide(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.trim();
    }

    private CommandeEnLigne charger(Long id) {
        return repository.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Commande", id));
    }
}
