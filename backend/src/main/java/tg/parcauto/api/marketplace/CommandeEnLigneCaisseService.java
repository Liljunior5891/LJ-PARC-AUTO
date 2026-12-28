package tg.parcauto.api.marketplace;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.marketplace.CommandeEnLigne.Statut;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.pointdevente.restauration.Commande;
import tg.parcauto.api.pointdevente.restauration.CommandeRepository;
import tg.parcauto.api.pointdevente.restauration.CommandeService;
import tg.parcauto.api.pointdevente.restauration.LigneCommande;
import tg.parcauto.api.pointdevente.restauration.RestaurationDto;
import tg.parcauto.api.pointdevente.vente.VenteService;
import org.springframework.context.event.EventListener;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Commande en ligne servie au restaurant ou a la caisse : elle suit la commande de salle et la vente.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CommandeEnLigneCaisseService {

    private final CommandeEnLigneRepository repository;
    private final ModuleService moduleService;
    private final CommandeService commandeSalleService;
    private final CommandeRepository commandeSalleRepository;

    /** Restaurant : la commande en ligne devient une commande de salle, a valider puis a preparer. */
    void ouvrirEnSalle(CommandeEnLigne commande) {
        // Les lignes gardent le prix paye en ligne (prix propre de l'offre), pas le prix du catalogue.
        Map<Long, BigDecimal> prix = new java.util.HashMap<>();
        commande.getLignes().forEach(l -> prix.put(l.getArticleId(), l.getPrixUnitaire()));
        Commande salle = commandeSalleService.commandeEnLigne(
                (commande.isPayeeEnLigne() ? "PAYEE en ligne · " : "En ligne · ") + commande.getClientNom(),
                noteSalle(commande),
                commande.getLignes().stream().map(l -> new RestaurationDto.AjoutLigne(l.getArticleId(),
                        BigDecimal.valueOf(l.getQuantite()), null)).toList(),
                commande.getId(), prix);
        commande.setPdvCommandeId(salle.getId());
    }

    /** Paiement en ligne confirme : la commande d'un restaurant part alors en salle. */
    void apresPaiement(CommandeEnLigne commande) {
        if (commande.getPdvCommandeId() != null || commande.getStatut().terminal()) {
            return;
        }
        Long entreprise = ContexteEntreprise.exiger();
        boolean restaurant = moduleService.estActif(entreprise, ModuleApplicatif.POINT_DE_VENTE)
                && "RESTAURATION".equals(moduleService.variante(entreprise, ModuleApplicatif.POINT_DE_VENTE));
        if (restaurant && commande.getStatutPaiement() == CommandeEnLigne.StatutPaiement.PAYEE) {
            ouvrirEnSalle(commande);
        }
    }

    /** Ce que la caisse et la cuisine doivent savoir de la commande en ligne. */
    private static String noteSalle(CommandeEnLigne c) {
        StringBuilder note = new StringBuilder("Commande en ligne ").append(c.getNumero())
                .append(" — ").append(c.getClientNom()).append(", ").append(c.getClientTelephone())
                .append(". ").append(c.getModeRemise().getLibelle());
        if (c.getAdresseLivraison() != null) {
            note.append(" : ").append(c.getAdresseLivraison());
        }
        note.append(". ").append(c.getModePaiement().getLibelle()).append('.');
        if (c.isPayeeEnLigne()) {
            // Mis en tete du libelle aussi : la caisse ne doit pas faire payer une seconde fois.
            note.insert(0, "DEJA PAYEE EN LIGNE (" + c.getTotal().stripTrailingZeros().toPlainString() + " F) — ");
        }
        if (c.getNote() != null) {
            note.append(" Note du client : ").append(c.getNote());
        }
        return note.length() > 500 ? note.substring(0, 500) : note.toString();
    }

    /** Commandes en ligne qui attendent la caisse boutique : a accepter, a preparer, a encaisser. */
    @Transactional(readOnly = true)
    public List<MarketplaceDto.CommandeReponse> aTraiterEnCaisse() {
        return repository.aTraiterEnCaisse().stream().map(MarketplaceDto.CommandeReponse::de).toList();
    }

    /**
     * Ticket encaisse a la caisse boutique pour une commande en ligne : elle est
     * remise et reglee. Une commande deja close fait echouer l'encaissement.
     */
    @EventListener
    public void venteEncaissee(VenteService.VenteEnLigneEncaissee evenement) {
        CommandeEnLigne commande = charger(evenement.commandeEnLigneId());
        if (commande.getStatut().terminal()) {
            throw new BusinessException("La commande en ligne " + commande.getNumero() + " est deja "
                    + commande.getStatut().getLibelle().toLowerCase());
        }
        // Le ticket reprend les articles et les prix de la commande : un ecart veut dire un panier modifie.
        if (evenement.totalBrut() != null && evenement.totalBrut().compareTo(commande.getSousTotal()) != 0) {
            throw new BusinessException("Le ticket (" + evenement.totalBrut().stripTrailingZeros().toPlainString()
                    + " F) ne correspond pas a la commande en ligne " + commande.getNumero() + " ("
                    + commande.getSousTotal().stripTrailingZeros().toPlainString()
                    + " F hors livraison) : encaissez exactement les articles commandes");
        }
        commande.setStatut(Statut.LIVREE);
        commande.setStatutPaiement(CommandeEnLigne.StatutPaiement.PAYEE);
        commande.setVenteId(evenement.venteId());
        repository.save(commande);
    }

    /**
     * Le ticket qui reglait la commande est annule : elle n'est plus ni remise
     * ni payee. Elle redevient prete, a encaisser de nouveau ou a annuler.
     */
    @EventListener
    public void venteAnnulee(VenteService.VenteAnnulee evenement) {
        repository.findFirstByVenteId(evenement.venteId()).ifPresent(commande -> {
            commande.setStatut(Statut.PRETE);
            // Payee en ligne : l'argent est deja recu, l'annulation du ticket ne le fait pas redemander.
            commande.setStatutPaiement(commande.isPayeeEnLigne()
                    ? CommandeEnLigne.StatutPaiement.PAYEE : CommandeEnLigne.StatutPaiement.EN_ATTENTE);
            commande.setVenteId(null);
        });
    }

    /**
     * Restaurant : l'etat d'une commande en ligne suit celui de la commande de
     * salle qui la porte (validation, preparation, encaissement, refus).
     */
    void synchroniser(List<CommandeEnLigne> commandes) {
        List<CommandeEnLigne> liees = commandes.stream()
                .filter(c -> c.getPdvCommandeId() != null && !c.getStatut().terminal()).toList();
        if (liees.isEmpty()) {
            return;
        }
        Map<Long, Commande> salles = commandeSalleRepository
                .findAllById(liees.stream().map(CommandeEnLigne::getPdvCommandeId).toList()).stream()
                .collect(Collectors.toMap(Commande::getId, Function.identity()));
        for (CommandeEnLigne c : liees) {
            Commande salle = salles.get(c.getPdvCommandeId());
            if (salle == null) {
                continue;
            }
            Statut cible = statutDe(salle, c.getStatut());
            if (cible == Statut.LIVREE) {
                c.setStatutPaiement(CommandeEnLigne.StatutPaiement.PAYEE);
            }
            if (cible == Statut.ANNULEE && c.getMotifAnnulation() == null) {
                c.setMotifAnnulation("Commande refusee par l'etablissement");
            }
            if (cible != c.getStatut()) {
                c.setStatut(cible);
                repository.save(c);
            }
        }
    }

    private static Statut statutDe(Commande salle, Statut actuel) {
        if (salle.getStatut() == Commande.Statut.ANNULEE) {
            return Statut.ANNULEE;
        }
        if (salle.getStatut() == Commande.Statut.ENCAISSEE) {
            return Statut.LIVREE;
        }
        List<LigneCommande> lignes = salle.getLignes().stream()
                .filter(l -> l.getStatut() != LigneCommande.Statut.ANNULEE).toList();
        if (lignes.isEmpty()) {
            return actuel;
        }
        if (lignes.stream().anyMatch(l -> l.getStatut() == LigneCommande.Statut.PROPOSEE)) {
            return Statut.NOUVELLE;
        }
        boolean toutPret = lignes.stream().allMatch(l -> l.getStatut() == LigneCommande.Statut.PRETE
                || l.getStatut() == LigneCommande.Statut.SERVIE);
        return toutPret ? Statut.PRETE : Statut.CONFIRMEE;
    }

    private CommandeEnLigne charger(Long id) {
        return repository.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Commande", id));
    }
}
