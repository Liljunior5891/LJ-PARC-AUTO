package tg.parcauto.api.pointdevente.vente;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.pointdevente.caisse.SessionCaisse;
import tg.parcauto.api.pointdevente.caisse.SessionTravailService;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.catalogue.ArticleRepository;
import tg.parcauto.api.pointdevente.lieu.LieuStockService;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;
import tg.parcauto.api.pointdevente.stock.LotService;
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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Chemin d'argent de la caisse : total, plafond de remise du caissier, sortie
 * de stock et annulation. Le stock est le vrai service, sur un article en memoire.
 */
class VenteServiceTest {

    private VenteService service;
    private VenteRepository ventes;
    private Article article;

    @BeforeEach
    void preparer() {
        ventes = mock(VenteRepository.class);
        when(ventes.save(any())).thenAnswer(i -> i.getArgument(0));

        MouvementStockRepository mouvements = mock(MouvementStockRepository.class);
        when(mouvements.save(any())).thenAnswer(i -> i.getArgument(0));
        LotService lots = mock(LotService.class);
        LieuStockService lieux = mock(LieuStockService.class);
        StockService stock = new StockService(mock(ArticleRepository.class), mouvements, lieux, lots);
        org.springframework.test.util.ReflectionTestUtils.setField(stock, "em", mock(jakarta.persistence.EntityManager.class));

        SessionTravailService sessions = mock(SessionTravailService.class);
        when(sessions.exiger(any(), any())).thenReturn(new SessionCaisse());
        NumerotationService numeros = mock(NumerotationService.class);
        when(numeros.prochainNumero(anyString())).thenReturn("COM-2026-0001");
        ReglagePdvService reglages = mock(ReglagePdvService.class);
        // Un caissier accorde au plus 10 % de remise.
        when(reglages.lire()).thenReturn(new ReglagePdvService.Reglages(false, false, BigDecimal.ZERO, false, 0,
                new BigDecimal("10"), false));

        @SuppressWarnings("unchecked")
        ObjectProvider<PrixCommandesEnLigne> prix = mock(ObjectProvider.class);
        service = new VenteService(ventes, sessions, mock(ArticleRepository.class), stock, lots, numeros,
                mock(ApplicationEventPublisher.class),
                mock(tg.parcauto.api.pointdevente.catalogue.ConditionnementRepository.class),
                mock(tg.parcauto.api.pointdevente.materiaux.ReglageMateriauxService.class),
                mock(tg.parcauto.api.pointdevente.materiaux.CompteClientService.class),
                mock(tg.parcauto.api.pointdevente.materiaux.ReglementClientRepository.class),
                mock(tg.parcauto.api.pointdevente.materiaux.SoldeResteRepository.class),
                mock(tg.parcauto.api.pointdevente.materiaux.RetourClientRepository.class),
                lieux,
                mock(tg.parcauto.api.pointdevente.caisse.PerimetreCaisse.class),
                mock(tg.parcauto.api.pointdevente.impression.ImpressionService.class),
                prix, reglages,
                mock(tg.parcauto.api.pointdevente.materiaux.DepotClientService.class),
                mock(tg.parcauto.api.pointdevente.recette.RecettePlatService.class),
                mock(tg.parcauto.api.hotel.NoteDeChambre.class));

        article = new Article();
        article.setId(1L);
        article.setNom("Savon");
        article.setPrixVente(new BigDecimal("1000"));
        article.setStockActuel(new BigDecimal("10"));
    }

