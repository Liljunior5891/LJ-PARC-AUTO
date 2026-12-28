package tg.parcauto.api.pointdevente.depense;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.parc.document.StockageFichierService;
import tg.parcauto.api.pointdevente.caisse.Caisse;
import tg.parcauto.api.pointdevente.caisse.CaisseService;
import tg.parcauto.api.pointdevente.caisse.MouvementCaisse;
import tg.parcauto.api.pointdevente.caisse.SessionCaisse;
import tg.parcauto.api.pointdevente.fournisseur.FournisseurRepository;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.Utilisateur;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DepensePdvServiceTest {

    private DepensePdvService depenses;
    private ValidationDepensePdvService validations;
    private JustificatifDepensePdvService justificatifs;
    private DepenseRecurrentePdvService depensesRecurrentes;
    private DepensePdvRepository repository;
    private DepenseRecurrenteRepository recurrentes;
    private CaisseService caisse;
    private CategorieDepensePdv loyer;
    private tg.parcauto.api.pointdevente.reglage.ReglagePdvService reglages;
    private tg.parcauto.api.pointdevente.reserve.FondsReserveService fonds;

    @BeforeEach
    void preparer() {
        repository = mock(DepensePdvRepository.class);
        CategorieDepensePdvRepository categories = mock(CategorieDepensePdvRepository.class);
        recurrentes = mock(DepenseRecurrenteRepository.class);
        caisse = mock(CaisseService.class);
        NumerotationService numerotation = mock(NumerotationService.class);
        when(numerotation.prochainNumero("DEP")).thenReturn("DEP-2026-0001");
        loyer = new CategorieDepensePdv();
        loyer.setId(4L);
        loyer.setNom("Loyer");
        when(categories.findById(4L)).thenReturn(Optional.of(loyer));
        when(repository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        reglages = mock(tg.parcauto.api.pointdevente.reglage.ReglagePdvService.class);
        fonds = mock(tg.parcauto.api.pointdevente.reserve.FondsReserveService.class);
        CategorieDepensePdvService categoriesDepense = new CategorieDepensePdvService(repository, categories, recurrentes);
        depenses = new DepensePdvService(repository, recurrentes, mock(FournisseurRepository.class), caisse, numerotation,
                mock(tg.parcauto.api.pointdevente.tresorerie.TresorerieService.class),
                new tg.parcauto.api.pointdevente.caisse.CircuitDepensesCaisse(reglages,
                        mock(tg.parcauto.api.pointdevente.caisse.SessionCaisseRepository.class)), fonds, categoriesDepense);
        validations = new ValidationDepensePdvService(repository, caisse, fonds, depenses);
        justificatifs = new JustificatifDepensePdvService(mock(StockageFichierService.class), depenses);
        depensesRecurrentes = new DepenseRecurrentePdvService(repository, recurrentes, categoriesDepense);
    }

    @Test
    @DisplayName("Fonds de reserve : la depense du gerant attend l'administrateur, celle de l'administrateur passe ; jamais au-dela du disponible")
    void depenseParLeFondsDeReserve() {
        DepensePdvService.Reponse g = depenses.creer(new DepensePdvService.Requete(4L, "Toiture", null,
                null, new BigDecimal("80000"), null, ModeSortie.RESERVE, null, null, null, null, null), gerant());
        assertThat(g.statut()).isEqualTo(DepensePdv.Statut.ATTENTE_ADMIN);
        assertThat(g.viseePar()).isEqualTo("Gerant");
        verify(fonds).exigerDisponible(new BigDecimal("80000.00"), null);

        DepensePdvService.Reponse a = depenses.creer(new DepensePdvService.Requete(4L, "Toiture", null,
                null, new BigDecimal("50000"), null, ModeSortie.RESERVE, null, null, null, null, null), admin());
        assertThat(a.statut()).isEqualTo(DepensePdv.Statut.VALIDE);
        verify(caisse, org.mockito.Mockito.never()).sortie(any(), any(), anyString(), any());

        DepensePdv enregistree = new DepensePdv();
        enregistree.setNumero("DEP-2026-0001");
        enregistree.setCategorie(loyer);
        enregistree.setLibelle("Toiture");
        enregistree.setMontant(new BigDecimal("80000.00"));
        enregistree.setMode(ModeSortie.RESERVE);
        enregistree.setDateDepense(LocalDate.now(ZoneId.of("Africa/Lome")));
        enregistree.setAuteurNom("Gerant");
        enregistree.setStatut(DepensePdv.Statut.ATTENTE_ADMIN);
        enregistree.setViseePar("Gerant");
        when(repository.findById(1L)).thenReturn(Optional.of(enregistree));

        org.mockito.Mockito.doThrow(new BusinessException("Le fonds de reserve ne dispose que de 10 000 F"))
                .when(fonds).exigerDisponible(new BigDecimal("80000.00"), new BigDecimal("80000.00"));
        assertThatThrownBy(() -> validations.valider(1L, admin())).isInstanceOf(BusinessException.class);
        assertThat(enregistree.getStatut()).isEqualTo(DepensePdv.Statut.ATTENTE_ADMIN);

        org.mockito.Mockito.doNothing().when(fonds).exigerDisponible(any(), any());
        // Changee depuis son affichage : l'approbation est refusee.
        enregistree.setVersion(3);
        assertThatThrownBy(() -> validations.valider(1L, admin(), 2)).isInstanceOf(BusinessException.class);
        assertThat(validations.valider(1L, admin(), 3).statut()).isEqualTo(DepensePdv.Statut.VALIDE);
        assertThat(enregistree.getMouvementCaisse()).isNull();

        // Sortie du fonds : le gerant ne peut ni l'annuler, ni la modifier, ni changer son justificatif.
        assertThatThrownBy(() -> depenses.annuler(1L, "erreur", gerant()))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        assertThatThrownBy(() -> depenses.modifier(1L, new DepensePdvService.Modification(4L, "Autre", null, null,
                           null, null, null), gerant())).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        assertThatThrownBy(() -> justificatifs.retirerJustificatif(1L, gerant()))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        assertThat(depenses.annuler(1L, "erreur", admin()).statut()).isEqualTo(DepensePdv.Statut.ANNULEE);
    }

    @Test
    @DisplayName("Une depense payee par le fonds est datee du jour, meme saisie a une date passee")
    void depenseDuFondsDateeDuJour() {
        LocalDate hier = LocalDate.now(ZoneId.of("Africa/Lome")).minusDays(10);
        DepensePdvService.Reponse a = depenses.creer(new DepensePdvService.Requete(4L, "Toiture", null,
                null, new BigDecimal("50000"), hier, ModeSortie.RESERVE, null, null, null, null, null), admin());
        assertThat(a.dateDepense()).isEqualTo(LocalDate.now(ZoneId.of("Africa/Lome")));
    }

    @Test
    @DisplayName("Un gerant n'a pas plus de 3 demandes au fonds de reserve en attente ; l'administrateur n'est pas limite")
    void demandesAuFondsLimitees() {
        when(repository.countByModeAndStatutInAndAuteurNom(eq(ModeSortie.RESERVE), any(), eq("Gerant"))).thenReturn(3L);
        assertThatThrownBy(() -> depenses.creer(new DepensePdvService.Requete(4L, "Toiture", null, null,
                           new BigDecimal("1000"), null, ModeSortie.RESERVE, null, null, null, null, null), gerant()))
                           .isInstanceOf(BusinessException.class).hasMessageContaining("3 depenses");
        when(repository.countByModeAndStatutInAndAuteurNom(eq(ModeSortie.RESERVE), any(), any())).thenReturn(10L);
        assertThat(depenses.creer(new DepensePdvService.Requete(4L, "Toiture", null, null,
                   new BigDecimal("1000"), null, ModeSortie.RESERVE, null, null, null, null, null), admin()).statut())
                   .isEqualTo(DepensePdv.Statut.VALIDE);
    }

    @Test
    @DisplayName("Avec la validation, la depense de caisse du gerant attend l'administrateur sans rien sortir ; approuvee, elle sort")
    void depenseDeCaisseValideeParLAdministrateur() {
        when(reglages.validationDepensesCaisse()).thenReturn(true);
        SessionCaisse session = new SessionCaisse();
        session.setNumero("CAI-2026-0002");
        Caisse comptoir = new Caisse();
        comptoir.setNom("Comptoir");
        session.setCaisse(comptoir);
        when(caisse.controlerSortie(eq(5L), any(), any())).thenReturn(session);

        DepensePdvService.Reponse d = depenses.creer(new DepensePdvService.Requete(4L, "Loyer de novembre", null,
                null, new BigDecimal("150000"), null, ModeSortie.CAISSE, 5L, null, null, null, null), gerant());

        assertThat(d.statut()).isEqualTo(DepensePdv.Statut.ATTENTE_ADMIN);
        assertThat(d.viseePar()).isEqualTo("Gerant");
        verify(caisse, org.mockito.Mockito.never()).sortie(any(), any(), anyString(), any());

        DepensePdv enregistree = new DepensePdv();
        enregistree.setNumero("DEP-2026-0001");
        enregistree.setCategorie(loyer);
        enregistree.setLibelle("Loyer de novembre");
        enregistree.setMontant(new BigDecimal("150000.00"));
        enregistree.setMode(ModeSortie.CAISSE);
        enregistree.setDateDepense(LocalDate.now(ZoneId.of("Africa/Lome")));
        enregistree.setSession(session);
        enregistree.setAuteurNom("Gerant");
        enregistree.setStatut(DepensePdv.Statut.ATTENTE_ADMIN);
        enregistree.setViseePar("Gerant");
        when(repository.findById(1L)).thenReturn(Optional.of(enregistree));

        assertThatThrownBy(() -> validations.valider(1L, gerant())).isInstanceOf(BusinessException.class);

        MouvementCaisse sortie = new MouvementCaisse();
        sortie.setSession(session);
        when(caisse.sortieApprouvee(eq(session), eq(new BigDecimal("150000.00")), anyString(), any())).thenReturn(sortie);
        DepensePdvService.Reponse validee = validations.valider(1L, admin());

        assertThat(validee.statut()).isEqualTo(DepensePdv.Statut.VALIDE);
        assertThat(validee.approuveePar()).isEqualTo("Admin");
        assertThat(enregistree.getMouvementCaisse()).isSameAs(sortie);
    }

    private static UtilisateurPrincipal admin() {
        Utilisateur u = new Utilisateur();
        u.setId(1L);
        u.setEmail("a@test.tg");
        u.setNom("Admin");
        u.setMotDePasse("x");
        u.setRoles(EnumSet.of(Role.ADMIN));
        u.setActif(true);
        u.setEntrepriseId(1L);
        return new UtilisateurPrincipal(u, "Test", true);
    }

    @Test
    @DisplayName("Payee depuis la caisse, la depense cree une sortie d'especes dans la session choisie")
    void depenseDepuisLaCaisse() {
        SessionCaisse session = new SessionCaisse();
        session.setNumero("CAI-2026-0002");
        Caisse comptoir = new Caisse();
        comptoir.setNom("Comptoir");
        session.setCaisse(comptoir);
        MouvementCaisse sortie = new MouvementCaisse();
        sortie.setSession(session);
        when(caisse.sortie(eq(5L), any(), anyString(), any())).thenReturn(sortie);

        DepensePdvService.Reponse d = depenses.creer(new DepensePdvService.Requete(4L, "Loyer de novembre", "M. Kodjo",
                null, new BigDecimal("150000"), null, ModeSortie.CAISSE, 5L, null, null, null, null), gerant());

        verify(caisse).sortie(eq(5L), eq(new BigDecimal("150000.00")), anyString(), any());
        assertThat(d.sessionNumero()).isEqualTo("CAI-2026-0002");
        assertThat(d.caisseNom()).isEqualTo("Comptoir");
        assertThat(d.statut()).isEqualTo(DepensePdv.Statut.VALIDE);
    }

    @Test
    @DisplayName("Le mode caisse exige une session ouverte")
    void caisseSansSession() {
        assertThatThrownBy(() -> depenses.creer(new DepensePdvService.Requete(4L, "Loyer", null, null, BigDecimal.TEN,
                           null, ModeSortie.CAISSE, null, null, null, null, null), gerant()))
                           .isInstanceOf(BusinessException.class)
                           .hasMessageContaining("caisse");
    }

    @Test
    @DisplayName("Chaque mois non paye d'une depense recurrente est propose, les mois payes non")
    void moisAPayer() {
        YearMonth courant = YearMonth.now(ZoneId.of("Africa/Lome"));
        DepenseRecurrente modele = new DepenseRecurrente();
        modele.setId(11L);
        modele.setLibelle("Loyer boutique");
        modele.setCategorie(loyer);
        modele.setMontant(new BigDecimal("150000"));
        modele.setJourEcheance(5);
        modele.setDebut(courant.minusMonths(2).atDay(1));
        when(recurrentes.actives()).thenReturn(List.of(modele));
        when(repository.moisPayes()).thenReturn(List.<Object[]>of(new Object[]{11L, courant.minusMonths(1).toString()}));

        List<DepenseRecurrentePdvService.APayer> dus = depensesRecurrentes.aPayer();

        assertThat(dus).extracting(DepenseRecurrentePdvService.APayer::periode)
                .containsExactly(courant.minusMonths(2).toString(), courant.toString());
        assertThat(dus.get(0).enRetard()).isTrue();
        assertThat(dus.get(0).echeance()).isEqualTo(courant.minusMonths(2).atDay(5));
    }

    @Test
    @DisplayName("Un mois deja paye ne se paie pas deux fois")
    void moisDejaPaye() {
        DepenseRecurrente modele = new DepenseRecurrente();
        modele.setId(11L);
        modele.setLibelle("Loyer boutique");
        when(recurrentes.findById(11L)).thenReturn(Optional.of(modele));
        when(repository.moisDejaPaye(11L, "2026-10")).thenReturn(true);

        assertThatThrownBy(() -> depenses.creer(new DepensePdvService.Requete(4L, "Loyer", null, null, BigDecimal.TEN,
                           LocalDate.of(2026, 10, 30), ModeSortie.BANQUE, null, null, null, 11L, "2026-10"), gerant()))
                           .isInstanceOf(BusinessException.class)
                           .hasMessageContaining("deja paye");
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
