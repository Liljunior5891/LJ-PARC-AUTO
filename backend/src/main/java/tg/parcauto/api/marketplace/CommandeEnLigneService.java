package tg.parcauto.api.marketplace;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.exploitation.client.Client;
import tg.parcauto.api.marketplace.CommandeEnLigne.Statut;
import tg.parcauto.api.marketplace.paiement.PaiementService;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.pointdevente.caisse.SessionTravailService;
import tg.parcauto.api.pointdevente.restauration.Commande;
import tg.parcauto.api.pointdevente.restauration.CommandeRepository;
import tg.parcauto.api.pointdevente.restauration.CommandeService;
import tg.parcauto.api.pointdevente.restauration.LigneCommande;
import tg.parcauto.api.pointdevente.restauration.RestaurationDto;
import tg.parcauto.api.pointdevente.vente.VenteService;
import org.springframework.context.event.EventListener;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.catalogue.ArticleRepository;
import tg.parcauto.api.pointdevente.stock.StockService;
import tg.parcauto.api.pointdevente.stock.TypeMouvementStock;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Commandes en ligne : passees par un client sans compte depuis la boutique
 * publique, puis traitees par l'entreprise (confirmation, preparation,
 * livraison ou retrait).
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
public class CommandeEnLigneService {

    /** Etapes suivantes permises depuis chaque etat. */
    static final String MESSAGE_FERMETURE =
            "La boutique ne prend pas de commande pour le moment : la caisse est fermee. Reessayez a son ouverture.";

    private static final Map<Statut, Set<Statut>> TRANSITIONS = Map.of(
            Statut.NOUVELLE, EnumSet.of(Statut.CONFIRMEE, Statut.ANNULEE),
            Statut.CONFIRMEE, EnumSet.of(Statut.PRETE, Statut.EN_LIVRAISON, Statut.LIVREE, Statut.ANNULEE),
            Statut.PRETE, EnumSet.of(Statut.EN_LIVRAISON, Statut.LIVREE, Statut.ANNULEE),
            Statut.EN_LIVRAISON, EnumSet.of(Statut.LIVREE, Statut.ANNULEE),
            Statut.LIVREE, EnumSet.noneOf(Statut.class),
            Statut.ANNULEE, EnumSet.noneOf(Statut.class));

    private final CommandeEnLigneRepository repository;
    private final OffreRepository offreRepository;
    private final OffreService offreService;
    private final BoutiqueService boutiqueService;
    private final ClientEnLigneService clientEnLigne;
    private final ArticleRepository articleRepository;
    private final StockService stockService;
    private final tg.parcauto.api.pointdevente.stock.LotService lotsService;
    private final PaiementService paiementService;
    private final tg.parcauto.api.common.LimiteurRequetes limiteur;
    private final NumerotationService numerotation;
    private final ModuleService moduleService;
    private final SessionTravailService sessionsTravail;
    private final CommandeService commandeSalleService;
    private final CommandeRepository commandeSalleRepository;
    private final tg.parcauto.api.pointdevente.lieu.LieuStockService lieux;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final tg.parcauto.api.common.audit.JournalActiviteService journal;

    /** Unites au plus par commande anonyme, et commandes ouvertes au plus par telephone et par boutique. */
    static final int UNITES_MAX_COMMANDE = 100;
    static final int COMMANDES_OUVERTES_MAX = 3;

