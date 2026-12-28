package tg.parcauto.api.pointdevente.approvisionnement;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.catalogue.ArticleRepository;
import tg.parcauto.api.pointdevente.stock.MouvementStockRepository;
import tg.parcauto.api.pointdevente.stock.StockService;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.Utilisateur;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CommandeFournisseurServiceTest {

    private CommandeFournisseurService service;
    private CommandeFournisseurRepository repository;
    private Article biere;
    private Article coca;

    @BeforeEach
    void preparer() {
        repository = mock(CommandeFournisseurRepository.class);
        ArticleRepository articles = mock(ArticleRepository.class);
        MouvementStockRepository mouvements = mock(MouvementStockRepository.class);
        when(mouvements.save(any())).thenAnswer(i -> i.getArgument(0));
        biere = article(1L, "Biere", "10", "500");
        coca = article(2L, "Coca", "4", "300");
        when(articles.findById(1L)).thenReturn(Optional.of(biere));
        when(articles.findById(2L)).thenReturn(Optional.of(coca));
        when(repository.saveAndFlush(any())).thenAnswer(i -> {
            CommandeFournisseur c = i.getArgument(0);
            c.setId(50L);
            long n = 100;
            for (LigneCommandeFournisseur l : c.getLignes()) {
                l.setId(n++);
            }
            when(repository.detail(50L)).thenReturn(Optional.of(c));
            return c;
        });
        tg.parcauto.api.pointdevente.fournisseur.FournisseurRepository fiches =
                mock(tg.parcauto.api.pointdevente.fournisseur.FournisseurRepository.class);
        when(fiches.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        var paiements = mock(tg.parcauto.api.pointdevente.fournisseur.ReglementFournisseurRepository.class);
        var caisse = mock(tg.parcauto.api.pointdevente.caisse.CaisseService.class);
        var coffre = mock(tg.parcauto.api.pointdevente.tresorerie.CoffreService.class);
        var numeros = mock(NumerotationService.class);
        var dettes = new tg.parcauto.api.pointdevente.fournisseur.DetteFournisseurService(paiements, repository);
        var avances = new tg.parcauto.api.pointdevente.fournisseur.AvanceFournisseurService(fiches, paiements, repository, caisse, numeros, coffre,
                mock(tg.parcauto.api.pointdevente.reglage.ReglagePdvService.class),
                mock(tg.parcauto.api.pointdevente.fournisseur.AvanceFournisseurRepository.class));
        var fournisseurs = new tg.parcauto.api.pointdevente.fournisseur.FournisseurService(fiches, repository, numeros, avances, dettes);
        var reglements = new tg.parcauto.api.pointdevente.fournisseur.ReglementFournisseurService(fiches, paiements, repository, caisse, numeros, coffre,
                avances, dettes, fournisseurs);
        service = new CommandeFournisseurService(repository, articles,
                new StockService(articles, mouvements, org.mockito.Mockito.mock(tg.parcauto.api.pointdevente.lieu.LieuStockService.class), org.mockito.Mockito.mock(tg.parcauto.api.pointdevente.stock.LotService.class)), org.mockito.Mockito.mock(tg.parcauto.api.pointdevente.lieu.LieuStockService.class), mock(NumerotationService.class),
                dettes, avances, fournisseurs, reglements);
    }

    @Test
    @DisplayName("La commande ne touche pas au stock ; la reception y fait entrer les quantites recues")
    void receptionAlimenteLeStock() {
        service.creer(new CommandeFournisseurService.Requete(null, "Brasserie BB Lome", null, null, null, List.of(
                new CommandeFournisseurService.LigneRequete(1L, new BigDecimal("24"), new BigDecimal("520")),
                new CommandeFournisseurService.LigneRequete(2L, new BigDecimal("12"), null))));
        assertThat(biere.getStockActuel()).isEqualByComparingTo("10");

        // Seulement 20 bieres livrees sur 24 ; les coca arrivent en totalite au cout habituel.
        CommandeFournisseurService.Detail recue = service.receptionner(50L, new CommandeFournisseurService.Reception(
                List.of(new CommandeFournisseurService.LigneReception(100L, new BigDecimal("20"), null))), gerant());

        // Il manque 4 bieres : la commande reste partiellement recue.
        assertThat(recue.resume().statut()).isEqualTo(CommandeFournisseur.Statut.PARTIELLE);
        assertThat(biere.getStockActuel()).isEqualByComparingTo("30");
        assertThat(coca.getStockActuel()).isEqualByComparingTo("16");
        assertThat(biere.getPrixAchat()).isEqualByComparingTo("520");
        assertThat(recue.lignes().get(0).quantiteRecue()).isEqualByComparingTo("20");
        // La valeur recue devient la dette envers le fournisseur : 20 x 520 + 12 x 300.
        assertThat(recue.resume().montantRecu()).isEqualByComparingTo("14000");
        assertThat(recue.paiement().reste()).isEqualByComparingTo("14000");
        assertThat(recue.resume().echeance()).isNotNull();
    }

    @Test
    @DisplayName("188 barres pour 360 000 F : le cout unitaire garde ses decimales en base, le total et la dette tombent juste")
    void coutUnitaireAvecDecimales() throws Exception {
        for (Class<?> c : List.of(LigneCommandeFournisseur.class, tg.parcauto.api.pointdevente.stock.MouvementStock.class,
                tg.parcauto.api.pointdevente.stock.LotStock.class, tg.parcauto.api.pointdevente.stock.SortieLot.class)) {
            assertThat(c.getDeclaredField("coutUnitaire").getAnnotation(jakarta.persistence.Column.class).scale()).isEqualTo(6);
        }
        assertThat(Article.class.getDeclaredField("prixAchat").getAnnotation(jakarta.persistence.Column.class).scale()).isEqualTo(6);

        CommandeFournisseurService.Detail creee = service.creer(new CommandeFournisseurService.Requete(null, "Grossiste", null, null, null,
                List.of(new CommandeFournisseurService.LigneRequete(1L, new BigDecimal("188"), new BigDecimal("1914.8936")))));
        assertThat(creee.resume().total()).isEqualByComparingTo("360000");
        assertThat(service.receptionner(50L, null, gerant()).resume().montantRecu()).isEqualByComparingTo("360000");
    }

    @Test
    @DisplayName("30 000 vis pour 100 000 F : le total saisi fait foi, meme recu en trois fois")
    void totalSaisi() {
        CommandeFournisseurService.Detail creee = service.creer(new CommandeFournisseurService.Requete(null, "Grossiste", null, null, null,
                List.of(new CommandeFournisseurService.LigneRequete(1L, new BigDecimal("30000"), null, new BigDecimal("100000")))));
        assertThat(creee.resume().total()).isEqualByComparingTo("100000");
        assertThat(creee.lignes().get(0).coutUnitaire()).isEqualByComparingTo("3.333333");

        // L'ecran de reception renvoie le cout de la commande : le total reste tenu.
        for (String q : List.of("7000", "11000")) {
            service.receptionner(50L, new CommandeFournisseurService.Reception(List.of(new CommandeFournisseurService.LigneReception(
                    100L, new BigDecimal(q), new BigDecimal("3.333333")))), gerant());
        }
        assertThat(service.receptionner(50L, null, gerant()).resume().montantRecu()).isEqualByComparingTo("100000");
    }

    @Test
    @DisplayName("Un autre cout a la livraison remplace le total saisi")
    void totalSaisiAutreCout() {
        service.creer(new CommandeFournisseurService.Requete(null, "Grossiste", null, null, null,
                List.of(new CommandeFournisseurService.LigneRequete(1L, new BigDecimal("10"), null, new BigDecimal("1000")))));
        assertThat(service.receptionner(50L, new CommandeFournisseurService.Reception(List.of(new CommandeFournisseurService.LigneReception(
                100L, new BigDecimal("10"), new BigDecimal("120")))), gerant()).resume().montantRecu()).isEqualByComparingTo("1200");
    }

    @Test
    @DisplayName("Le reste arrive plus tard : la seconde reception complete la commande et ajoute sa valeur a la dette")
    void receptionEnDeuxFois() {
        service.creer(new CommandeFournisseurService.Requete(null, "Brasserie", null, null, null, List.of(
                new CommandeFournisseurService.LigneRequete(1L, new BigDecimal("24"), new BigDecimal("520")))));
        service.receptionner(50L, new CommandeFournisseurService.Reception(
                List.of(new CommandeFournisseurService.LigneReception(100L, new BigDecimal("20"), null))), gerant());

        // Sans saisie, la ligne recoit son reste : 4 bieres.
        CommandeFournisseurService.Detail complete = service.receptionner(50L, null, gerant());

        assertThat(complete.resume().statut()).isEqualTo(CommandeFournisseur.Statut.RECUE);
        assertThat(complete.receptions()).isEqualTo(2);
        // Chaque arrivee est notee a part, avec sa valeur : les achats se comptent au mois de chacune.
        CommandeFournisseur commande = repository.detail(50L).orElseThrow();
        assertThat(commande.getArrivees()).hasSize(2);
        assertThat(commande.getArrivees().stream().map(ReceptionCommande::getValeur).reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo("12480");
        assertThat(biere.getStockActuel()).isEqualByComparingTo("34");
        assertThat(complete.resume().montantRecu()).isEqualByComparingTo("12480");
    }

    @Test
    @DisplayName("Soldee, une commande incomplete n'attend plus rien : sa dette reste celle de la marchandise recue")
    void soldeCommandeIncomplete() {
        service.creer(new CommandeFournisseurService.Requete(null, "Brasserie", null, null, null, List.of(
                new CommandeFournisseurService.LigneRequete(1L, new BigDecimal("24"), new BigDecimal("520")))));
        assertThatThrownBy(() -> service.solder(50L, "Rupture", gerant()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("annulez");
        service.receptionner(50L, new CommandeFournisseurService.Reception(
                List.of(new CommandeFournisseurService.LigneReception(100L, new BigDecimal("20"), null))), gerant());

        CommandeFournisseurService.Detail soldee = service.solder(50L, "Rupture chez le fournisseur", gerant());

        assertThat(soldee.resume().statut()).isEqualTo(CommandeFournisseur.Statut.RECUE);
        assertThat(soldee.soldeeLe()).isNotNull();
        assertThat(soldee.resume().montantRecu()).isEqualByComparingTo("10400");
        assertThatThrownBy(() -> service.receptionner(50L, null, gerant())).isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("Une commande receptionnee n'est plus modifiable ni receptionnable")
    void commandeFigee() {
        service.creer(new CommandeFournisseurService.Requete(null, "Brasserie", null, null, null,
                List.of(new CommandeFournisseurService.LigneRequete(1L, BigDecimal.ONE, null))));
        service.receptionner(50L, null, gerant());

        assertThatThrownBy(() -> service.receptionner(50L, null, gerant()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("deja entierement receptionnee");
    }

    @Test
    @DisplayName("Un meme produit ne figure qu'une fois sur la commande")
    void doublonRefuse() {
        assertThatThrownBy(() -> service.creer(new CommandeFournisseurService.Requete(null, "X", null, null, null, List.of(
                new CommandeFournisseurService.LigneRequete(1L, BigDecimal.ONE, null),
                new CommandeFournisseurService.LigneRequete(1L, BigDecimal.TEN, null)))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("deux fois");
    }

    private static Article article(Long id, String nom, String stock, String cout) {
        Article a = new Article();
        a.setId(id);
        a.setNom(nom);
        a.setSuiviStock(true);
        a.setStockActuel(new BigDecimal(stock));
        a.setPrixAchat(new BigDecimal(cout));
        return a;
    }

    private static UtilisateurPrincipal gerant() {
        Utilisateur u = new Utilisateur();
        u.setId(9L);
        u.setEmail("g@test.tg");
        u.setNom("Gerant");
        u.setMotDePasse("x");
        u.setRoles(EnumSet.of(Role.GERANT));
        u.setActif(true);
        u.setEntrepriseId(1L);
        return new UtilisateurPrincipal(u, "Test", true);
    }
}
