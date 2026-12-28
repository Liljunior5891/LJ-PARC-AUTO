package tg.parcauto.api.pointdevente.financement;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.pointdevente.associe.AssocieService;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;
import tg.parcauto.api.pointdevente.tresorerie.TresorerieService;
import tg.parcauto.api.security.UtilisateurPrincipal;
import tg.parcauto.api.security.UtilisateurRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Un financeur ne retire jamais plus que son avoir ni que le solde du compte. */
class RetraitCompteTest {

    private static final long COMPTE = 4L;
    private static final long ASSOCIE = 7L;

    @Mock private PerimetreCompteRepository perimetres;
    @Mock private FinanceurCompteRepository financeurs;
    @Mock private UtilisateurRepository utilisateurs;
    @Mock private ReglagePdvService reglages;
    @Mock private NumerotationService numerotation;
    @Mock private RetraitCompteRepository retraits;
    @Mock private TresorerieService tresorerie;
    @Mock private AssocieService associesService;
    @Mock private AlerteCompteService alertesComptes;
    @Mock private CompteSpecialService comptesSpeciaux;
    @Mock private UtilisateurPrincipal admin;
    @InjectMocks private RetraitCompteService service;

    private final CompteSpecial compte = new CompteSpecial();
    private final FinanceurCompte financeur = new FinanceurCompte();

    @BeforeEach
    void preparer() {
        MockitoAnnotations.openMocks(this);
        compte.setId(COMPTE);
        compte.setNom("Ferraillage");
        financeur.setCompte(compte);
        financeur.setAssocieId(ASSOCIE);
        financeur.setTauxFinancement(new BigDecimal("60"));
        when(comptesSpeciaux.charger(COMPTE)).thenReturn(compte);
        when(financeurs.findByCompteIdOrderById(COMPTE)).thenReturn(List.of(financeur));
    }

    private void situation(String avoir, String solde) {
        BigDecimal zero = BigDecimal.ZERO;
        var s = new CalculCompteSpecialService.Situation(zero, zero, zero, zero, zero, zero, zero, new BigDecimal(solde),
                zero, zero, zero, zero);
        var resume = new CompteSpecialService.Resume(COMPTE, "Ferraillage", null, null, true, List.of(), 0, 0, s);
        var part = new CalculCompte.Part(ASSOCIE, "Kossi", zero, zero, zero, zero, zero, new BigDecimal(avoir));
        when(comptesSpeciaux.detail(COMPTE)).thenReturn(new CompteSpecialService.Detail(resume, List.of(), List.of(),
                List.of(part), List.of(), List.of()));
    }

    private RetraitCompte demande(RetraitCompte.Type type, String montant) {
        RetraitCompte r = new RetraitCompte();
        r.setCompte(compte);
        r.setNumero("CSR-1");
        r.setType(type);
        r.setAssocieId(ASSOCIE);
        r.setAssocieNom("Kossi");
        r.setMontantDemande(montant == null ? null : new BigDecimal(montant));
        r.setStatut(RetraitCompte.Statut.DEMANDE);
        when(retraits.findById(1L)).thenReturn(Optional.of(r));
        return r;
    }

    private static final RetraitCompteService.Versement BANQUE = new RetraitCompteService.Versement(
            RetraitCompte.Source.BANQUE, null, "BOA", "VIR-1", LocalDate.of(2026, 12, 1));

    @Test
    void uneDemandeAuDelaDuSoldeEstRefusee() {
        situation("5000", "3000");

        assertThatThrownBy(() -> service.demanderRetrait(COMPTE, new RetraitCompteService.RetraitRequete(ASSOCIE,
                RetraitCompte.Type.RETRAIT, new BigDecimal("3001"), null), admin)).hasMessageContaining("Retrait limite");
        verify(retraits, never()).save(any());
    }

    @Test
    void laLimiteEstVerifieeANouveauALaValidation() {
        RetraitCompte r = demande(RetraitCompte.Type.RETRAIT, "2000");
        situation("5000", "1000");

        assertThatThrownBy(() -> service.validerRetrait(1L, BANQUE, admin)).hasMessageContaining("Retrait limite");
        assertThat(r.getStatut()).isEqualTo(RetraitCompte.Statut.DEMANDE);
    }

    @Test
    void unDepartVerseToutLAvoirEtLEntrepriseRacheteLeReste() {
        RetraitCompte r = demande(RetraitCompte.Type.DEPART, null);
        situation("5000", "3000");

        service.validerRetrait(1L, BANQUE, admin);

        assertThat(r.getMontantCompte()).isEqualByComparingTo("3000");
        assertThat(r.getMontantRachat()).isEqualByComparingTo("2000");
        assertThat(r.getMontant()).isEqualByComparingTo("5000");
        assertThat(r.getTauxFinancement()).isEqualByComparingTo("60");
        verify(financeurs).delete(financeur);
        verify(associesService).fixerParts(eq(ASSOCIE), any(), any(), eq(BigDecimal.ZERO));
    }

    @Test
    void unRetraitNeSeValideQuUneFois() {
        demande(RetraitCompte.Type.RETRAIT, "2000");
        situation("5000", "5000");
        service.validerRetrait(1L, BANQUE, admin);

        assertThatThrownBy(() -> service.validerRetrait(1L, BANQUE, admin)).isInstanceOf(BusinessException.class);
    }
}