    // --------------------------------------------------------- Cote client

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
            ligne.setTotal(prix.multiply(BigDecimal.valueOf(quantite)));
            reserver(offre, ligne, commande.getNumero(), enCaisse);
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
            payeurMobileMoney(commande, d.reseauPaiement(), d.telephonePaiement());
            urlPaiement = paiementService.initier(commande);
        }
        repository.save(commande);
        // Au restaurant, une commande a payer en ligne n'arrive en salle (et en cuisine) qu'une fois payee.
        if (restaurant && d.modePaiement() != CommandeEnLigne.ModePaiement.MOBILE_MONEY) {
            ouvrirEnSalle(commande);
        }
        return suivi(boutique, commande, urlPaiement);
    }

    /** Restaurant : la commande en ligne devient une commande de salle, a valider puis a preparer. */
    private void ouvrirEnSalle(CommandeEnLigne commande) {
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
    private void apresPaiement(CommandeEnLigne commande) {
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

    public MarketplaceDto.Suivi suivi(String jeton) {
        CommandeEnLigne commande = parJeton(jeton);
        synchroniser(List.of(commande));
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
        apresPaiement(commande);
        return suivi(boutiqueService.courante(), repository.save(commande), null);
    }

    // ---------------------------------------------------- Espace de gestion

    public Page<MarketplaceDto.CommandeReponse> lister(String filtre, Pageable pageable) {
        synchroniser(repository.findByStatutInOrderByDateCommandeDesc(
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
        synchroniser(List.of(commande));
        return MarketplaceDto.CommandeReponse.de(commande);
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
    private void synchroniser(List<CommandeEnLigne> commandes) {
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
            liberer(commande);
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
        liberer(commande);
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

    @Transactional(readOnly = true)
    public long enCours() {
        return repository.countByStatut(Statut.CONFIRMEE) + repository.countByStatut(Statut.PRETE)
                + repository.countByStatut(Statut.EN_LIVRAISON);
    }

    // ------------------------------------------------------------- Interne

    private void reserver(Offre offre, LigneCommandeEnLigne ligne, String numero, boolean enCaisse) {
        int quantite = ligne.getQuantite();
        if (offre.getType() == Offre.Type.ARTICLE) {
            Article article = offreService.article(offre);
            if (article == null) {
                throw new BusinessException(offre.getTitre() + " n'est plus disponible");
            }
            ligne.setArticleId(article.getId());
            if (enCaisse) {
                // Le stock sortira avec le point de vente (envoi en cuisine ou encaissement) : on verifie seulement.
                BigDecimal disponible = lieux.disponibleEnLigne(article);
                if (article.isSuiviStock() && disponible.compareTo(BigDecimal.valueOf(quantite)) < 0) {
                    throw new BusinessException("Stock insuffisant pour " + offre.getTitre() + " : "
                            + disponible.max(BigDecimal.ZERO).stripTrailingZeros().toPlainString() + " disponible(s)");
                }
            } else if (article.isSuiviStock()) {
                var sortie = stockService.appliquer(article, lieux.lieuEnLigne(article, BigDecimal.valueOf(quantite)),
                        TypeMouvementStock.VENTE, BigDecimal.valueOf(quantite),
                        article.getPrixAchat(), "Commande en ligne " + numero, null);
                // Le cout suit les lots les plus anciens, comme une vente en caisse.
                lotsService.consommer(article, BigDecimal.valueOf(quantite),
                        tg.parcauto.api.pointdevente.stock.SortieLot.Source.MOUVEMENT, sortie.getId(), false);
            }
        } else if (offre.getStock() != null) {
            // Deux clients sur la derniere unite : un seul passe.
            if (offreRepository.retirerStock(offre.getId(), quantite) == 0) {
                Integer reste = offreRepository.findById(offre.getId()).map(Offre::getStock).orElse(0);
                throw new BusinessException("Stock insuffisant pour " + offre.getTitre() + " : "
                        + Math.max(0, reste == null ? 0 : reste) + " disponible(s)");
            }
        }
    }

    /** Annulation : ce qui avait ete reserve retourne en stock (rien n'a ete reserve pour la caisse). */
    private void liberer(CommandeEnLigne commande) {
        if (commande.isEnCaisse()) {
            return;
        }
        for (LigneCommandeEnLigne ligne : commande.getLignes()) {
            if (ligne.getArticleId() != null) {
                articleRepository.findById(ligne.getArticleId())
                        .filter(Article::isSuiviStock)
                        .ifPresent(article -> {
                            var sortie = stockService.mouvementDuMotif(article, "Commande en ligne " + commande.getNumero());
                            BigDecimal quantite = BigDecimal.valueOf(ligne.getQuantite());
                            stockService.appliquer(article, sortie == null ? null : sortie.getLieu(),
                                    TypeMouvementStock.RETOUR, quantite, article.getPrixAchat(),
                                    "Annulation de la commande en ligne " + commande.getNumero(), null);
                            // Ce qui revient retrouve le lot d'ou il etait sorti.
                            lotsService.restituer(article, quantite, tg.parcauto.api.pointdevente.stock.SortieLot.Source.MOUVEMENT,
                                    sortie == null ? -1L : sortie.getId(), article.getPrixAchat());
                        });
            } else if (ligne.getOffreId() != null) {
                offreRepository.findById(ligne.getOffreId())
                        .filter(o -> o.getType() == Offre.Type.LIBRE && o.getStock() != null)
                        .ifPresent(o -> o.setStock(o.getStock() + ligne.getQuantite()));
            }
        }
    }

    /** Reseau et numero qui recevront la demande mobile money ; par defaut, le telephone du client. */
    private static void payeurMobileMoney(CommandeEnLigne commande, String reseau, String telephone) {
        commande.setReseauPaiement(reseau == null || reseau.isBlank() ? null : reseau.trim().toUpperCase());
        String tel = telephone == null || telephone.isBlank() ? commande.getClientTelephone() : telephone.trim();
        commande.setTelephonePaiement(tel.length() > 20 ? tel.substring(0, 20) : tel);
    }

    /** Demande PayGate a envoyer pour une commande, ou null si elle n'en attend pas. */
    public record DemandePayGate(Long id, String identifiant, String telephone, String reseau, long montant,
                                 String description) {
    }

    @Transactional(readOnly = true)
    public DemandePayGate demandePayGate(String jeton) {
        CommandeEnLigne c = parJeton(jeton);
        if (!attendPaiement(c) || c.getStatutPaiement() != CommandeEnLigne.StatutPaiement.EN_ATTENTE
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
                apresPaiement(c);
            }
        } else if (identifiant.equals(c.getReferencePaiement())
                && c.getStatutPaiement() == CommandeEnLigne.StatutPaiement.EN_ATTENTE) {
            c.setStatutPaiement(CommandeEnLigne.StatutPaiement.ECHOUEE);
        }
        jdbc.update("update mkt_paiement_paygate set etat = ?, a_rembourser = ? where reference = ?",
                etat, aRembourser, identifiant);
    }

    private boolean attendPaiement(CommandeEnLigne c) {
        return c.getModePaiement() == CommandeEnLigne.ModePaiement.MOBILE_MONEY
                && c.getStatutPaiement() != CommandeEnLigne.StatutPaiement.PAYEE
                && c.getStatut() != Statut.ANNULEE;
    }

    private MarketplaceDto.Suivi suivi(Boutique boutique, CommandeEnLigne commande, String urlPaiement) {
        return new MarketplaceDto.Suivi("COMMANDE", boutique.getNom(), boutique.getSlug(), boutique.getTelephone(),
                boutique.getWhatsapp(), boutique.getMessageConfirmation(), MarketplaceDto.CommandeReponse.de(commande).publique(),
                null, urlPaiement, paiementService.simule());
    }

    private CommandeEnLigne parJeton(String jeton) {
        return repository.findByJeton(jeton).orElseThrow(() -> new ResourceNotFoundException("Commande introuvable"));
    }

    private CommandeEnLigne charger(Long id) {
        return repository.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Commande", id));
    }

    private static String vide(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.trim();
    }
}
