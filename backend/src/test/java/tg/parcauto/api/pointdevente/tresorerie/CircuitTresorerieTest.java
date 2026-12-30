package tg.parcauto.api.pointdevente.tresorerie;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.pointdevente.caisse.Caisse;
import tg.parcauto.api.pointdevente.caisse.CaisseService;
import tg.parcauto.api.pointdevente.caisse.MouvementCaisse;
import tg.parcauto.api.pointdevente.caisse.SessionCaisse;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.Utilisateur;
import tg.parcauto.api.security.UtilisateurPrincipal;
import tg.parcauto.api.security.UtilisateurRepository;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CircuitTresorerieTest {

    private RemiseCaisseService remisesCaisse;
    private RecetteCaisseService recettes;
    private CoffreService coffre;
    private DegagementCoffreService degagementsCoffre;
    private RemiseCaisseRepository remises;
    private DegagementCoffreRepository degagements;
    private CaisseService caisse;
    private tg.parcauto.api.pointdevente.caisse.SessionCaisseRepository sessions;
    private SessionCaisse session;

    private ReglagePdvService reglages;

    @BeforeEach
    void preparer() {
        remises = mock(RemiseCaisseRepository.class);
        degagements = mock(DegagementCoffreRepository.class);
        caisse = mock(CaisseService.class);
        sessions = mock(tg.parcauto.api.pointdevente.caisse.SessionCaisseRepository.class);
        reglages = mock(ReglagePdvService.class);
        when(reglages.lire()).thenReturn(new ReglagePdvService.Reglages(false, true, new BigDecimal("500"), false, 5, BigDecimal.TEN, false));
        NumerotationService numerotation = mock(NumerotationService.class);
        when(numerotation.prochainNumero(anyString())).thenAnswer(i -> i.getArgument(0) + "-2026-0001");
        when(remises.save(any())).thenAnswer(i -> i.getArgument(0));
        when(degagements.save(any())).thenAnswer(i -> i.getArgument(0));

        Caisse comptoir = new Caisse();
        comptoir.setNom("Comptoir");
        comptoir.setUtilisateurIds(Set.of(5L));
        session = new SessionCaisse();
        session.setId(3L);
        session.setNumero("CAI-2026-0003");
        session.setCaisse(comptoir);
        session.setFondInitial(new BigDecimal("20000"));
        when(caisse.sessionOuverte(3L)).thenReturn(session);
        // Tiroir : 20 000 de fond + 80 000 de ventes en especes.
        when(caisse.especesDuTiroir(3L)).thenReturn(new BigDecimal("100000"));
        when(caisse.retraitRemise(eq(3L), any(), anyString(), any())).thenReturn(new MouvementCaisse());

        var depenses = mock(tg.parcauto.api.pointdevente.depense.DepensePdvRepository.class);
        when(depenses.sortiDuCoffre(any())).thenReturn(BigDecimal.ZERO);
        var paiements = mock(tg.parcauto.api.pointdevente.fournisseur.ReglementFournisseurRepository.class);
        when(paiements.sortiDuCoffre(any())).thenReturn(BigDecimal.ZERO);
        var comptages = new ComptageTresorerieService(reglages);
        remisesCaisse = new RemiseCaisseService(remises, caisse, reglages, numerotation, comptages);
        recettes = new RecetteCaisseService(remises, sessions, reglages, numerotation, remisesCaisse);
        coffre = new CoffreService(remises, degagements, reglages, mock(UtilisateurRepository.class), depenses, paiements,
                versementsAssocies(), retraitsComptes(), avancesFournisseurs(), apports());
        degagementsCoffre = new DegagementCoffreService(degagements, reglages, numerotation,
                mock(tg.parcauto.api.parc.document.StockageFichierService.class), coffre, comptages);
    }

    private static tg.parcauto.api.pointdevente.financement.RetraitCompteRepository retraitsComptes() {
        var r = mock(tg.parcauto.api.pointdevente.financement.RetraitCompteRepository.class);
        when(r.sortiDuCoffre(any())).thenReturn(BigDecimal.ZERO);
        return r;
    }

    private static tg.parcauto.api.pointdevente.apport.ApportPdvRepository apports() {
        var apports = mock(tg.parcauto.api.pointdevente.apport.ApportPdvRepository.class);
        when(apports.entreDansCoffre(any())).thenReturn(BigDecimal.ZERO);
        return apports;
    }

    private static tg.parcauto.api.pointdevente.fournisseur.AvanceFournisseurRepository avancesFournisseurs() {
        var avances = mock(tg.parcauto.api.pointdevente.fournisseur.AvanceFournisseurRepository.class);
        when(avances.sortiDuCoffre(any())).thenReturn(BigDecimal.ZERO);
        return avances;
    }

    private static tg.parcauto.api.pointdevente.associe.DepotAssocieRepository versementsAssocies() {
        var depots = mock(tg.parcauto.api.pointdevente.associe.DepotAssocieRepository.class);
        when(depots.sortiDuCoffre(any())).thenReturn(BigDecimal.ZERO);
        return depots;
    }

    @Test
    @DisplayName("Le caissier remet ce que contient le tiroir, fond de caisse deduit")
    void remiseAttendueSansLeFond() {
        RemiseCaisseService.RemiseDto r = remisesCaisse.envoyerRemise(3L, envoi(8, null), utilisateur(5L, Role.CAISSIER));

        assertThat(r.montantAttendu()).isEqualByComparingTo("80000");
        assertThat(r.montantDeclare()).isEqualByComparingTo("80000");
        assertThat(r.statut()).isEqualTo(RemiseCaisse.Statut.EN_ATTENTE);
        verify(caisse, never()).retraitRemise(any(), any(), anyString(), any());
    }

    @Test
    @DisplayName("Un ecart au-dela de la tolerance doit etre justifie")
    void ecartAJustifier() {
        assertThatThrownBy(() -> remisesCaisse.envoyerRemise(3L, envoi(7, null), utilisateur(5L, Role.CAISSIER)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("justifiez");
        RemiseCaisseService.RemiseDto r = remisesCaisse.envoyerRemise(3L, envoi(7, "Billet de 10 000 refuse"),
                utilisateur(5L, Role.CAISSIER));
        assertThat(r.ecartDeclare()).isEqualByComparingTo("-10000");
    }

    @Test
    @DisplayName("Reglage « montant total » : remise, recompte et depot se saisissent sans les coupures")
    void comptageParMontantTotal() {
        when(reglages.lire()).thenReturn(new ReglagePdvService.Reglages(false, true, new BigDecimal("500"), false, 5,
                BigDecimal.TEN, false, false, false));
        RemiseCaisseService.RemiseDto envoyee = remisesCaisse.envoyerRemise(3L,
                new RemiseCaisseService.Envoi(null, null, new BigDecimal("80000")), utilisateur(5L, Role.CAISSIER));
        assertThat(envoyee.montantDeclare()).isEqualByComparingTo("80000");
        assertThat(envoyee.declare()).isEmpty();
        RemiseCaisse r = enAttente();
        remisesCaisse.validerRemise(r.getId(), new RemiseCaisseService.Validation(null, null, new BigDecimal("80000")),
                utilisateur(2L, Role.GERANT));
        assertThat(r.getMontantValide()).isEqualByComparingTo("80000");
    }

    @Test
    @DisplayName("Reglage « billettage » : un simple montant ne suffit pas")
    void billettageExige() {
        assertThatThrownBy(() -> remisesCaisse.envoyerRemise(3L,
                new RemiseCaisseService.Envoi(null, null, new BigDecimal("80000")), utilisateur(5L, Role.CAISSIER)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("coupure par coupure");
    }

    @Test
    @DisplayName("Un caissier ne remet que la recette d'une caisse qui lui est affectee")
    void caisseNonAffectee() {
        assertThatThrownBy(() -> remisesCaisse.envoyerRemise(3L, envoi(8, null), utilisateur(6L, Role.CAISSIER)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("pas affectee");
    }

    @Test
    @DisplayName("Validee par le gerant, la somme recomptee quitte le tiroir pour son coffre")
    void validationParLeGerant() {
        RemiseCaisse r = enAttente();
        RemiseCaisseService.RemiseDto valide = remisesCaisse.validerRemise(r.getId(),
                new RemiseCaisseService.Validation(List.of(new ComptageTresorerieService.Ligne(new BigDecimal("10000"), 8)), null, null),
                utilisateur(2L, Role.GERANT));

        verify(caisse).retraitRemise(eq(3L), eq(new BigDecimal("80000")), anyString(), any());
        assertThat(r.getCoffreId()).isEqualTo(2L);
        assertThat(valide.destination()).startsWith("Coffre de");
    }

    @Test
    @DisplayName("Validee par l'administrateur, la remise va directement au compte de l'entreprise")
    void validationParLAdministrateur() {
        RemiseCaisse r = enAttente();
        remisesCaisse.validerRemise(r.getId(),
                new RemiseCaisseService.Validation(List.of(new ComptageTresorerieService.Ligne(new BigDecimal("10000"), 8)), null, null),
                utilisateur(1L, Role.ADMIN));
        assertThat(r.getCoffreId()).isNull();
    }

    @Test
    @DisplayName("Le degagement part du solde du coffre et attend l'administrateur")
    void degagement() {
        when(remises.recuParCoffre(2L)).thenReturn(new BigDecimal("80000"));
        when(degagements.sortiParCoffre(2L)).thenReturn(BigDecimal.ZERO);
        when(degagements.findFirstByGerantIdAndStatut(2L, DegagementCoffre.Statut.EN_ATTENTE)).thenReturn(Optional.empty());

        DegagementCoffreService.DegagementDto d = degagementsCoffre.envoyerDegagement(depot(8), utilisateur(2L, Role.GERANT));

        assertThat(d.montantAttendu()).isEqualByComparingTo("80000");
        assertThat(d.statut()).isEqualTo(DegagementCoffre.Statut.EN_ATTENTE);
        assertThat(d.referenceDepot()).isEqualTo("BV-2026-118");
        assertThatThrownBy(() -> degagementsCoffre.envoyerDegagement(depot(8), utilisateur(1L, Role.ADMIN)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("Un depot en banque ne se valide qu'avec le bordereau joint")
    void depotSansPiece() {
        DegagementCoffre d = new DegagementCoffre();
        d.setId(70L);
        d.setNumero("DEG-2026-0001");
        d.setGerantId(2L);
        d.setGerantNom("Gerant");
        d.setMontantAttendu(new BigDecimal("80000"));
        d.setMontantDeclare(new BigDecimal("80000"));
        d.setEnvoyeLe(java.time.Instant.now());
        when(degagements.findById(70L)).thenReturn(Optional.of(d));
        DegagementCoffreService.ValidationDepot validation = new DegagementCoffreService.ValidationDepot(new BigDecimal("80000"), null);

        assertThatThrownBy(() -> degagementsCoffre.validerDegagement(70L, validation, utilisateur(1L, Role.ADMIN)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("bordereau");

        d.setPieceChemin("pdv-degagements/70/bordereau.pdf");
        DegagementCoffreService.DegagementDto valide = degagementsCoffre.validerDegagement(70L, validation, utilisateur(1L, Role.ADMIN));
        assertThat(valide.statut()).isEqualTo(DegagementCoffre.Statut.VALIDE);
        assertThat(valide.montantValide()).isEqualByComparingTo("80000");
    }

    @Test
    @DisplayName("Seul un gerant paie depuis son coffre, dans la limite de son solde")
    void paiementDepuisLeCoffre() {
        when(remises.recuParCoffre(2L)).thenReturn(new BigDecimal("50000"));
        when(degagements.sortiParCoffre(2L)).thenReturn(BigDecimal.ZERO);

        assertThat(coffre.exigerCoffre(utilisateur(2L, Role.GERANT), new BigDecimal("30000"))).isEqualTo(2L);
        assertThatThrownBy(() -> coffre.exigerCoffre(utilisateur(2L, Role.GERANT), new BigDecimal("60000")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("ne contient que");
        assertThatThrownBy(() -> coffre.exigerCoffre(utilisateur(1L, Role.ADMIN), BigDecimal.TEN))
                .isInstanceOf(BusinessException.class);
    }

    private static DegagementCoffreService.EnvoiDepot depot(int billetsDe10000) {
        return new DegagementCoffreService.EnvoiDepot(List.of(new ComptageTresorerieService.Ligne(new BigDecimal("10000"), billetsDe10000)),
                null, "Ecobank", "BV-2026-118", java.time.LocalDate.now(), null);
    }

    @Test
    @DisplayName("Caisse fermee par l'administrateur : sa recette se verse une seule fois, sans toucher a la session")
    void recetteDUneCaisseFermee() {
        session.setStatut(SessionCaisse.Statut.FERMEE);
        session.setFermeeParId(1L);
        session.setFermeeParNom("Admin");
        session.setEcart(new BigDecimal("-2000"));
        session.setRecetteAVerser(new BigDecimal("78000"));
        when(sessions.verrouiller(3L)).thenReturn(Optional.of(session));

        RemiseCaisseService.RemiseDto r = recettes.verserRecette(3L, utilisateur(2L, Role.GERANT));

        assertThat(r.montantValide()).isEqualByComparingTo("78000");
        assertThat(r.montantAttendu()).isEqualByComparingTo("80000");
        assertThat(r.destination()).startsWith("Coffre de");
        verify(caisse, never()).retraitRemise(any(), any(), anyString(), any());
        assertThatThrownBy(() -> recettes.verserRecette(3L, utilisateur(1L, Role.ADMIN)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("deja ete traitee");

        session.setRecetteAVerser(new BigDecimal("78000"));
        assertThat(recettes.verserRecette(3L, utilisateur(1L, Role.ADMIN)).destination()).isEqualTo("Compte de l'entreprise");
    }

    private RemiseCaisse enAttente() {
        RemiseCaisse r = new RemiseCaisse();
        r.setId(40L);
        r.setNumero("REM-2026-0001");
        r.setSession(session);
        r.setCaissierId(5L);
        r.setCaissierNom("Ama");
        r.setMontantAttendu(new BigDecimal("80000"));
        r.setMontantDeclare(new BigDecimal("80000"));
        r.setEnvoyeeLe(java.time.Instant.now());
        when(remises.findById(40L)).thenReturn(Optional.of(r));
        return r;
    }

    private static RemiseCaisseService.Envoi envoi(int billetsDe10000, String justification) {
        return new RemiseCaisseService.Envoi(List.of(new ComptageTresorerieService.Ligne(new BigDecimal("10000"), billetsDe10000)),
                justification, null);
    }

    private static UtilisateurPrincipal utilisateur(Long id, Role role) {
        Utilisateur u = new Utilisateur();
        u.setId(id);
        u.setEmail("u" + id + "@test.tg");
        u.setNom("Compte " + id);
        u.setMotDePasse("x");
        u.setRoles(EnumSet.of(role));
        u.setActif(true);
        u.setEntrepriseId(1L);
        return new UtilisateurPrincipal(u, "Test", true);
    }
}
