package tg.parcauto.api.pointdevente.restauration.qr;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.hotel.Chambre;
import tg.parcauto.api.hotel.ChambreRepository;
import tg.parcauto.api.hotel.NoteDeChambre;
import tg.parcauto.api.parametrage.SocieteService;
import tg.parcauto.api.pointdevente.catalogue.ArticleRepository;
import tg.parcauto.api.pointdevente.catalogue.CategorieRepository;
import tg.parcauto.api.pointdevente.restauration.Commande;
import tg.parcauto.api.pointdevente.restauration.CommandeRepository;
import tg.parcauto.api.pointdevente.restauration.CommandeService;
import tg.parcauto.api.pointdevente.restauration.CommandeService.PlaceClient;
import tg.parcauto.api.pointdevente.restauration.LigneCommande;
import tg.parcauto.api.pointdevente.restauration.ReglageRestauration;
import tg.parcauto.api.pointdevente.restauration.ReglageService;
import tg.parcauto.api.pointdevente.restauration.RestaurationDto;
import tg.parcauto.api.pointdevente.restauration.TableRestaurant;
import tg.parcauto.api.pointdevente.restauration.TableRestaurantRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Carte en ligne d'une table ou d'une chambre : le client consulte la carte, commande, suit sa
 * commande, appelle un serveur ou demande l'addition. L'entreprise et le lieu
 * viennent du jeton du code QR (voir {@link ContexteTableInterceptor}).
 * <p>
 * Protection contre les abus : quantites et nombre de lignes bornes, au plus
 * {@value #ENVOIS_MAX} envois par table et par {@value #FENETRE_MINUTES}
 * minutes, et par defaut la validation d'un serveur avant la cuisine.
 */
@Service
@RequiredArgsConstructor
public class CarteEnLigneService {

    static final int ENVOIS_MAX = 6;
    static final int FENETRE_MINUTES = 5;

    private final TableRestaurantRepository tableRepository;
    private final ChambreRepository chambreRepository;
    private final NoteDeChambre noteDeChambre;
    private final CommandeRepository commandeRepository;
    private final CategorieRepository categorieRepository;
    private final ArticleRepository articleRepository;
    private final CommandeService commandeService;
    private final ReglageService reglageService;
    private final SocieteService societeService;
    private final tg.parcauto.api.pointdevente.caisse.SessionTravailService sessionsTravail;
    private final tg.parcauto.api.pointdevente.restauration.OptionsPlatService options;

    /** Horodatage des derniers envois par table, pour freiner les envois en rafale. */
    static final int MAX_LIGNES_ENVOI_DIRECT = 10;

    private final Map<LieuQr, Deque<Instant>> envois = new ConcurrentHashMap<>();

    @Transactional(readOnly = true)
    public CarteEnLigneDto.Carte carte(LieuQr lieu) {
        String nom = lieu.chambre() ? chambre(lieu.id()).getNumero() : table(lieu.id()).getNom();
        Optional<PlaceClient> place = place(lieu);
        ReglageRestauration reglage = reglageService.courant();
        var identite = societeService.lire();
        List<CarteEnLigneDto.Categorie> categories = categorieRepository.findAllByOrderByOrdreAscNomAsc().stream()
                .filter(c -> c.isActif())
                .map(c -> new CarteEnLigneDto.Categorie(c.getId(), c.getNom(), c.getCouleur(), c.getIcone()))
                .toList();
        List<CarteEnLigneDto.Article> articles = articleRepository.findAll().stream()
                .filter(a -> a.isActif() && !a.isIngredient())
                .sorted(Comparator.comparing(a -> a.getNom().toLowerCase()))
                .map(a -> new CarteEnLigneDto.Article(a.getId(), a.getNom(),
                        a.getCategorie() == null ? null : a.getCategorie().getId(), a.getPrixVente(), a.getImage(),
                        !a.isSuiviStock() || a.getStockActuel().signum() > 0))
                .toList();
        // Caisse fermee : la carte se consulte, mais ne prend ni commande ni appel.
        boolean caisseOuverte = sessionsTravail.uneCaisseOuverte();
        return new CarteEnLigneDto.Carte(identite.nom(), identite.logo(), reglage.getMessageAccueil(),
                nom, reglage.isQrActif() && caisseOuverte && place.isPresent(), reglage.isQrValidation(),
                categories, articles, suivi(lieu), caisseOuverte, optionsVisibles(categories),
                lieu.chambre() ? new CarteEnLigneDto.ChambreClient(place.isPresent(), noteDeChambre.active()) : null);
    }

    /** Options des seules categories a la carte : celles d'une categorie masquee restent privees. */
    private List<tg.parcauto.api.pointdevente.restauration.OptionsPlatService.Reponse> optionsVisibles(
            List<CarteEnLigneDto.Categorie> categories) {
        java.util.Set<Long> visibles = categories.stream().map(CarteEnLigneDto.Categorie::id)
                .collect(java.util.stream.Collectors.toSet());
        return options.lister().stream()
                .map(g -> new tg.parcauto.api.pointdevente.restauration.OptionsPlatService.Reponse(g.id(), g.nom(),
                        g.choixUnique(), g.categorieIds().stream().filter(visibles::contains).toList(), g.choix()))
                .filter(g -> !g.categorieIds().isEmpty())
                .toList();
    }

    @Transactional
    public CarteEnLigneDto.Suivi commander(LieuQr lieu, CarteEnLigneDto.Demande demande) {
        PlaceClient place = exigerPlace(lieu);
        ReglageRestauration reglage = reglageService.courant();
        if (!reglage.isQrActif()) {
            throw new BusinessException("La commande en ligne n'est pas ouverte : appelez un serveur");
        }
        exigerCaisseOuverte();
        // Sans validation, l'envoi sort aussitot les ingredients de chaque plat : il reste court.
        if (!reglage.isQrValidation() && demande.lignes().size() > MAX_LIGNES_ENVOI_DIRECT) {
            throw new BusinessException("Envoyez au plus " + MAX_LIGNES_ENVOI_DIRECT + " articles a la fois");
        }
        freiner(lieu);
        try {
            commandeService.commandeClient(place, demande.lignes().stream()
                    .map(l -> new RestaurationDto.AjoutLigne(l.articleId(), l.quantite(), l.note(), l.options()))
                    .toList(), reglage.isQrValidation());
        } catch (BusinessException e) {
            // Le client n'a pas a connaitre le stock de l'etablissement.
            if (e.getMessage() != null && e.getMessage().startsWith("Stock insuffisant")) {
                throw new BusinessException("Un article de votre commande n'est plus disponible en quantite suffisante :"
                        + " retirez-le ou appelez un serveur");
            }
            throw e;
        }
        return suivi(lieu);
    }

    @Transactional
    public CarteEnLigneDto.Suivi appeler(LieuQr lieu, Commande.Appel motif) {
        exigerCaisseOuverte();
        PlaceClient place = exigerPlace(lieu);
        freiner(lieu);
        commandeService.appelClient(place, motif);
        return suivi(lieu);
    }

    private void exigerCaisseOuverte() {
        if (!sessionsTravail.uneCaisseOuverte()) {
            throw new BusinessException("L'etablissement ne prend pas de commande pour le moment : la caisse est fermee");
        }
    }

    @Transactional(readOnly = true)
    public CarteEnLigneDto.Suivi suivi(LieuQr lieu) {
        return place(lieu)
                .flatMap(p -> commandeRepository.ouvertes().stream().filter(p::porte).findFirst())
                .map(CarteEnLigneService::versSuivi)
                .orElse(null);
    }

    private static CarteEnLigneDto.Suivi versSuivi(Commande c) {
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal reste = BigDecimal.ZERO;
        for (LigneCommande l : c.getLignes()) {
            if (l.getStatut().facturable()) {
                total = total.add(l.total());
            }
            if (l.aPayer()) {
                reste = reste.add(l.total());
            }
        }
        List<CarteEnLigneDto.LigneSuivi> lignes = c.getLignes().stream()
                .filter(l -> l.getStatut() != LigneCommande.Statut.ANNULEE)
                .map(l -> new CarteEnLigneDto.LigneSuivi(l.getLibelle(), l.getQuantite(),
                        l.total().setScale(2, RoundingMode.HALF_UP), l.consigne(), l.getStatut()))
                .toList();
        return new CarteEnLigneDto.Suivi(c.getNumero(), lignes, total.setScale(2, RoundingMode.HALF_UP),
                reste.setScale(2, RoundingMode.HALF_UP), c.getAppelMotif(), c.getAppelLe());
    }

    /** Au-dela de quelques envois rapproches, le client doit patienter ou appeler un serveur. */
    private void freiner(LieuQr lieu) {
        Instant maintenant = Instant.now();
        Instant limite = maintenant.minus(Duration.ofMinutes(FENETRE_MINUTES));
        Deque<Instant> historique = envois.computeIfAbsent(lieu, id -> new ArrayDeque<>());
        synchronized (historique) {
            while (!historique.isEmpty() && historique.peekFirst().isBefore(limite)) {
                historique.pollFirst();
            }
            if (historique.size() >= ENVOIS_MAX) {
                throw new BusinessException("Trop de demandes depuis ce code QR : patientez un instant ou appelez un serveur");
            }
            historique.addLast(maintenant);
        }
    }

    /** Place du client ; vide dans une chambre sans client en sejour : la carte se consulte seulement. */
    private Optional<PlaceClient> place(LieuQr lieu) {
        return lieu.chambre() ? noteDeChambre.sejourDe(chambre(lieu.id())).map(PlaceClient::de)
                : Optional.of(PlaceClient.de(table(lieu.id())));
    }

    private PlaceClient exigerPlace(LieuQr lieu) {
        return place(lieu).orElseThrow(() -> new BusinessException(
                "Aucun sejour n'est enregistre dans cette chambre : adressez-vous a la reception"));
    }

    private Chambre chambre(Long id) {
        return chambreRepository.findById(id)
                .filter(c -> c.isActif() && noteDeChambre.hotelActif())
                .orElseThrow(() -> new ResourceNotFoundException("Ce code QR n'est plus valable : demandez a la reception"));
    }

    private TableRestaurant table(Long id) {
        return tableRepository.findById(id)
                .filter(TableRestaurant::isActif)
                .orElseThrow(() -> new ResourceNotFoundException("Cette table n'existe plus"));
    }
}