    @Test
    @DisplayName("Un caissier ne depasse pas le plafond de remise ; le stock ne bouge pas")
    void remiseAuDelaDuPlafondRefuseeAuCaissier() {
        // 2 x 1000 = 2000, remise de 400 : 20 % pour un plafond de 10 %.
        assertThatThrownBy(() -> vendre(principal(Role.CAISSIER), "400"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("au plus 10 %");
        assertThat(article.getStockActuel()).isEqualByComparingTo("10");
    }

    @Test
    @DisplayName("Remise sur un seul produit : les autres gardent leur prix, et le plafond vaut aussi par produit")
    void remiseSurUnSeulProduit() {
        Article riz = new Article();
        riz.setId(2L);
        riz.setNom("Riz");
        riz.setPrixVente(new BigDecimal("10000"));
        riz.setStockActuel(new BigDecimal("10"));

        Vente vente = vendreAvecRiz(riz, "200");
        assertThat(vente.getLignes().get(0).getTotal()).isEqualByComparingTo("1800");
        assertThat(vente.getLignes().get(1).getTotal()).isEqualByComparingTo("10000");
        assertThat(vente.getTotal()).isEqualByComparingTo("11800");

        // 400 F sur 12 000 F de ticket font 3,3 %, mais 20 % du savon.
        assertThatThrownBy(() -> vendreAvecRiz(riz, "400"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Remise sur Savon de 20 %");
    }

    @Test
    @DisplayName("Un produit reparti entre deux lieux compte une seule fois pour le plafond")
    void remiseProduitReparti() {
        LigneVente a = service.ligne(article, null, BigDecimal.ONE, new BigDecimal("101"), null);
        LigneVente b = service.ligne(article, null, BigDecimal.ONE, new BigDecimal("99"), null);
        assertThat(service.encaisserLignes(List.of(a, b), especes("2000"), null, principal(Role.CAISSIER), null).getTotal())
                .isEqualByComparingTo("1800");
    }

    @Test
    @DisplayName("Deux articles du meme nom ont chacun leur plafond ; le devis approuve par un gerant n'en a pas")
    void remiseMemeNomEtDevisApprouve() {
        Article autre = new Article();
        autre.setId(3L);
        autre.setNom("Savon");
        autre.setPrixVente(new BigDecimal("20000"));
        autre.setStockActuel(new BigDecimal("10"));
        assertThatThrownBy(() -> vendreAvecRiz(autre, "1000"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("Remise sur Savon de 50 %");

        LigneVente savon = service.ligne(article, null, BigDecimal.ONE, new BigDecimal("500"), null);
        assertThat(service.encaisserLignes(List.of(savon), especes("500"), null, principal(Role.CAISSIER), 9L, true).getTotal())
                .isEqualByComparingTo("500");
    }

    private Vente vendreAvecRiz(Article riz, String remiseSavon) {
        LigneVente savon = service.ligne(article, null, new BigDecimal("2"), new BigDecimal(remiseSavon), null);
        LigneVente autre = service.ligne(riz, null, BigDecimal.ONE, BigDecimal.ZERO, null);
        return service.encaisserLignes(List.of(savon, autre), especes("12000"), null, principal(Role.CAISSIER), null);
    }

    private static VenteDto.Reglement especes(String recu) {
        return new VenteDto.Reglement(BigDecimal.ZERO, ModePaiementPdv.ESPECES, new BigDecimal(recu), null, null, null);
    }

    @Test
    @DisplayName("Le gerant n'est pas plafonne : total, monnaie et stock sont justes")
    void venteDuGerant() {
        Vente vente = vendre(principal(Role.GERANT), "400");

        assertThat(vente.getTotalBrut()).isEqualByComparingTo("2000");
        assertThat(vente.getTotal()).isEqualByComparingTo("1600");
        assertThat(vente.getMonnaieRendue()).isEqualByComparingTo("400");
        assertThat(article.getStockActuel()).isEqualByComparingTo("8");
    }

    @Test
    @DisplayName("L'annulation remet en stock ce qui etait sorti")
    void annulationRemetLeStock() {
        Vente vente = vendre(principal(Role.GERANT), "0");
        assertThat(article.getStockActuel()).isEqualByComparingTo("8");
        when(ventes.detail(any())).thenReturn(Optional.of(vente));

        service.annuler(1L, "Erreur de saisie", principal(Role.GERANT));

        assertThat(vente.getStatut()).isEqualTo(Vente.Statut.ANNULEE);
        assertThat(article.getStockActuel()).isEqualByComparingTo("10");
    }

    private Vente vendre(UtilisateurPrincipal vendeur, String remiseTicket) {
        LigneVente ligne = service.ligne(article, null, new BigDecimal("2"), BigDecimal.ZERO, null);
        VenteDto.Reglement reglement = new VenteDto.Reglement(new BigDecimal(remiseTicket), ModePaiementPdv.ESPECES,
                new BigDecimal("2000"), null, null, null);
        return service.encaisserLignes(List.of(ligne), reglement, null, vendeur, null);
    }

    private static UtilisateurPrincipal principal(Role role) {
        Utilisateur u = new Utilisateur();
        u.setId(7L);
        u.setEmail(role.name().toLowerCase() + "@test.tg");
        u.setNom(role.name().toLowerCase());
        u.setMotDePasse("x");
        u.setRoles(EnumSet.of(role));
        u.setActif(true);
        u.setEntrepriseId(1L);
        return new UtilisateurPrincipal(u, "Boutique Test", true);
    }

    @Test
    @DisplayName("Le montant d'une ligne est au franc, une quantite trop fine est refusee")
    void montantAuFranc() {
        article.setPrixVente(new BigDecimal("1750"));
        article.setPrixAchat(new BigDecimal("1200.123456"));
        LigneVente ligne = service.ligne(article, null, new BigDecimal("0.333"), null, null);
        assertThat(ligne.getTotal()).isEqualByComparingTo("583");
        assertThat(ligne.getPrixAchat()).isEqualByComparingTo("1200.123456");
        // Bruit de calcul du navigateur accepte, vraie quatrieme decimale refusee.
        assertThat(service.ligne(article, null, new BigDecimal("0.30000000000000004"), null, null).getQuantite())
                .isEqualByComparingTo("0.3");
        assertThatThrownBy(() -> service.ligne(article, null, new BigDecimal("0.3333"), null, null))
                .isInstanceOf(BusinessException.class).hasMessageContaining("3 au plus");
    }

    @Test
    @DisplayName("Un produit retire dans deux lieux coute le meme prix qu'en un seul")
    void partsAccordees() {
        article.setPrixVente(new BigDecimal("1001"));
        List<LigneVente> parts = List.of(service.ligne(article, null, new BigDecimal("0.5"), null, null),
                service.ligne(article, null, new BigDecimal("0.5"), new BigDecimal("100"), null));
        VenteService.accorderParts(parts);
        assertThat(parts.get(0).getTotal()).isEqualByComparingTo("501");
        assertThat(parts.get(1).getTotal()).isEqualByComparingTo("400");
    }
}
