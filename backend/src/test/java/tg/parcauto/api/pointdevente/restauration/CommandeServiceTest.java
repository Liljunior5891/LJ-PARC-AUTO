package tg.parcauto.api.pointdevente.restauration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.catalogue.ArticleRepository;
import tg.parcauto.api.pointdevente.catalogue.Categorie;
import tg.parcauto.api.pointdevente.catalogue.PostePreparation;
import tg.parcauto.api.pointdevente.caisse.SessionCaisse;
import tg.parcauto.api.pointdevente.stock.MouvementStockRepository;
import tg.parcauto.api.pointdevente.stock.StockService;
import tg.parcauto.api.pointdevente.vente.ModePaiementPdv;
import tg.parcauto.api.pointdevente.vente.Vente;
import tg.parcauto.api.pointdevente.vente.VenteService;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.Utilisateur;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CommandeServiceTest {

    private final AtomicLong identifiants = new AtomicLong(100);

    private CommandeService service;
    private CommandeRepository repository;
    private VenteService venteService;
    private Commande commande;
    private Article poulet;
    private Article biere;
    private Article eau;

    @BeforeEach
    void preparer() {
        repository = mock(CommandeRepository.class);
        MouvementStockRepository mouvements = mock(MouvementStockRepository.class);
        when(mouvements.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        StockService stockService = new StockService(mock(ArticleRepository.class), mouvements, org.mockito.Mockito.mock(tg.parcauto.api.pointdevente.lieu.LieuStockService.class), org.mockito.Mockito.mock(tg.parcauto.api.pointdevente.stock.LotService.class));
        org.springframework.test.util.ReflectionTestUtils.setField(stockService, "em", mock(jakarta.persistence.EntityManager.class));
        venteService = mock(VenteService.class);
        ArticleRepository articles = mock(ArticleRepository.class);

        poulet = article(1L, "Poulet braise", "3500", PostePreparation.CUISINE, null);
        biere = article(2L, "Biere", "800", PostePreparation.BAR, "24");
        eau = article(3L, "Eau minerale", "500", PostePreparation.AUCUN, "10");
        when(articles.findById(1L)).thenReturn(Optional.of(poulet));
        when(articles.findById(2L)).thenReturn(Optional.of(biere));
        when(articles.findById(3L)).thenReturn(Optional.of(eau));

        commande = new Commande();
        commande.setId(10L);
        commande.setNumero("CMD-2026-0001");
        commande.setLibelle("Comptoir");
        commande.setServeurId(5L);
        commande.setServeurNom("Afi");
        when(repository.detail(10L)).thenReturn(Optional.of(commande));
        // Comme Hibernate au flush : chaque nouvelle ligne recoit un identifiant.
        when(repository.saveAndFlush(any())).thenAnswer(invocation -> numeroter(invocation.getArgument(0)));
        when(repository.findById(10L)).thenReturn(Optional.of(commande));

        when(venteService.encaisserAddition(any(), any(), any(), anyLong(), any())).thenAnswer(invocation -> {
            Vente vente = new Vente();
            vente.setId(identifiants.incrementAndGet());
            vente.setNumero("TK-" + vente.getId());
            vente.setSession(new SessionCaisse());
            vente.setModePaiement(ModePaiementPdv.ESPECES);
            List<tg.parcauto.api.pointdevente.vente.LigneVente> lignes = invocation.getArgument(0);
            lignes.forEach(vente::ajouter);
            vente.setTotal(lignes.stream().map(l -> l.getTotal()).reduce(BigDecimal.ZERO, BigDecimal::add));
            return vente;
        });

        impression = mock(tg.parcauto.api.pointdevente.impression.ImpressionService.class);
        service = new CommandeService(repository, mock(LigneCommandeRepository.class),
                tables, articles, stockService,
                mock(tg.parcauto.api.pointdevente.stock.LotService.class), venteService,
                mock(tg.parcauto.api.pointdevente.caisse.SessionTravailService.class), mock(NumerotationService.class),
                impression, mock(tg.parcauto.api.pointdevente.lieu.LieuStockService.class),
                mock(tg.parcauto.api.pointdevente.caisse.PerimetreCaisse.class), recettes,
                new OptionsPlatService(groupes, mock(tg.parcauto.api.pointdevente.catalogue.CategorieRepository.class)),
                mock(ReservationRepository.class), noteDeChambre);
        when(tables.verrouiller(anyLong())).thenAnswer(i -> Optional.of(tableNommee(i.getArgument(0))));
    }

    private tg.parcauto.api.pointdevente.impression.ImpressionService impression;
    private final TableRestaurantRepository tables = mock(TableRestaurantRepository.class);
    private final GroupeOptionsRepository groupes = mock(GroupeOptionsRepository.class);

    private static TableRestaurant tableNommee(Long id) {
        TableRestaurant t = new TableRestaurant();
        t.setId(id);
        t.setNom("T" + id);
        return t;
    }

    private static List<OptionsPlatService.Demande> options(String... libelles) {
        return java.util.Arrays.stream(libelles)
                .map(l -> new OptionsPlatService.Demande(l.equals("Oeuf") ? 2L : 1L, l)).toList();
    }

    /** Cuisson (un seul choix) et supplements, pour les plats de la categorie du poulet. */
    private void proposerDesOptions() {
        poulet.getCategorie().setId(50L);
        GroupeOptions cuisson = new GroupeOptions();
        cuisson.setId(1L);
        cuisson.setNom("Cuisson");
        cuisson.setChoixUnique(true);
        cuisson.setChoix(List.of(new OptionChoisie(null, "Bien cuit", BigDecimal.ZERO), new OptionChoisie(null, "A point", BigDecimal.ZERO)));
        GroupeOptions supplements = new GroupeOptions();
        supplements.setId(2L);
        supplements.setNom("Supplements");
        supplements.setChoix(List.of(new OptionChoisie(null, "Oeuf", new BigDecimal("200"))));
        for (GroupeOptions g : List.of(cuisson, supplements)) {
            g.getCategories().add(poulet.getCategorie());
        }
        when(groupes.findAllByOrderByIdAsc()).thenReturn(List.of(cuisson, supplements));
    }

    @Test
    @DisplayName("Un supplement s'ajoute au prix du plat, se retire, et se lit en cuisine comme sur l'addition")
    void supplements() {
        proposerDesOptions();
        service.ajouter(10L, new RestaurationDto.AjoutLigne(1L, BigDecimal.ONE, "sans oignon", options("Bien cuit", "Oeuf")));
        LigneCommande ligne = commande.getLignes().get(0);
        numeroter(commande);
        assertThat(ligne.getPrixUnitaire()).isEqualByComparingTo("3700");
        assertThat(ligne.consigne()).isEqualTo("Bien cuit, + Oeuf, sans oignon");

        // Le meme plat sans option fait une autre ligne.
        ajouter(1L, "1");
        assertThat(commande.getLignes()).hasSize(2);

        service.modifierLigne(10L, ligne.getId(), new RestaurationDto.ModificationLigne(BigDecimal.ONE, null, null));
        assertThat(ligne.getPrixUnitaire()).isEqualByComparingTo("3700");
        service.modifierLigne(10L, ligne.getId(), new RestaurationDto.ModificationLigne(BigDecimal.ONE, null, List.of()));
        assertThat(ligne.getPrixUnitaire()).isEqualByComparingTo("3500");
        assertThat(ligne.consigne()).isNull();
    }

    @Test
    @DisplayName("Deux cuissons, un choix inconnu ou une option d'une autre categorie sont refuses ; un choix deja pris reste")
    void optionsRefusees() {
        proposerDesOptions();
        for (RestaurationDto.AjoutLigne refus : List.of(
                new RestaurationDto.AjoutLigne(1L, BigDecimal.ONE, null, options("Bien cuit", "A point")),
                new RestaurationDto.AjoutLigne(1L, BigDecimal.ONE, null, options("Bleu")),
                new RestaurationDto.AjoutLigne(2L, BigDecimal.ONE, null, options("Oeuf")))) {
            assertThatThrownBy(() -> service.ajouter(10L, refus)).isInstanceOf(BusinessException.class);
        }
        service.ajouter(10L, new RestaurationDto.AjoutLigne(1L, BigDecimal.ONE, null, options("Oeuf")));
        numeroter(commande);
        when(groupes.findAllByOrderByIdAsc()).thenReturn(List.of());
        service.modifierLigne(10L, commande.getLignes().get(0).getId(),
                new RestaurationDto.ModificationLigne(BigDecimal.ONE, null, options("Oeuf")));
        assertThat(commande.getLignes().get(0).getPrixUnitaire()).isEqualByComparingTo("3700");
    }

    @Test
    @DisplayName("Tables reunies : une seule commande, meme par code QR ; l'encaissement les libere")
    void tablesReunies() {
        commande.setTable(table());
        service.reunir(10L, 4L);
        assertThat(commande.repere()).isEqualTo("T3 + T4");
        when(repository.occupee(5L)).thenReturn(true);
        assertThatThrownBy(() -> service.reunir(10L, 5L)).isInstanceOf(BusinessException.class);

        when(repository.ouvertes()).thenReturn(List.of(commande));
        assertThat(service.commandeClient(CommandeService.PlaceClient.de(tableNommee(4L)),
                List.of(new RestaurationDto.AjoutLigne(2L, BigDecimal.ONE, null)), false)).isSameAs(commande);

        toutServir();
        service.encaisser(10L, encaissement(null), caissier());
        assertThat(commande.getStatut()).isEqualTo(Commande.Statut.ENCAISSEE);
        assertThat(commande.getTablesReunies()).isEmpty();
    }
    private final tg.parcauto.api.pointdevente.recette.RecettePlatService recettes =
            mock(tg.parcauto.api.pointdevente.recette.RecettePlatService.class);

    @Test
    @DisplayName("Article suivi en stock : la part reglee a part revient aussi en stock si tout est annule")
    void partRevientEnStock() {
        ajouter(2L, "2");
        service.envoyer(10L, caissier());
        toutServir();
        LigneCommande ligne = commande.getLignes().get(0);
        assertThat(biere.getStockActuel()).isEqualByComparingTo("22");
        service.encaisser(10L, encaissement(List.of(new RestaurationDto.LignePaiement(ligne.getId(), BigDecimal.ONE))), caissier());
        numeroter(commande);
        LigneCommande part = commande.getLignes().get(1);
        assertThat(part.isStockSorti()).isTrue();
        part.setVente(null);
        service.annulerLigne(10L, ligne.getId(), principal(Role.GERANT));
        service.annulerLigne(10L, part.getId(), principal(Role.GERANT));
        assertThat(biere.getStockActuel()).isEqualByComparingTo("24");
    }

    @Test
    @DisplayName("La part d'un convive emporte ses ingredients")
    void partAvecSesIngredients() {
        ajouter(1L, "3");
        service.envoyer(10L, caissier());
        toutServir();
        LigneCommande ligne = commande.getLignes().get(0);
        org.mockito.Mockito.doAnswer(i -> numeroter(commande)).when(repository).flush();
        service.encaisser(10L, encaissement(List.of(new RestaurationDto.LignePaiement(ligne.getId(), BigDecimal.ONE))), caissier());
        org.mockito.Mockito.verify(recettes).partager(tg.parcauto.api.pointdevente.stock.SortieLot.Source.LIGNE_COMMANDE,
                ligne.getId(), commande.getLignes().get(1).getId(), BigDecimal.ONE, new BigDecimal("3"));
    }

    @Test
    @DisplayName("Un plat annule rend ses ingredients tant que la cuisine n'a pas commence ; ensuite ils sont perdus")
    void annulationSelonLaPreparation() {
        when(recettes.sortir(any(), any(), any(), any(), any(), any(), any())).thenReturn(
                new tg.parcauto.api.pointdevente.recette.RecettePlatService.Sortie(new BigDecimal("900"), List.of("Riz : 0.1 kg")));
        ajouter(1L, "2");
        service.envoyer(10L, caissier());
        ajouter(1L, "1");
        service.envoyer(10L, caissier());
        LigneCommande attente = commande.getLignes().get(0);
        LigneCommande commencee = commande.getLignes().get(1);
        // Un ingredient manquant n'arrete pas l'envoi, et le cout du plat vient de sa recette.
        assertThat(attente.getPrixAchat()).isEqualByComparingTo("450");
        commencee.setStatut(LigneCommande.Statut.EN_PREPARATION);

        service.annulerLigne(10L, attente.getId(), caissier());
        service.annulerLigne(10L, commencee.getId(), caissier());

        var source = tg.parcauto.api.pointdevente.stock.SortieLot.Source.LIGNE_COMMANDE;
        org.mockito.Mockito.verify(recettes).annuler(org.mockito.ArgumentMatchers.eq(source),
                org.mockito.ArgumentMatchers.eq(attente.getId()), org.mockito.ArgumentMatchers.eq(false), any());
        org.mockito.Mockito.verify(recettes).annuler(org.mockito.ArgumentMatchers.eq(source),
                org.mockito.ArgumentMatchers.eq(commencee.getId()), org.mockito.ArgumentMatchers.eq(true), any());
    }

    @Test
    @DisplayName("Le client attend depuis l'ouverture, puis depuis son plus ancien article non servi")
    void attente() {
        java.time.Instant ouverture = java.time.Instant.parse("2026-12-20T12:00:00Z");
        commande.setOuverteLe(ouverture);
        assertThat(RestaurationDto.CommandeResume.de(commande).attendDepuis()).isEqualTo(ouverture);

        ajouter(1L, "1");
        ajouter(3L, "1");
        service.envoyer(10L, caissier());
        LigneCommande plat = commande.getLignes().get(0);
        LigneCommande boisson = commande.getLignes().get(1);
        plat.setEnvoyeeLe(ouverture.plusSeconds(600));
        boisson.setEnvoyeeLe(ouverture.plusSeconds(300));
        assertThat(RestaurationDto.CommandeResume.de(commande).attendDepuis()).isEqualTo(ouverture.plusSeconds(300));

        boisson.setStatut(LigneCommande.Statut.SERVIE);
        assertThat(RestaurationDto.CommandeResume.de(commande).attendDepuis()).isEqualTo(ouverture.plusSeconds(600));

        commande.setAdditionLe(ouverture.plusSeconds(900));
        assertThat(RestaurationDto.CommandeResume.de(commande).attendDepuis()).isNull();
        commande.setAdditionLe(ouverture.plusSeconds(400));
        assertThat(RestaurationDto.CommandeResume.de(commande).attendDepuis()).isEqualTo(ouverture.plusSeconds(600));
        plat.setStatut(LigneCommande.Statut.SERVIE);
        assertThat(RestaurationDto.CommandeResume.de(commande).attendDepuis()).isNull();
    }

    @Test
    @DisplayName("L'envoi forme un bon par poste, sort le stock et rend pret ce qui se sert tel quel")
    void envoi() {
        ajouter(1L, "2");
        ajouter(2L, "3");
        ajouter(3L, "1");

        RestaurationDto.CommandeDetail detail = service.envoyer(10L, caissier());

        assertThat(detail.lignes()).extracting(RestaurationDto.LigneReponse::statut).containsExactly(
                LigneCommande.Statut.A_PREPARER, LigneCommande.Statut.A_PREPARER, LigneCommande.Statut.PRETE);
        assertThat(detail.lignes()).allSatisfy(l -> assertThat(l.envoi()).isEqualTo(1));
        assertThat(biere.getStockActuel()).isEqualByComparingTo("21");
        assertThat(eau.getStockActuel()).isEqualByComparingTo("9");
        assertThat(detail.resume().total()).isEqualByComparingTo("9900");
    }

    @Test
    @DisplayName("Un second envoi porte le numero de bon suivant et ne renvoie pas les lignes deja parties")
    void secondEnvoi() {
        ajouter(1L, "1");
        service.envoyer(10L, caissier());
        ajouter(2L, "2");

        RestaurationDto.CommandeDetail detail = service.envoyer(10L, caissier());

        assertThat(detail.lignes()).extracting(RestaurationDto.LigneReponse::envoi).containsExactly(1, 2);
        assertThat(biere.getStockActuel()).isEqualByComparingTo("22");
    }

    @Test
    @DisplayName("Une rupture de stock bloque l'envoi")
    void rupture() {
        ajouter(3L, "11");

        assertThatThrownBy(() -> service.envoyer(10L, caissier()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Stock insuffisant");
    }

    @Test
    @DisplayName("Le partage par convive scinde une ligne et laisse la commande ouverte")
    void partage() {
        ajouter(2L, "3");
        service.envoyer(10L, caissier());
        toutServir();
        Long ligneBiere = commande.getLignes().get(0).getId();

        RestaurationDto.ResultatEncaissement resultat = service.encaisser(10L, encaissement(
                List.of(new RestaurationDto.LignePaiement(ligneBiere, new BigDecimal("1")))), caissier());

        assertThat(resultat.ticket().total()).isEqualByComparingTo("800");
        assertThat(resultat.commande().resume().statut()).isEqualTo(Commande.Statut.OUVERTE);
        assertThat(resultat.commande().resume().resteAPayer()).isEqualByComparingTo("1600");
        assertThat(commande.getLignes()).hasSize(2);
    }

    @Test
    @DisplayName("Regler tout le reste ferme la commande")
    void reglementComplet() {
        ajouter(1L, "1");
        ajouter(2L, "2");
        service.envoyer(10L, caissier());
        toutServir();

        RestaurationDto.ResultatEncaissement resultat = service.encaisser(10L, encaissement(null), caissier());

        assertThat(resultat.ticket().total()).isEqualByComparingTo("5100");
        assertThat(resultat.commande().resume().statut()).isEqualTo(Commande.Statut.ENCAISSEE);
        assertThat(commande.getFermeeLe()).isNotNull();
    }

    @Test
    @DisplayName("L'addition complete est refusee tant que des articles n'ont pas ete envoyes")
    void brouillonBloqueAddition() {
        ajouter(1L, "1");
        service.envoyer(10L, caissier());
        toutServir();
        ajouter(2L, "1");

        assertThatThrownBy(() -> service.encaisser(10L, encaissement(null), caissier()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("pas ete envoyes");
    }

    @Test
    @DisplayName("Une commande en preparation, ou prete mais pas servie, ne s'encaisse pas")
    void encaissementApresService() {
        ajouter(1L, "1");
        ajouter(3L, "1");
        service.envoyer(10L, caissier());

        assertThatThrownBy(() -> service.encaisser(10L, encaissement(null), caissier()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("2 article(s) pas encore servi(s)");

        commande.getLignes().get(0).setStatut(LigneCommande.Statut.SERVIE);
        assertThatThrownBy(() -> service.encaisser(10L, encaissement(null), caissier()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("1 article(s) pas encore servi(s)");

        toutServir();
        assertThat(service.encaisser(10L, encaissement(null), caissier()).commande().resume().statut())
                .isEqualTo(Commande.Statut.ENCAISSEE);
    }

    @Test
    @DisplayName("Un serveur n'annule pas une commande partie en cuisine ; un gerant le peut et le stock revient")
    void annulation() {
        ajouter(2L, "2");
        service.envoyer(10L, caissier());

        assertThatThrownBy(() -> service.annulerCommande(10L, principal(Role.SERVEUR)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("gerant");

        service.annulerCommande(10L, principal(Role.GERANT));
        assertThat(commande.getStatut()).isEqualTo(Commande.Statut.ANNULEE);
        assertThat(biere.getStockActuel()).isEqualByComparingTo("24");
    }

    @Test
    @DisplayName("Le meme article sans consigne s'additionne ; avec une consigne, il forme une ligne a part")
    void regroupement() {
        ajouter(1L, "1");
        ajouter(1L, "1");
        service.ajouter(10L, new RestaurationDto.AjoutLigne(1L, BigDecimal.ONE, "bien cuit"));

        assertThat(commande.getLignes()).hasSize(2);
        assertThat(commande.getLignes().get(0).getQuantite()).isEqualByComparingTo("2");
    }

    @Test
    @DisplayName("Code QR avec validation : la demande du client attend un serveur, sans toucher au stock")
    void demandeClientAValider() {
        TableRestaurant table = table();
        when(repository.ouvertes()).thenReturn(List.of());

        Commande c = service.commandeClient(CommandeService.PlaceClient.de(table), List.of(new RestaurationDto.AjoutLigne(2L, new BigDecimal("2"), null)), true);

        assertThat(c.getLignes()).allSatisfy(l -> {
            assertThat(l.getStatut()).isEqualTo(LigneCommande.Statut.PROPOSEE);
            assertThat(l.getOrigine()).isEqualTo(LigneCommande.Origine.CLIENT);
        });
        assertThat(c.getServeurId()).isNull();
        assertThat(biere.getStockActuel()).isEqualByComparingTo("24");
        assertThat(RestaurationDto.CommandeResume.de(c).aValider()).isEqualTo(1);
        assertThat(RestaurationDto.CommandeResume.de(c).total()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("Code QR sans validation : la demande part aussitot en preparation")
    void demandeClientDirecte() {
        when(repository.ouvertes()).thenReturn(List.of());

        Commande c = service.commandeClient(CommandeService.PlaceClient.de(table()), List.of(new RestaurationDto.AjoutLigne(2L, BigDecimal.ONE, null)), false);

        assertThat(c.getLignes().get(0).getStatut()).isEqualTo(LigneCommande.Statut.A_PREPARER);
        assertThat(biere.getStockActuel()).isEqualByComparingTo("23");
    }

    @Test
    @DisplayName("Le serveur valide la demande du client : elle part en preparation et il prend la table")
    void validationParLeServeur() {
        commande.setServeurId(null);
        commande.setServeurNom(CommandeService.CLIENT_QR);
        when(repository.ouvertes()).thenReturn(List.of(commande));
        commande.setTable(table());
        service.commandeClient(CommandeService.PlaceClient.de(commande.getTable()), List.of(new RestaurationDto.AjoutLigne(1L, BigDecimal.ONE, "bien cuit")), true);

        assertThatThrownBy(() -> service.encaisser(10L, encaissement(null), caissier()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("validez-les ou refusez-les");

        RestaurationDto.CommandeDetail detail = service.validerDemandes(10L, principal(Role.SERVEUR));
        assertThat(detail.lignes()).extracting(RestaurationDto.LigneReponse::statut)
                .containsExactly(LigneCommande.Statut.A_PREPARER);
        assertThat(commande.getServeurId()).isEqualTo(7L);
    }

    @Test
    @DisplayName("Le serveur refuse la demande du client : les articles proposes disparaissent")
    void refusParLeServeur() {
        when(repository.ouvertes()).thenReturn(List.of(commande));
        commande.setTable(table());
        service.commandeClient(CommandeService.PlaceClient.de(commande.getTable()), List.of(new RestaurationDto.AjoutLigne(2L, new BigDecimal("5"), null)), true);

        service.refuserDemandes(10L, principal(Role.SERVEUR));

        assertThat(commande.getLignes()).isEmpty();
    }

    // ----------------------------------------------------------- outils

    private static TableRestaurant table() {
        TableRestaurant t = new TableRestaurant();
        t.setId(3L);
        t.setNom("T3");
        return t;
    }

    private void ajouter(Long articleId, String quantite) {
        service.ajouter(10L, new RestaurationDto.AjoutLigne(articleId, new BigDecimal(quantite), null));
    }

    private Commande numeroter(Commande c) {
        c.getLignes().stream().filter(l -> l.getId() == null).forEach(l -> l.setId(identifiants.incrementAndGet()));
        return c;
    }

    private static RestaurationDto.Encaissement encaissement(List<RestaurationDto.LignePaiement> lignes) {
        return new RestaurationDto.Encaissement(lignes, null, ModePaiementPdv.ESPECES, null, null, null, null, null);
    }

    private static Article article(Long id, String nom, String prix, PostePreparation poste, String stock) {
        Categorie categorie = new Categorie();
        categorie.setNom(poste.name());
        categorie.setPoste(poste);
        Article a = new Article();
        a.setId(id);
        a.setNom(nom);
        a.setPrixVente(new BigDecimal(prix));
        a.setCategorie(categorie);
        a.setSuiviStock(stock != null);
        a.setStockActuel(stock == null ? BigDecimal.ZERO : new BigDecimal(stock));
        return a;
    }

    /** La salle a servi tout ce qui est parti en preparation. */
    private void toutServir() {
        commande.getLignes().stream().filter(l -> l.getStatut().facturable())
                .forEach(l -> l.setStatut(LigneCommande.Statut.SERVIE));
    }

    @Test
    @DisplayName("L'envoi par la caisse cree les bons d'impression ; l'envoi direct d'un code QR n'imprime rien")
    void impressionSeulementParLaCaisse() {
        ajouter(1L, "2");
        service.envoyer(10L, caissier());
        org.mockito.Mockito.verify(impression).bonsEnvoi(org.mockito.ArgumentMatchers.eq(commande),
                org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.eq(1),
                org.mockito.ArgumentMatchers.anyString());

        org.mockito.Mockito.clearInvocations(impression);
        when(repository.ouvertes()).thenReturn(List.of());
        service.commandeClient(CommandeService.PlaceClient.de(table()), List.of(new RestaurationDto.AjoutLigne(2L, BigDecimal.ONE, null)), false);
        org.mockito.Mockito.verify(impression, org.mockito.Mockito.never()).bonsEnvoi(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyList(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("Une categorie imprimee sans ecran est prete des l'envoi")
    void imprimeeSansEcranPrete() {
        poulet.getCategorie().setId(99L);
        when(impression.categoriesImprimeesSansEcran()).thenReturn(java.util.Set.of(99L));
        ajouter(1L, "1");
        service.envoyer(10L, caissier());
        assertThat(commande.getLignes().get(0).getStatut()).isEqualTo(LigneCommande.Statut.PRETE);
    }

    private final tg.parcauto.api.hotel.NoteDeChambre noteDeChambre = mock(tg.parcauto.api.hotel.NoteDeChambre.class);

    @Test
    @DisplayName("Code QR d'une chambre : commande au nom du sejour, invisible du client suivant, refusee apres le depart")
    void commandeDepuisLaChambre() {
        var sejour = new tg.parcauto.api.hotel.NoteDeChambre.SejourOuvert(5L, "12", "Ama Koffi", java.time.LocalDate.now());
        var suivant = new tg.parcauto.api.hotel.NoteDeChambre.SejourOuvert(6L, "12", "Yao", java.time.LocalDate.now());
        var place = CommandeService.PlaceClient.de(sejour);
        var demande = List.of(new RestaurationDto.AjoutLigne(2L, BigDecimal.ONE, null));
        when(repository.ouvertes()).thenReturn(List.of());
        when(noteDeChambre.verrouillerSejour(5L)).thenReturn(true);

        Commande c = service.commandeClient(place, demande, true);

        assertThat(c.repere()).isEqualTo("Ch. 12 - Ama Koffi");
        assertThat(place.porte(c)).isTrue();
        assertThat(CommandeService.PlaceClient.de(suivant).porte(c)).isFalse();

        when(noteDeChambre.verrouillerSejour(5L)).thenReturn(false);
        assertThatThrownBy(() -> service.commandeClient(place, demande, true)).hasMessageContaining("termine");
    }

    private static UtilisateurPrincipal caissier() {
        return principal(Role.CAISSIER);
    }

    private static UtilisateurPrincipal principal(Role role) {
        Utilisateur u = new Utilisateur();
        u.setId(7L);
        u.setEmail(role.name().toLowerCase() + "@test.tg");
        u.setNom(role.getLibelle());
        u.setMotDePasse("x");
        u.setRoles(EnumSet.of(role));
        u.setActif(true);
        u.setEntrepriseId(1L);
        return new UtilisateurPrincipal(u, "Maquis Test", true);
    }
}
