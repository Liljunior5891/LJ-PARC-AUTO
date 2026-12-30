package tg.parcauto.api.marketplace;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.exploitation.client.Client;
import tg.parcauto.api.marketplace.paiement.PaiementService;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.pointdevente.caisse.SessionTravailService;
import tg.parcauto.api.pointdevente.restauration.Commande;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Commande passee dans la boutique en ligne : controle, prix, stock reserve et enregistrement.
 * <p>
 * Sans point de vente, le stock est reserve des la commande (un produit libre
 * voit sa quantite baisser) et rendu si elle est annulee.
 * <p>
 * Avec le point de vente, la commande est confiee a la caisse et suit le
 * circuit d'une commande sur place : elle n'est acceptee que si une caisse
 * est ouverte ; au restaurant, elle devient une commande de salle a valider,
 * qui part sur les ecrans de preparation puis s'encaisse ; en boutique, la
 * caisse l'accepte puis l'encaisse a la remise. Le stock sort alors avec le
 * point de vente, et la vente est comptee comme vente en ligne.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PriseCommandeEnLigneService {

    /** Etapes suivantes permises depuis chaque etat. */
    static final String MESSAGE_FERMETURE =
            "La boutique ne prend pas de commande pour le moment : la caisse est fermee. Reessayez a son ouverture.";
    /** Unites au plus par commande anonyme, et commandes ouvertes au plus par telephone et par boutique. */
    static final int UNITES_MAX_COMMANDE = 100;
    static final int COMMANDES_OUVERTES_MAX = 3;

    private final CommandeEnLigneRepository repository;
    private final OffreRepository offreRepository;
    private final OffreService offreService;
    private final BoutiqueService boutiqueService;
    private final ClientEnLigneService clientEnLigne;
    private final PaiementService paiementService;
    private final NumerotationService numerotation;
    private final ModuleService moduleService;
    private final SessionTravailService sessionsTravail;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final CommandeEnLigneCaisseService commandesEnCaisse;
    private final ReservationStockEnLigneService stockReserve;
    private final SuiviCommandeEnLigneService suiviCommande;

    /** Commande passee depuis la boutique publique ; renvoie le suivi et, s'il y a lieu, l'adresse de paiement. */
    public MarketplaceDto.Suivi commander(MarketplaceDto.DemandeCommande d) {
        Boutique boutique = boutiqueService.publiee();
        if (d.modeRemise() == CommandeEnLigne.ModeRemise.RETRAIT && !boutique.isRetraitActif()) {
            throw new BusinessException("Cette boutique ne propose pas le retrait sur place");
        }
        if (d.modeRemise() == CommandeEnLigne.ModeRemise.LIVRAISON) {
            if (!boutique.isLivraisonActive()) {
                throw new BusinessException("Cette boutique ne livre pas");
            }
            if (d.adresseLivraison() == null || d.adresseLivraison().isBlank()) {
                throw new BusinessException("Indiquez l'adresse de livraison");
            }
        }
        if (d.modePaiement() == CommandeEnLigne.ModePaiement.MOBILE_MONEY && !boutiqueService.mobileMoneyOuvert(boutique)) {
            throw new BusinessException("Le paiement mobile money n'est pas disponible dans cette boutique");
        }
        if (d.modePaiement() == CommandeEnLigne.ModePaiement.A_LA_REMISE && !boutique.isPaiementRemise()) {
            throw new BusinessException("Cette boutique demande le paiement en ligne");
        }

        Long entreprise = ContexteEntreprise.exiger();
        boolean enCaisse = moduleService.estActif(entreprise, ModuleApplicatif.POINT_DE_VENTE);
        boolean restaurant = enCaisse
                && "RESTAURATION".equals(moduleService.variante(entreprise, ModuleApplicatif.POINT_DE_VENTE));
        // Memes regles que la vitrine : avec le point de vente ou la gestion de parc, pas d'offre libre.
        boolean libresMasquees = enCaisse || moduleService.estActif(entreprise, ModuleApplicatif.GESTION_PARC);
        if (enCaisse && !sessionsTravail.uneCaisseOuverte()) {
            throw new BusinessException(MESSAGE_FERMETURE);
        }

        // Une meme offre demandee deux fois ne fait qu'une ligne.
        Map<Long, Integer> quantites = new LinkedHashMap<>();
        d.lignes().forEach(l -> quantites.merge(l.offreId(), l.quantite(), Integer::sum));
        // Une commande anonyme ne bloque pas tout le stock : quantite totale plafonnee, et peu de
        // commandes non traitees a la fois pour un meme telephone.
        int unites = quantites.values().stream().mapToInt(Integer::intValue).sum();
        if (unites > UNITES_MAX_COMMANDE) {
            throw new BusinessException("Une commande en ligne compte au plus " + UNITES_MAX_COMMANDE
                    + " articles : contactez la boutique pour une commande plus importante");
        }
        Integer ouvertes = jdbc.queryForObject("""
                select count(*) from mkt_commande
                where entreprise_id = ? and regexp_replace(client_telephone, '[^0-9]', '', 'g') = ?
                  and statut = 'NOUVELLE'
                """, Integer.class, entreprise, d.telephone().replaceAll("[^0-9]", ""));
        if (ouvertes != null && ouvertes >= COMMANDES_OUVERTES_MAX) {
            throw new BusinessException("Vous avez deja " + ouvertes + " commandes en attente dans cette boutique :"
                    + " attendez qu'elles soient traitees");
        }

        CommandeEnLigne commande = new CommandeEnLigne();
        commande.setNumero(numerotation.prochainNumero("CMD"));
        commande.setJeton(ClientEnLigneService.nouveauJeton());
        commande.setDateCommande(Instant.now());
        commande.setClientNom(MarketplaceDto.nomComplet(d.nom(), d.prenoms()));
        commande.setClientNomFamille(d.nom().trim());
        commande.setClientPrenoms(MarketplaceDto.prenoms(d.prenoms()));
        commande.setClientTelephone(d.telephone().trim());
        commande.setClientEmail(vide(d.email()));
        commande.setModeRemise(d.modeRemise());
        commande.setAdresseLivraison(d.modeRemise() == CommandeEnLigne.ModeRemise.LIVRAISON
                ? d.adresseLivraison().trim() : null);
        commande.setModePaiement(d.modePaiement());
        commande.setNote(vide(d.note()));
        commande.setEnCaisse(enCaisse);

        BigDecimal sousTotal = BigDecimal.ZERO;
        for (Map.Entry<Long, Integer> demande : quantites.entrySet()) {
            Offre offre = offreRepository.findById(demande.getKey())
                    .filter(Offre::isPubliee)
                    .orElseThrow(() -> new BusinessException("Un produit du panier n'est plus en vente"));
            if (offre.getType() == Offre.Type.VEHICULE) {
                throw new BusinessException("Un vehicule se loue par une demande de location, pas par le panier");
            }
            if (libresMasquees && offre.getType() == Offre.Type.LIBRE) {
                throw new BusinessException(offre.getTitre() + " n'est plus en vente");
            }
            if (!offreService.disponible(offre)) {
                throw new BusinessException(offre.getTitre() + " n'est plus disponible");
            }
            int quantite = demande.getValue();
            BigDecimal prix = offreService.prix(offre);
            LigneCommandeEnLigne ligne = new LigneCommandeEnLigne();
            ligne.setOffreId(offre.getId());
            ligne.setLibelle(offre.getTitre());
            ligne.setPrixUnitaire(prix);
            ligne.setQuantite(quantite);
            // Au franc, comme le ticket qui l'encaissera.
            ligne.setTotal(tg.parcauto.api.common.Arrondis.francs(prix.multiply(BigDecimal.valueOf(quantite))));
            stockReserve.reserver(offre, ligne, commande.getNumero(), enCaisse);
            commande.ajouter(ligne);
            sousTotal = sousTotal.add(ligne.getTotal());
        }
        BigDecimal frais = d.modeRemise() == CommandeEnLigne.ModeRemise.LIVRAISON && boutique.getFraisLivraison() != null
                ? boutique.getFraisLivraison() : BigDecimal.ZERO;
        commande.setSousTotal(sousTotal);
        commande.setFraisLivraison(frais);
        commande.setTotal(sousTotal.add(frais));

        Client client = clientEnLigne.trouverOuCreer(d.nom(), d.prenoms(), d.telephone(), d.email());
        commande.setClientId(client.getId());

        String urlPaiement = null;
        if (d.modePaiement() == CommandeEnLigne.ModePaiement.MOBILE_MONEY) {
            SuiviCommandeEnLigneService.payeurMobileMoney(commande, d.reseauPaiement(), d.telephonePaiement());
            urlPaiement = paiementService.initier(commande);
        }
        repository.save(commande);
        // Au restaurant, une commande a payer en ligne n'arrive en salle (et en cuisine) qu'une fois payee.
        if (restaurant && d.modePaiement() != CommandeEnLigne.ModePaiement.MOBILE_MONEY) {
            commandesEnCaisse.ouvrirEnSalle(commande);
        }
        return suiviCommande.suivi(boutique, commande, urlPaiement);
    }

    private static String vide(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.trim();
    }
}
