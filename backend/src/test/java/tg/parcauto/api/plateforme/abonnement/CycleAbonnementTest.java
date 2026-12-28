package tg.parcauto.api.plateforme.abonnement;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.audit.JournalActiviteService;
import tg.parcauto.api.parc.document.StockageFichierService;
import tg.parcauto.api.plateforme.entreprise.EntrepriseRepository;
import tg.parcauto.api.plateforme.installation.InstallationPrivee;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Du devis au paiement valide : prix, periode ouverte, modules actifs et limites. */
class CycleAbonnementTest {

    private static final long ENTREPRISE = 3L;

    private final AbonnementRepository abonnementRepository = mock(AbonnementRepository.class);
    private final PaiementAbonnementRepository paiementRepository = mock(PaiementAbonnementRepository.class);
    private final ParametresAbonnementRepository parametresRepository = mock(ParametresAbonnementRepository.class);
    private final FormuleRepository formuleRepository = mock(FormuleRepository.class);
    private final EntrepriseRepository entreprises = mock(EntrepriseRepository.class);
    private final ModuleService modules = mock(ModuleService.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final InstallationPrivee installation = mock(InstallationPrivee.class);
    private final JournalActiviteService journal = mock(JournalActiviteService.class);

    private final ParametresAbonnementService parametres = new ParametresAbonnementService(parametresRepository);
    private final LimiteFormuleService limites = new LimiteFormuleService(abonnementRepository, jdbc, installation);
    private final AbonnementService abonnements = new AbonnementService(abonnementRepository, paiementRepository,
            entreprises, installation, limites, parametres);
    private final FormuleService formules = new FormuleService(abonnementRepository, formuleRepository, journal,
            paiementRepository, null, parametres);
    private final PeriodeAbonnementService periodes = new PeriodeAbonnementService(abonnementRepository,
            paiementRepository, entreprises, modules, jdbc, mock(NotificationsAbonnement.class), abonnements);
    private final PaiementAbonnementService paiements = new PaiementAbonnementService(journal, paiementRepository,
            entreprises, mock(StockageFichierService.class), jdbc, new DevisAbonnementService(formules, parametres), formules, periodes);

    private final Formule formule = new Formule();
    private final Abonnement abonnement = new Abonnement();
    private final LocalDate jour = LocalDate.now();

    @BeforeEach
    void preparer() {
        ParametresAbonnement p = new ParametresAbonnement();
        p.setDevise("FCFA");
        p.setJoursGrace(5);
        p.setJoursRappel(7);
        p.setRemiseTrimestrielle(new BigDecimal("10"));
        when(parametresRepository.findById(1L)).thenReturn(Optional.of(p));

        formule.setId(1L);
        formule.setNom("Pro");
        formule.setActive(true);
        formule.setMaxCaisses(2);
        formule.getPrix().putAll(Map.of(ModuleApplicatif.POINT_DE_VENTE, new BigDecimal("10000"),
                ModuleApplicatif.MARKETPLACE, new BigDecimal("2000")));
        when(formuleRepository.findById(1L)).thenReturn(Optional.of(formule));

        abonnement.setEntrepriseId(ENTREPRISE);
        abonnement.setEssai(true);
        abonnement.setDebut(jour.minusDays(20));
        abonnement.setFin(jour.minusDays(10));
        when(abonnementRepository.findByEntrepriseId(ENTREPRISE)).thenReturn(Optional.of(abonnement));
        when(paiementRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(entreprises.existsById(ENTREPRISE)).thenReturn(true);
        when(modules.actifs(ENTREPRISE)).thenReturn(Set.of(ModuleApplicatif.POINT_DE_VENTE, ModuleApplicatif.HOTEL));
        when(jdbc.queryForObject(anyString(), eq(Long.class))).thenReturn(12L);
    }

    @AfterEach
    void nettoyer() {
        ContexteEntreprise.effacer();
    }

    private PaiementAbonnementService.PaiementVue saisir(Boolean debutImmediat) {
        return paiements.enregistrer(ENTREPRISE, new PaiementAbonnementService.Saisie(1L, Periodicite.TRIMESTRIEL,
                List.of(ModuleApplicatif.POINT_DE_VENTE), MoyenPaiementAbonnement.ESPECES, null, null, null, null,
                debutImmediat), "admin");
    }

    @Test
    void unPaiementApresLEcheanceOuvreLaPeriodeAujourdHuiEtAligneLesModules() {
        var p = saisir(null);

        assertThat(p.montant()).isEqualByComparingTo("27000");
        assertThat(p.periodeDebut()).isEqualTo(jour);
        assertThat(p.periodeFin()).isEqualTo(jour.plusMonths(3).minusDays(1));
        assertThat(p.numeroFacture()).isEqualTo("FA-" + jour.getYear() + "-00012");
        assertThat(abonnement.isEssai()).isFalse();
        assertThat(abonnement.getFin()).isEqualTo(p.periodeFin());
        verify(modules).activer(ENTREPRISE, ModuleApplicatif.POINT_DE_VENTE);
        verify(modules).desactiver(ENTREPRISE, ModuleApplicatif.HOTEL);
    }

    @Test
    void unRenouvellementAnticipeSuitLEcheanceEtNeChangeRienAvant() {
        abonnement.setEssai(false);
        abonnement.setFin(jour.plusDays(10));

        var p = saisir(null);

        assertThat(p.periodeDebut()).isEqualTo(jour.plusDays(11));
        verify(modules, never()).activer(anyLong(), any());
    }

    @Test
    void leDebutImmediatArreteLEssaiEnCours() {
        abonnement.setFin(jour.plusDays(10));

        assertThat(saisir(true).periodeDebut()).isEqualTo(jour);
    }

    @Test
    void unPaiementNeSeTraiteQuUneFois() {
        PaiementAbonnement p = new PaiementAbonnement();
        p.setStatut(StatutPaiementAbonnement.VALIDE);
        when(paiementRepository.findById(9L)).thenReturn(Optional.of(p));

        assertThatThrownBy(() -> paiements.valider(9L, "admin")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> paiements.rejeter(9L, "motif", "admin")).isInstanceOf(BusinessException.class);
    }

    @Test
    void uneDeuxiemeDeclarationEnAttenteEstRefusee() {
        when(paiementRepository.existsByEntrepriseIdAndStatut(ENTREPRISE, StatutPaiementAbonnement.EN_ATTENTE)).thenReturn(true);

        assertThatThrownBy(() -> paiements.declarer(ENTREPRISE, new PaiementAbonnementService.Declaration(1L,
                           Periodicite.MENSUEL, List.of(ModuleApplicatif.POINT_DE_VENTE), MoyenPaiementAbonnement.VIREMENT, "R1", null)))
                           .hasMessageContaining("attend deja");
    }

    @Test
    void laLectureSeuleCommenceApresLaGrace() {
        abonnement.setFin(jour.minusDays(5));
        assertThat(abonnements.lectureSeule(ENTREPRISE)).isFalse();
        abonnement.setFin(jour.minusDays(6));
        assertThat(abonnements.lectureSeule(ENTREPRISE)).isTrue();
    }

    @Test
    void laLimiteDeLaFormuleNeSAppliquePasPendantLEssai() {
        ContexteEntreprise.definir(ENTREPRISE);
        abonnement.setFormule(formule);
        when(jdbc.queryForObject(anyString(), eq(Long.class), eq(ENTREPRISE))).thenReturn(2L);

        limites.verifierLimite(Ressource.CAISSES);
        abonnement.setEssai(false);
        assertThatThrownBy(() -> limites.verifierLimite(Ressource.CAISSES)).hasMessageContaining("limitee a 2");
    }

    @Test
    void laPreuveEstUnPdfOuUneImage() {
        assertThat(PreuvePaiementService.typePreuve("Recu.PDF")).isEqualTo("application/pdf");
        assertThat(PreuvePaiementService.typePreuve("page.html")).isNull();
    }
}
