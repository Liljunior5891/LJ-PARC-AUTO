package tg.parcauto.api.pointdevente.restauration;

import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.catalogue.ArticleRepository;
import tg.parcauto.api.pointdevente.catalogue.PostePreparation;
import tg.parcauto.api.pointdevente.stock.StockService;
import tg.parcauto.api.pointdevente.stock.TypeMouvementStock;
import tg.parcauto.api.pointdevente.vente.LigneVente;
import tg.parcauto.api.pointdevente.vente.Vente;
import tg.parcauto.api.pointdevente.vente.VenteDto;
import tg.parcauto.api.pointdevente.vente.VenteService;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Commandes des tables, de l'ouverture a l'encaissement.
 * <p>
 * Le serveur saisit les articles en brouillon puis les transmet a la caisse
 * (statut propose) ; seule la caisse les envoie en preparation : chaque envoi
 * forme un bon pour la cuisine et un bon pour le bar, et sort les articles du
 * stock (le plat est engage, qu'il soit regle maintenant ou plus tard). Une
 * ligne envoyee ne s'efface plus : elle s'annule, par un gerant, et revient en
 * stock. L'addition se regle en une fois ou par convive ; la commande se
 * ferme quand plus rien ne reste a payer.
 * <p>
 * Le client peut aussi commander depuis le code QR de sa table : selon le
 * reglage de l'etablissement, ses articles attendent la validation de la
 * caisse (statut propose) ou partent directement en preparation.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CommandeService {

    private final CommandeRepository repository;
    private final LigneCommandeRepository ligneRepository;
    private final TableRestaurantRepository tableRepository;
    private final ArticleRepository articleRepository;
    private final StockService stockService;
    private final tg.parcauto.api.pointdevente.stock.LotService lotsService;
    private final VenteService venteService;
    private final tg.parcauto.api.pointdevente.caisse.SessionTravailService sessionsTravail;
    private final NumerotationService numerotation;
    private final tg.parcauto.api.pointdevente.impression.ImpressionService impression;
    private final tg.parcauto.api.pointdevente.lieu.LieuStockService lieux;
    private final tg.parcauto.api.pointdevente.caisse.PerimetreCaisse perimetreCaisse;
    private final tg.parcauto.api.pointdevente.recette.RecettePlatService recettes;
    private final OptionsPlatService options;
    private final ReservationRepository reservations;
    private final tg.parcauto.api.hotel.NoteDeChambre noteDeChambre;

    public RestaurationDto.CommandeDetail ouvrir(RestaurationDto.Ouverture o, UtilisateurPrincipal serveur) {
        Commande commande = new Commande();
        if (o.tableId() != null) {
            TableRestaurant table = tableRepository.verrouiller(o.tableId())
                    .orElseThrow(() -> ResourceNotFoundException.of("Table", o.tableId()));
            if (!table.isActif()) {
                throw new BusinessException("La table " + table.getNom() + " n'est plus au plan");
            }
            if (repository.occupee(table.getId())) {
                throw new BusinessException("La table " + table.getNom() + " est deja occupee");
            }
            commande.setTable(table);
        } else if (vide(o.libelle()) == null) {
            throw new BusinessException("Choisissez une table ou donnez un nom a la commande");
        }
        commande.setLibelle(vide(o.libelle()));
        commande.setCouverts(o.couverts());
        commande.setNote(vide(o.note()));
        if (o.reservationId() != null) {
            arrivee(commande, o.reservationId());
        }
        commande.setServeurId(serveur.getId());
        commande.setServeurNom(serveur.getNomComplet());
        // Rattachee a la session du poste : celle-ci ne fermera pas avant son reglement.
        sessionsTravail.courante(serveur, o.sessionId()).ifPresent(s -> commande.setSessionId(s.getId()));
        commande.setOuverteLe(Instant.now());
        commande.setNumero(numerotation.prochainNumero("CMD"));
        return RestaurationDto.CommandeDetail.de(repository.save(commande));
    }

    /** Le client attendu est la : sa reservation est honoree, a la table ou il s'assoit vraiment. */
    private void arrivee(Commande commande, Long reservationId) {
        Reservation reservation = reservations.findById(reservationId)
                .orElseThrow(() -> ResourceNotFoundException.of("Reservation", reservationId));
        if (reservation.getStatut() != Reservation.Statut.PREVUE || commande.getTable() == null) {
            throw new BusinessException("Cette reservation n'est plus attendue");
        }
        reservation.setStatut(Reservation.Statut.ARRIVEE);
        reservation.setTable(commande.getTable());
        if (commande.getCouverts() == null) {
            commande.setCouverts(reservation.getCouverts());
        }
        if (commande.getNote() == null) {
            commande.setNote(reservation.getNote());
        }
    }

    /**
     * Un serveur n'accede qu'a ses commandes, et a celles qu'aucun serveur n'a
     * encore prises (code QR) pour pouvoir s'en charger.
     */
    @Transactional(readOnly = true)
    public void verifierAcces(Long id, UtilisateurPrincipal utilisateur) {
        Commande commande = charger(id);
        // Caissier et serveur : seulement les commandes de leur caisse (une commande QR ou en ligne
        // sans session reste ouverte a tous).
        if (commande.getSessionId() != null) {
            perimetreCaisse.exigerSession(commande.getSessionId(), utilisateur);
        }
        if (!tg.parcauto.api.pointdevente.personnel.PersonnelService.serveurSeul(utilisateur)) {
            return;
        }
        if (commande.getServeurId() != null && !commande.getServeurId().equals(utilisateur.getId())) {
            throw new BusinessException("Cette commande est suivie par " + commande.getServeurNom());
        }
    }

    @Transactional(readOnly = true)
    public RestaurationDto.CommandeDetail detail(Long id) {
        return RestaurationDto.CommandeDetail.de(charger(id));
    }

    @Transactional(readOnly = true)
    public Page<RestaurationDto.CommandeResume> historique(Commande.Statut statut, Pageable pageable) {
        return repository.findByStatutOrderByOuverteLeDesc(statut, pageable).map(RestaurationDto.CommandeResume::de);
    }

    public RestaurationDto.CommandeDetail modifierInformations(Long id, RestaurationDto.Informations infos) {
        Commande commande = chargerOuverte(id);
        commande.setCouverts(infos.couverts());
        commande.setNote(vide(infos.note()));
        return RestaurationDto.CommandeDetail.de(commande);
    }

    // ------------------------------------------------------------ lignes

    /** Ajout en brouillon ; le meme article avec les memes options et consigne s'additionne a la ligne en attente. */
    public RestaurationDto.CommandeDetail ajouter(Long id, RestaurationDto.AjoutLigne ajout) {
        Commande commande = chargerOuverte(id);
        Article article = articleRepository.findById(ajout.articleId())
                .orElseThrow(() -> ResourceNotFoundException.of("Article", ajout.articleId()));
        if (!article.isActif() || article.isIngredient()) {
            throw new BusinessException("L'article " + article.getNom() + " n'est plus a la carte");
        }
        String note = vide(ajout.note());
        List<OptionChoisie> choisies = options.choisir(article, ajout.options(), List.of());
        LigneCommande existante = commande.getLignes().stream()
                .filter(l -> l.getStatut() == LigneCommande.Statut.BROUILLON
                        && l.getOrigine() == LigneCommande.Origine.SERVEUR
                        && l.getArticle().getId().equals(article.getId())
                        && Objects.equals(l.getNote(), note)
                        && new java.util.HashSet<>(l.getOptions()).equals(new java.util.HashSet<>(choisies)))
                .findFirst()
                .orElse(null);
        if (existante != null) {
            existante.setQuantite(existante.getQuantite().add(tg.parcauto.api.common.Arrondis.quantite(ajout.quantite(), existante.getLibelle())));
        } else {
            LigneCommande ligne = new LigneCommande();
            ligne.setArticle(article);
            ligne.setLibelle(article.getNom());
            ligne.setPrixUnitaire(article.getPrixVente());
            ligne.setPrixAchat(article.getPrixAchat());
            ligne.setQuantite(tg.parcauto.api.common.Arrondis.quantite(ajout.quantite(), article.getNom()));
            ligne.setNote(note);
            ligne.choisir(choisies);
            ligne.setPoste(article.getCategorie() == null ? PostePreparation.AUCUN : article.getCategorie().getPoste());
            commande.ajouter(ligne);
        }
        return RestaurationDto.CommandeDetail.de(repository.saveAndFlush(commande));
    }

    public RestaurationDto.CommandeDetail modifierLigne(Long id, Long ligneId, RestaurationDto.ModificationLigne m) {
        Commande commande = chargerOuverte(id);
        LigneCommande ligne = ligne(commande, ligneId);
        if (!ligne.getStatut().enAttente()) {
            throw new BusinessException("Cette ligne est deja partie en preparation");
        }
        ligne.setQuantite(tg.parcauto.api.common.Arrondis.quantite(m.quantite(), ligne.getLibelle()));
        ligne.setNote(vide(m.note()));
        if (m.options() != null) {
            ligne.choisir(options.choisir(ligne.getArticle(), m.options(), ligne.getOptions()));
        }
        return RestaurationDto.CommandeDetail.de(commande);
    }

    /** Retrait d'une ligne encore en brouillon : rien n'est parti en cuisine. */
    public RestaurationDto.CommandeDetail retirerLigne(Long id, Long ligneId) {
        Commande commande = chargerOuverte(id);
        LigneCommande ligne = ligne(commande, ligneId);
        if (!ligne.getStatut().enAttente()) {
            throw new BusinessException("Cette ligne est deja partie en preparation : elle doit etre annulee");
        }
        commande.getLignes().remove(ligne);
        return RestaurationDto.CommandeDetail.de(commande);
    }

    /** Annulation d'une ligne envoyee, par un gerant : l'article revient en stock. */
    public RestaurationDto.CommandeDetail annulerLigne(Long id, Long ligneId, UtilisateurPrincipal auteur) {
        Commande commande = chargerOuverte(id);
        LigneCommande ligne = ligne(commande, ligneId);
        if (ligne.getVente() != null) {
            throw new BusinessException("Cette ligne est deja reglee : annulez la vente correspondante dans l'ecran Ventes");
        }
        if (ligne.getStatut() == LigneCommande.Statut.ANNULEE) {
            return RestaurationDto.CommandeDetail.de(commande);
        }
        if (ligne.getStatut().enAttente()) {
            return retirerLigne(id, ligneId);
        }
        if (enPreparation(ligne)) {
            impression.bonAnnulation(commande, List.of(ligne), auteur.getNomComplet());
        }
        annuler(ligne, commande, auteur);
        return RestaurationDto.CommandeDetail.de(commande);
    }

    // ---------------------------------------------------------- service

    /**
     * Envoie les lignes en brouillon : un nouveau bon par poste. Les articles
     * sans preparation sont prets aussitot. Le stock est sorti ici ; une
     * rupture bloque l'envoi entier.
     */
    public RestaurationDto.CommandeDetail envoyer(Long id, UtilisateurPrincipal caissier) {
        Commande commande = chargerOuverte(id);
        List<LigneCommande> brouillons = commande.getLignes().stream()
                .filter(l -> l.getStatut() == LigneCommande.Statut.BROUILLON)
                .toList();
        if (brouillons.isEmpty()) {
            throw new BusinessException("Aucun article a envoyer");
        }
        envoyerLignes(commande, brouillons, caissier);
        impression.bonsEnvoi(commande, brouillons, commande.getEnvois(), caissier.getNomComplet());
        return RestaurationDto.CommandeDetail.de(commande);
    }

    /**
     * Le serveur transmet ses articles en brouillon a la caisse : ils attendent
     * sa validation avant de partir en preparation. Il peut encore les
     * modifier ou les retirer tant que la caisse ne les a pas envoyes.
     */
    public RestaurationDto.CommandeDetail transmettre(Long id) {
        Commande commande = chargerOuverte(id);
        List<LigneCommande> brouillons = commande.getLignes().stream()
                .filter(l -> l.getStatut() == LigneCommande.Statut.BROUILLON)
                .toList();
        if (brouillons.isEmpty()) {
            throw new BusinessException("Aucun article a transmettre");
        }
        brouillons.forEach(l -> l.setStatut(LigneCommande.Statut.PROPOSEE));
        return RestaurationDto.CommandeDetail.de(commande);
    }

    // ------------------------------------------- validation par la caisse

    /**
     * La caisse valide les articles transmis par le serveur ou commandes par le
     * client : ils partent en preparation.
     */
    public RestaurationDto.CommandeDetail validerDemandes(Long id, UtilisateurPrincipal caissier) {
        Commande commande = chargerOuverte(id);
        List<LigneCommande> proposees = proposees(commande);
        if (proposees.isEmpty()) {
            throw new BusinessException("Aucun article a valider");
        }
        // Un serveur qui valide la demande d'une table QR sans serveur la prend en charge.
        if (caissier.getAuthorities().stream().anyMatch(a -> "ROLE_SERVEUR".equals(a.getAuthority()))) {
            prendreEnCharge(commande, caissier);
        }
        envoyerLignes(commande, proposees, caissier);
        impression.bonsEnvoi(commande, proposees, commande.getEnvois(), caissier.getNomComplet());
        return RestaurationDto.CommandeDetail.de(commande);
    }

    /**
     * La caisse ecarte les articles en attente : ceux du client disparaissent
     * (commande farfelue, plat indisponible), ceux du serveur lui reviennent
     * en brouillon pour qu'il les corrige.
     */
    public RestaurationDto.CommandeDetail refuserDemandes(Long id, UtilisateurPrincipal caissier) {
        Commande commande = chargerOuverte(id);
        commande.getLignes().stream()
                .filter(l -> l.getStatut() == LigneCommande.Statut.PROPOSEE
                        && l.getOrigine() == LigneCommande.Origine.SERVEUR)
                .forEach(l -> l.setStatut(LigneCommande.Statut.BROUILLON));
        commande.getLignes().removeIf(l -> l.getStatut() == LigneCommande.Statut.PROPOSEE);
        // Commande en ligne refusee en entier : elle n'a plus d'objet et se ferme.
        if (commande.isEnLigne() && commande.getLignes().isEmpty()) {
            commande.setStatut(Commande.Statut.ANNULEE);
            commande.setFermeeLe(Instant.now());
        }
        return RestaurationDto.CommandeDetail.de(commande);
    }

    /** Appel du client (serveur ou addition) pris en compte : il disparait du plan. */
    public RestaurationDto.CommandeDetail priseEnCompte(Long id, UtilisateurPrincipal serveur) {
        Commande commande = chargerOuverte(id);
        commande.setAppelLe(null);
        commande.setAppelMotif(null);
        prendreEnCharge(commande, serveur);
        return RestaurationDto.CommandeDetail.de(commande);
    }

    /** Lignes qu'une table peut commander elle-meme par son code QR ; au-dela, un serveur prend la main. */
    static final int MAX_LIGNES_CLIENT = 60;

    /** D'ou commande le client : une table, ou une chambre de l'hotel (sejour et nom porte sur la commande). */
    public record PlaceClient(TableRestaurant table, Long sejourId, String libelle) {

        public static PlaceClient de(TableRestaurant table) {
            return new PlaceClient(table, null, null);
        }

        public static PlaceClient de(tg.parcauto.api.hotel.NoteDeChambre.SejourOuvert s) {
            // Meme nom que nomDeChambre (note-de-chambre.ts) : la caisse y reconnait le sejour.
            String nom = "Ch. " + s.chambre() + " - " + s.client();
            return new PlaceClient(null, s.id(), nom.length() > 80 ? nom.substring(0, 80) : nom);
        }

        public boolean porte(Commande c) {
            return table != null ? c.occupe(table.getId()) : sejourId.equals(c.getSejourId());
        }
    }

    /** Commande en cours du client ; vide : a ouvrir. La place est verrouillee jusqu'a la fin de l'operation. */
    private java.util.Optional<Commande> enCours(PlaceClient place) {
        if (place.table() != null) {
            tableRepository.verrouiller(place.table().getId());
        } else if (!noteDeChambre.verrouillerSejour(place.sejourId())) {
            throw new BusinessException("Le sejour dans cette chambre est termine : adressez-vous a la reception");
        }
        return repository.ouvertes().stream().filter(place::porte).findFirst();
    }

    private Commande nouvelle(PlaceClient place) {
        Commande nouvelle = new Commande();
        nouvelle.setTable(place.table());
        nouvelle.setSejourId(place.sejourId());
        nouvelle.setLibelle(place.libelle());
        nouvelle.setServeurNom(CLIENT_QR);
        nouvelle.setOuverteLe(Instant.now());
        nouvelle.setNumero(numerotation.prochainNumero("CMD"));
        return nouvelle;
    }

    /**
     * Commande passee par le client depuis le code QR de sa table ou de sa chambre : la commande
     * en cours s'il y en a une, sinon une nouvelle. Avec validation, les
     * articles attendent un serveur ; sans, ils partent aussitot en preparation.
     */
    public Commande commandeClient(PlaceClient place, List<RestaurationDto.AjoutLigne> demandes,
                                   boolean validation) {
        Commande commande = enCours(place).orElseGet(() -> nouvelle(place));
        long dejaCommandees = commande.getLignes().stream()
                .filter(l -> l.getOrigine() == LigneCommande.Origine.CLIENT && l.getStatut() != LigneCommande.Statut.ANNULEE)
                .count();
        if (dejaCommandees + demandes.size() > MAX_LIGNES_CLIENT) {
            throw new BusinessException("Vous avez deja beaucoup commande depuis le code QR : appelez un serveur");
        }
        List<LigneCommande> nouvelles = new ArrayList<>();
        for (RestaurationDto.AjoutLigne demande : demandes) {
            Article article = articleRepository.findById(demande.articleId())
                    .filter(a -> a.isActif() && !a.isIngredient())
                    .orElseThrow(() -> new BusinessException("Un article de votre commande n'est plus a la carte"));
            LigneCommande ligne = new LigneCommande();
            ligne.setArticle(article);
            ligne.setLibelle(article.getNom());
            ligne.setPrixUnitaire(article.getPrixVente());
            ligne.setPrixAchat(article.getPrixAchat());
            ligne.setQuantite(tg.parcauto.api.common.Arrondis.quantite(demande.quantite(), article.getNom()));
            ligne.setNote(vide(demande.note()));
            ligne.choisir(options.choisir(article, demande.options(), List.of()));
            ligne.setPoste(article.getCategorie() == null ? PostePreparation.AUCUN : article.getCategorie().getPoste());
            ligne.setOrigine(LigneCommande.Origine.CLIENT);
            ligne.setStatut(LigneCommande.Statut.PROPOSEE);
            commande.ajouter(ligne);
            nouvelles.add(ligne);
        }
        if (!validation) {
            // Envoi direct sans la caisse : rien ne s'imprime (seule une validation par la caisse imprime).
            envoyerLignes(commande, nouvelles, null);
        }
        return repository.saveAndFlush(commande);
    }

    /**
     * Commande passee dans la boutique en ligne : une commande sans table, au nom
     * du client, dont les articles attendent la validation de la caisse avant de
     * partir sur les ecrans de preparation, comme une commande par code QR.
     */
    public Commande commandeEnLigne(String libelle, String note, List<RestaurationDto.AjoutLigne> demandes,
                                    Long commandeEnLigneId) {
        return commandeEnLigne(libelle, note, demandes, commandeEnLigneId, java.util.Map.of());
    }

    /** {@code prixEnLigne} : prix unitaire paye en ligne, par article (sinon le prix du catalogue). */
    public Commande commandeEnLigne(String libelle, String note, List<RestaurationDto.AjoutLigne> demandes,
                                    Long commandeEnLigneId, java.util.Map<Long, java.math.BigDecimal> prixEnLigne) {
        Commande commande = new Commande();
        commande.setLibelle(libelle != null && libelle.length() > 80 ? libelle.substring(0, 80) : libelle);
        commande.setServeurNom(CLIENT_EN_LIGNE);
        commande.setOuverteLe(Instant.now());
        commande.setNumero(numerotation.prochainNumero("CMD"));
        commande.setNote(note);
        commande.setEnLigne(true);
        commande.setCommandeEnLigneId(commandeEnLigneId);
        for (RestaurationDto.AjoutLigne demande : demandes) {
            Article article = articleRepository.findById(demande.articleId())
                    .filter(a -> a.isActif() && !a.isIngredient())
                    .orElseThrow(() -> new BusinessException("Un article de votre commande n'est plus a la carte"));
            LigneCommande ligne = new LigneCommande();
            ligne.setArticle(article);
            ligne.setLibelle(article.getNom());
            ligne.setPrixUnitaire(prixEnLigne.getOrDefault(article.getId(), article.getPrixVente()));
            ligne.setPrixAchat(article.getPrixAchat());
            ligne.setQuantite(tg.parcauto.api.common.Arrondis.quantite(demande.quantite(), article.getNom()));
            ligne.setNote(vide(demande.note()));
            ligne.setPoste(article.getCategorie() == null ? PostePreparation.AUCUN : article.getCategorie().getPoste());
            ligne.setOrigine(LigneCommande.Origine.CLIENT);
            ligne.setStatut(LigneCommande.Statut.PROPOSEE);
            commande.ajouter(ligne);
        }
        return repository.saveAndFlush(commande);
    }

    /** Appel du client depuis sa table ; une commande vide s'ouvre au besoin pour porter l'appel. */
    public Commande appelClient(PlaceClient place, Commande.Appel motif) {
        Commande commande = enCours(place).orElseGet(() -> {
            if (motif == Commande.Appel.ADDITION) {
                throw new BusinessException("Aucune commande en cours");
            }
            return nouvelle(place);
        });
        commande.setAppelLe(Instant.now());
        commande.setAppelMotif(motif);
        return repository.saveAndFlush(commande);
    }

    static final String CLIENT_QR = "Client (code QR)";
    static final String CLIENT_EN_LIGNE = "Commande en ligne";

    private static List<LigneCommande> proposees(Commande commande) {
        return commande.getLignes().stream()
                .filter(l -> l.getStatut() == LigneCommande.Statut.PROPOSEE)
                .toList();
    }

    private static void prendreEnCharge(Commande commande, UtilisateurPrincipal serveur) {
        if (commande.getServeurId() == null) {
            commande.setServeurId(serveur.getId());
            commande.setServeurNom(serveur.getNomComplet());
        }
    }

    /**
     * Envoi en preparation : un nouveau bon par poste, les articles sans
     * preparation prets aussitot, le stock sorti. Une rupture bloque l'envoi.
     */
    private void envoyerLignes(Commande commande, List<LigneCommande> lignes, UtilisateurPrincipal auteur) {
        Instant maintenant = Instant.now();
        tg.parcauto.api.pointdevente.lieu.LieuStock magasin = magasinDEnvoi(auteur);
        int envoi = commande.getEnvois() + 1;
        commande.setEnvois(envoi);
        // Categories imprimees sans ecran : personne ne les fera avancer, elles sont pretes des l'impression.
        java.util.Set<Long> imprimeesSansEcran = impression.categoriesImprimeesSansEcran();
        if (lignes.stream().anyMatch(l -> l.getId() == null)) {
            // Les lots pris sont rattaches a la ligne : elle doit exister pour qu'une annulation les retrouve.
            repository.saveAndFlush(commande);
        }
        List<Article> vendus = lignes.stream().map(LigneCommande::getArticle).toList();
        List<Article> ingredients = recettes.ingredientsDe(vendus);
        if (!ingredients.isEmpty()) {
            // Un autre envoi qui prend les memes ingredients attend la fin de celui-ci.
            stockService.verrouiller(java.util.stream.Stream.concat(vendus.stream(), ingredients.stream()).toList());
        }
        for (LigneCommande ligne : lignes) {
            ligne.setEnvoi(envoi);
            ligne.setEnvoyeeLe(maintenant);
            boolean imprimeeSeulement = ligne.getArticle().getCategorie() != null
                    && imprimeesSansEcran.contains(ligne.getArticle().getCategorie().getId());
            if (ligne.getPoste() == PostePreparation.AUCUN || imprimeeSeulement) {
                ligne.setStatut(LigneCommande.Statut.PRETE);
                ligne.setPreteLe(maintenant);
            } else {
                ligne.setStatut(LigneCommande.Statut.A_PREPARER);
            }
            if (ligne.getArticle().isSuiviStock()) {
                stockService.appliquer(ligne.getArticle(), magasin, TypeMouvementStock.VENTE, ligne.getQuantite(),
                        null, "Commande " + commande.getNumero() + " - " + commande.repere(), null);
                BigDecimal cout = lotsService.consommer(ligne.getArticle(), ligne.getQuantite(),
                        tg.parcauto.api.pointdevente.stock.SortieLot.Source.LIGNE_COMMANDE, ligne.getId(), false);
                ligne.setPrixAchat(tg.parcauto.api.pointdevente.stock.LotService.unitaire(cout, ligne.getQuantite()));
                ligne.setStockSorti(true);
                ligne.setLieu(magasin);
            } else {
                var sortie = recettes.sortir(ligne.getArticle(), ligne.getQuantite(), magasin,
                        tg.parcauto.api.pointdevente.stock.SortieLot.Source.LIGNE_COMMANDE, ligne.getId(),
                        "Commande " + commande.getNumero(), null);
                if (sortie != null) {
                    ligne.setPrixAchat(tg.parcauto.api.pointdevente.stock.LotService.unitaire(sortie.cout(), ligne.getQuantite()));
                }
            }
        }
    }

    /** Le serveur a apporte les plats prets ; sans selection, tout ce qui est pret. */
    public RestaurationDto.CommandeDetail servir(Long id, List<Long> lignes) {
        Commande commande = chargerOuverte(id);
        Instant maintenant = Instant.now();
        for (LigneCommande ligne : commande.getLignes()) {
            boolean choisie = lignes == null || lignes.isEmpty() || lignes.contains(ligne.getId());
            if (choisie && ligne.getStatut() == LigneCommande.Statut.PRETE) {
                ligne.setStatut(LigneCommande.Statut.SERVIE);
                ligne.setServieLe(maintenant);
            }
        }
        return RestaurationDto.CommandeDetail.de(commande);
    }

    /** Toute la commande passe sur une seule table ; celles qui lui etaient reunies se liberent. */
    public RestaurationDto.CommandeDetail transferer(Long id, Long tableId) {
        Commande commande = chargerOuverte(id);
        TableRestaurant table = tableRepository.verrouiller(tableId)
                .orElseThrow(() -> ResourceNotFoundException.of("Table", tableId));
        if (!table.isActif()) {
            throw new BusinessException("La table " + table.getNom() + " n'est plus au plan");
        }
        if (commande.getTable() != null && commande.getTable().getId().equals(tableId)) {
            return RestaurationDto.CommandeDetail.de(commande);
        }
        if (!commande.occupe(tableId) && repository.occupee(tableId)) {
            throw new BusinessException("La table " + table.getNom() + " est deja occupee");
        }
        commande.getTablesReunies().clear();
        commande.setTable(table);
        return RestaurationDto.CommandeDetail.de(commande);
    }

    /** Joint une table libre a celle de la commande, pour un groupe : meme commande, meme addition. */
    public RestaurationDto.CommandeDetail reunir(Long id, Long tableId) {
        Commande commande = chargerOuverte(id);
        if (commande.getTable() == null) {
            throw new BusinessException("Une commande au comptoir n'a pas de table a reunir");
        }
        TableRestaurant table = tableRepository.verrouiller(tableId)
                .orElseThrow(() -> ResourceNotFoundException.of("Table", tableId));
        if (!table.isActif()) {
            throw new BusinessException("La table " + table.getNom() + " n'est plus au plan");
        }
        if (commande.occupe(tableId)) {
            return RestaurationDto.CommandeDetail.de(commande);
        }
        if (repository.occupee(tableId)) {
            throw new BusinessException("La table " + table.getNom() + " a deja sa propre commande : seule une table libre peut etre reunie");
        }
        commande.getTablesReunies().add(table);
        return RestaurationDto.CommandeDetail.de(commande);
    }

    /** La table jointe se libere ; la commande reste sur sa table d'origine. */
    public RestaurationDto.CommandeDetail separer(Long id, Long tableId) {
        Commande commande = chargerOuverte(id);
        commande.getTablesReunies().removeIf(t -> t.getId().equals(tableId));
        return RestaurationDto.CommandeDetail.de(commande);
    }

    /** Impression de l'addition : la table passe en attente de paiement sur le plan. */
    public RestaurationDto.CommandeDetail addition(Long id) {
        Commande commande = chargerOuverte(id);
        if (commande.getLignes().stream().noneMatch(LigneCommande::aPayer)) {
            throw new BusinessException("Rien a regler sur cette commande");
        }
        commande.setAdditionLe(Instant.now());
        return RestaurationDto.CommandeDetail.de(commande);
    }

    /**
     * Annule toute la commande. Sans ligne envoyee, chacun peut le faire (la
     * table avait ete ouverte par erreur) ; sinon il faut un gerant, et rien ne
     * doit avoir ete regle.
     */
    public RestaurationDto.CommandeDetail annulerCommande(Long id, UtilisateurPrincipal auteur) {
        Commande commande = chargerOuverte(id);
        if (commande.getLignes().stream().anyMatch(l -> l.getVente() != null)) {
            throw new BusinessException("Une partie de l'addition est deja reglee : la commande ne peut plus etre annulee");
        }
        boolean envoyees = commande.getLignes().stream().anyMatch(l -> l.getStatut().facturable());
        if (envoyees && !gestionnaire(auteur)) {
            throw new BusinessException("Des articles sont deja partis en preparation : seul un gerant peut annuler");
        }
        commande.getLignes().removeIf(l -> l.getStatut().enAttente());
        // Tous les stocks d'un coup, dans l'ordre : ligne par ligne, un envoi simultane se bloquerait avec nous.
        List<Article> aRendre = new ArrayList<>(recettes.ingredientsPris(
                tg.parcauto.api.pointdevente.stock.SortieLot.Source.LIGNE_COMMANDE,
                commande.getLignes().stream().map(LigneCommande::getId).toList()));
        commande.getLignes().stream().filter(LigneCommande::isStockSorti).map(LigneCommande::getArticle).forEach(aRendre::add);
        stockService.verrouiller(aRendre);
        impression.bonAnnulation(commande,
                commande.getLignes().stream().filter(CommandeService::enPreparation).toList(), auteur.getNomComplet());
        for (LigneCommande ligne : commande.getLignes()) {
            if (ligne.getStatut() != LigneCommande.Statut.ANNULEE) {
                annuler(ligne, commande, auteur);
            }
        }
        commande.setStatut(Commande.Statut.ANNULEE);
        commande.setFermeeLe(Instant.now());
        commande.getTablesReunies().clear();
        return RestaurationDto.CommandeDetail.de(commande);
    }

    // ------------------------------------------------------ encaissement

    public RestaurationDto.ResultatEncaissement encaisser(Long id, RestaurationDto.Encaissement demande,
                                                          UtilisateurPrincipal caissier) {
        Commande commande = chargerOuverte(id);
        // Pas de reglement tant que tout n'a pas ete prepare et servi.
        List<LigneCommande> nonServies = commande.getLignes().stream()
                .filter(l -> l.getStatut().facturable() && l.getStatut() != LigneCommande.Statut.SERVIE && l.getVente() == null)
                .toList();
        if (!nonServies.isEmpty()) {
            throw new BusinessException(nonServies.size() + " article(s) pas encore servi(s) ("
                    + nonServies.stream().map(LigneCommande::getLibelle).distinct().limit(4)
                            .collect(java.util.stream.Collectors.joining(", "))
                    + ") : la commande doit etre preparee et servie avant l'encaissement");
        }
        List<LigneCommande> reglees = new ArrayList<>();
        List<Scission> scissions = new ArrayList<>();
        if (demande.lignes() == null || demande.lignes().isEmpty()) {
            if (commande.getLignes().stream().anyMatch(l -> l.getStatut() == LigneCommande.Statut.BROUILLON)) {
                throw new BusinessException("Des articles n'ont pas ete envoyes en preparation : envoyez-les ou retirez-les avant l'addition");
            }
            if (!proposees(commande).isEmpty()) {
                throw new BusinessException("Des articles attendent la validation de la caisse : validez-les ou refusez-les avant l'addition");
            }
            commande.getLignes().stream().filter(LigneCommande::aPayer).forEach(reglees::add);
        } else {
            for (RestaurationDto.LignePaiement paiement : demande.lignes()) {
                LigneCommande ligne = ligne(commande, paiement.ligneId());
                if (!ligne.aPayer() || reglees.contains(ligne)) {
                    throw new BusinessException("La ligne " + ligne.getLibelle() + " n'est pas a regler");
                }
                int comparaison = paiement.quantite().compareTo(ligne.getQuantite());
                if (comparaison > 0) {
                    throw new BusinessException("Seulement " + ligne.getQuantite().stripTrailingZeros().toPlainString()
                            + " " + ligne.getLibelle() + " sur l'addition");
                }
                if (comparaison < 0) {
                    BigDecimal avant = ligne.getQuantite();
                    LigneCommande part = scinder(commande, ligne,
                            tg.parcauto.api.common.Arrondis.quantite(paiement.quantite(), ligne.getLibelle()));
                    scissions.add(new Scission(ligne, part, avant));
                    reglees.add(part);
                } else {
                    reglees.add(ligne);
                }
            }
        }
        if (reglees.isEmpty()) {
            throw new BusinessException("Rien a regler sur cette commande");
        }

        List<LigneVente> lignesTicket = reglees.stream().map(CommandeService::versTicket).toList();
        // Au comptoir, le nom de la commande est celui du client, pas une table.
        VenteDto.Reglement reglement = demande.reglement();
        if (commande.getTable() == null && (reglement.clientNom() == null || reglement.clientNom().isBlank())) {
            reglement = new VenteDto.Reglement(reglement.remise(), reglement.modePaiement(), reglement.montantRecu(),
                    reglement.referencePaiement(), commande.repere(), reglement.sessionId(), reglement.sejourId());
        }
        Vente vente = venteService.encaisserAddition(lignesTicket, reglement, caissier,
                commande.getId(), commande.getTable() == null ? null : commande.repere());
        reglees.forEach(l -> l.setVente(vente));
        // Le chiffre d'affaires d'une commande en ligne se distingue de celui du comptoir.
        vente.setEnLigne(commande.isEnLigne());
        if (commande.getSessionId() == null) {
            commande.setSessionId(vente.getSession().getId());
        }

        boolean resteAPayer = commande.getLignes().stream()
                .anyMatch(l -> l.aPayer() || l.getStatut().enAttente());
        if (!resteAPayer) {
            commande.setStatut(Commande.Statut.ENCAISSEE);
            commande.setFermeeLe(Instant.now());
            commande.getTablesReunies().clear();
            commande.setAppelLe(null);
            commande.setAppelMotif(null);
        }
        repository.flush();
        // Apres l'ecriture : la part detachee a maintenant son identifiant.
        scissions.forEach(s -> recettes.partager(tg.parcauto.api.pointdevente.stock.SortieLot.Source.LIGNE_COMMANDE,
                s.ligne().getId(), s.part().getId(), s.part().getQuantite(), s.avant()));
        return new RestaurationDto.ResultatEncaissement(VenteDto.Ticket.de(vente),
                RestaurationDto.CommandeDetail.de(commande));
    }

    /**
     * Ticket d'addition annule : ses lignes redeviennent a payer. Une commande
     * deja close se rouvre, sans sa table si celle-ci a ete reprise depuis.
     */
    @EventListener
    public void additionAnnulee(VenteService.AdditionAnnulee evenement) {
        List<LigneCommande> lignes = ligneRepository.findByVenteId(evenement.venteId());
        lignes.forEach(l -> l.setVente(null));
        Commande commande = repository.findById(evenement.commandeId()).orElse(null);
        if (commande == null || commande.getStatut() != Commande.Statut.ENCAISSEE) {
            return;
        }
        if (commande.getTable() != null
                && repository.occupee(commande.getTable().getId())) {
            commande.setLibelle(commande.getTable().getNom() + " (reouverte)");
            commande.setTable(null);
        }
        commande.setStatut(Commande.Statut.OUVERTE);
        commande.setFermeeLe(null);
    }

    // ----------------------------------------------------------- interne

    private record Scission(LigneCommande ligne, LigneCommande part, BigDecimal avant) {
    }

    /** Detache une quantite d'une ligne pour la regler a part ; le reste attend un autre convive. */
    private static LigneCommande scinder(Commande commande, LigneCommande ligne, BigDecimal quantite) {
        ligne.setQuantite(ligne.getQuantite().subtract(quantite));
        LigneCommande part = new LigneCommande();
        part.setArticle(ligne.getArticle());
        part.setLibelle(ligne.getLibelle());
        part.setPrixUnitaire(ligne.getPrixUnitaire());
        part.setPrixAchat(ligne.getPrixAchat());
        part.setQuantite(quantite);
        part.setNote(ligne.getNote());
        part.setOptions(ligne.getOptions());
        // La part a quitte le stock avec la ligne : annulee, elle doit y revenir, au meme lieu.
        part.setStockSorti(ligne.isStockSorti());
        part.setLieu(ligne.getLieu());
        part.setPoste(ligne.getPoste());
        part.setStatut(ligne.getStatut());
        part.setEnvoi(ligne.getEnvoi());
        part.setEnvoyeeLe(ligne.getEnvoyeeLe());
        part.setPreteLe(ligne.getPreteLe());
        part.setServieLe(ligne.getServieLe());
        commande.ajouter(part);
        return part;
    }

    private static LigneVente versTicket(LigneCommande l) {
        LigneVente ligne = new LigneVente();
        ligne.setArticle(l.getArticle());
        String libelle = l.consigne() == null ? l.getLibelle() : l.getLibelle() + " (" + l.consigne() + ")";
        ligne.setLibelle(libelle.length() > 150 ? libelle.substring(0, 147) + "..." : libelle);
        ligne.setPrixUnitaire(l.getPrixUnitaire());
        ligne.setPrixAchat(l.getPrixAchat());
        ligne.setQuantite(l.getQuantite());
        ligne.setRemise(BigDecimal.ZERO.setScale(2));
        ligne.setTotal(l.total().setScale(2, RoundingMode.HALF_UP));
        return ligne;
    }

    private void annuler(LigneCommande ligne, Commande commande, UtilisateurPrincipal auteur) {
        // Sans preparation, un article « pret » n'a pas ete entame ; sinon la cuisine a deja pris les ingredients.
        boolean entame = !(ligne.getStatut() == LigneCommande.Statut.A_PREPARER
                || ligne.getStatut() == LigneCommande.Statut.PRETE && ligne.getPoste() == PostePreparation.AUCUN);
        ligne.setStatut(LigneCommande.Statut.ANNULEE);
        ligne.setAnnuleeLe(Instant.now());
        ligne.setAnnuleePar(auteur.getNomComplet());
        // Ne revient que ce qui est sorti, la ou il est sorti.
        if (ligne.isStockSorti()) {
            stockService.appliquer(ligne.getArticle(), ligne.getLieu(), TypeMouvementStock.RETOUR, ligne.getQuantite(),
                    null, "Annulation sur la commande " + commande.getNumero(), null);
            lotsService.restituer(ligne.getArticle(), ligne.getQuantite(),
                    tg.parcauto.api.pointdevente.stock.SortieLot.Source.LIGNE_COMMANDE, ligne.getId(), ligne.getPrixAchat());
            ligne.setStockSorti(false);
        }
        recettes.annuler(tg.parcauto.api.pointdevente.stock.SortieLot.Source.LIGNE_COMMANDE, ligne.getId(), entame,
                "Annulation sur la commande " + commande.getNumero());
    }

    /**
     * Avec des entrepots, le stock sort du magasin de la caisse de celui qui
     * envoie ; a defaut (commande QR envoyee sans la caisse), de la seule caisse
     * ouverte, sinon du magasin principal.
     */
    private tg.parcauto.api.pointdevente.lieu.LieuStock magasinDEnvoi(UtilisateurPrincipal auteur) {
        if (!lieux.actif()) {
            return null;
        }
        java.util.Optional<tg.parcauto.api.pointdevente.caisse.SessionCaisse> session = auteur != null
                ? sessionsTravail.courante(auteur, null) : java.util.Optional.empty();
        return session.map(s -> lieux.lieuDeCaisse(s.getCaisse())).orElse(null);
    }

    /** Partie en preparation et pas encore servie : la cuisine doit savoir qu'elle est annulee. */
    private static boolean enPreparation(LigneCommande l) {
        return l.getStatut() == LigneCommande.Statut.A_PREPARER || l.getStatut() == LigneCommande.Statut.EN_PREPARATION
                || l.getStatut() == LigneCommande.Statut.PRETE;
    }

    private static boolean gestionnaire(UtilisateurPrincipal p) {
        return p.getAuthorities().stream().anyMatch(a ->
                a.getAuthority().equals(Role.ADMIN.authority()) || a.getAuthority().equals(Role.GERANT.authority()));
    }

    private static LigneCommande ligne(Commande commande, Long ligneId) {
        return commande.getLignes().stream()
                .filter(l -> l.getId().equals(ligneId))
                .findFirst()
                .orElseThrow(() -> ResourceNotFoundException.of("Ligne de commande", ligneId));
    }

    private Commande charger(Long id) {
        return repository.detail(id).orElseThrow(() -> ResourceNotFoundException.of("Commande", id));
    }

    private Commande chargerOuverte(Long id) {
        Commande commande = charger(id);
        if (!commande.ouverte()) {
            throw new BusinessException("La commande " + commande.getNumero() + " est close");
        }
        return commande;
    }

    private static String vide(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.trim();
    }
}
