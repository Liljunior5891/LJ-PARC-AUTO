package tg.parcauto.api.plateforme.abonnement.paygate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.LimiteurRequetes;
import tg.parcauto.api.plateforme.abonnement.PaiementPayGateService;
import tg.parcauto.api.plateforme.abonnement.MoyenPaiementAbonnement;
import tg.parcauto.api.plateforme.abonnement.PaiementAbonnement;
import tg.parcauto.api.plateforme.abonnement.PaiementAbonnementRepository;
import tg.parcauto.api.plateforme.abonnement.Periodicite;
import tg.parcauto.api.plateforme.abonnement.StatutPaiementAbonnement;

import java.math.BigDecimal;
import java.util.List;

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

class PaiementEnLigneServiceTest {

    private PayGateClient payGate;
    private PaiementPayGateService paiementsPayGate;
    private PaiementAbonnementRepository paiements;
    private PaiementEnLigneService service;

    private final PaiementPayGateService.DemandeEnLigne demande = new PaiementPayGateService.DemandeEnLigne(
            1L, Periodicite.MENSUEL, List.of(), "TMONEY", "+228 90 12 34 56");

    @BeforeEach
    void preparer() {
        payGate = mock(PayGateClient.class);
        paiementsPayGate = mock(PaiementPayGateService.class);
        paiements = mock(PaiementAbonnementRepository.class);
        service = new PaiementEnLigneService(payGate, paiementsPayGate, null, paiements, new LimiteurRequetes());
        when(payGate.actif()).thenReturn(true);
    }

    private PaiementAbonnement paiement() {
        PaiementAbonnement p = new PaiementAbonnement();
        p.setId(7L);
        p.setMontant(new BigDecimal("15000"));
        p.setFormuleNom("Pro");
        p.setPeriodicite(Periodicite.MENSUEL);
        p.setMoyen(MoyenPaiementAbonnement.PAYGATE);
        p.setStatut(StatutPaiementAbonnement.EN_ATTENTE);
        p.setPaygateIdentifiant("ABO0123456789ABCDEF01234567");
        return p;
    }

    @Test
    void leNumeroEstRameneAuxHuitChiffresLocaux() {
        assertThat(PaiementEnLigneService.telephone("+228 90 12 34 56")).isEqualTo("90123456");
        assertThat(PaiementEnLigneService.telephone("70-12-34-56")).isEqualTo("70123456");
        assertThatThrownBy(() -> PaiementEnLigneService.telephone("1234")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> PaiementEnLigneService.telephone("50123456")).isInstanceOf(BusinessException.class);
    }

    @Test
    void laDemandeEstEnvoyeeAvecLeMontantDuDevisEtNotreIdentifiant() {
        PaiementAbonnement p = paiement();
        when(paiementsPayGate.preparerPaiementEnLigne(eq(3L), any(), eq("90123456"))).thenReturn(p);
        when(payGate.demanderPaiement(anyString(), anyLong(), anyString(), anyString(), anyString()))
                .thenReturn(new PayGateClient.Demande(0, "TX1"));

        service.payer(3L, demande);

        verify(payGate).demanderPaiement(eq("90123456"), eq(15000L), eq(p.getPaygateIdentifiant()), eq("TMONEY"),
                anyString());
        verify(paiementsPayGate).demandeEnvoyee(7L, "TX1");
    }

    @Test
    void uneDemandeRefuseeParPayGateRejetteLePaiement() {
        when(paiementsPayGate.preparerPaiementEnLigne(eq(3L), any(), anyString())).thenReturn(paiement());
        when(payGate.demanderPaiement(anyString(), anyLong(), anyString(), anyString(), anyString()))
                .thenReturn(new PayGateClient.Demande(4, null));

        assertThatThrownBy(() -> service.payer(3L, demande)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("Numero ou reseau refuse");
        verify(paiementsPayGate).demandeRefusee(eq(7L), anyString());
        verify(paiementsPayGate, never()).demandeEnvoyee(anyLong(), anyString());
    }

    @Test
    void sansCleLePaiementEnLigneEstRefuse() {
        when(payGate.actif()).thenReturn(false);
        assertThatThrownBy(() -> service.payer(3L, demande)).isInstanceOf(BusinessException.class);
        verify(paiementsPayGate, never()).preparerPaiementEnLigne(anyLong(), any(), anyString());
    }

    @Test
    void unRappelAvecUnIdentifiantMalFormeEstIgnoreSansAppelerPayGate() {
        service.rappel("n'importe quoi");
        service.rappel(null);
        verify(payGate, never()).etat(anyString());
    }

    @Test
    void laVerificationApplique_lEtatRedemandeAPayGate() {
        PaiementAbonnement p = paiement();
        when(paiementsPayGate.paiementEnLigneDe(3L, 7L)).thenReturn(p);
        PayGateClient.Etat paye = new PayGateClient.Etat(0, "TX1", "REF-OP", "TMONEY");
        when(payGate.etat(p.getPaygateIdentifiant())).thenReturn(paye);

        service.verifier(3L, 7L);

        verify(paiementsPayGate).appliquerEtatPayGate(p.getPaygateIdentifiant(), paye);
    }

    @Test
    void sansReponseLePaiementResteSuivi() {
        when(paiementsPayGate.preparerPaiementEnLigne(eq(3L), any(), anyString())).thenReturn(paiement());
        when(payGate.demanderPaiement(anyString(), anyLong(), anyString(), anyString(), anyString()))
                .thenThrow(new PayGateClient.SansReponse());
        service.payer(3L, demande);
        verify(paiementsPayGate).demandeEnvoyee(7L, null);
        verify(paiementsPayGate, never()).demandeRefusee(anyLong(), anyString());
    }

    @Test
    void uneDemandeInconnueDePayGateEstCloseApresDeuxHeures() {
        PaiementAbonnement p = paiement();
        p.setCreeLe(java.time.Instant.now().minus(java.time.Duration.ofHours(3)));
        when(paiements.findByMoyenAndStatutAndCreeLeAfter(any(), any(), any())).thenReturn(List.of(p));
        when(payGate.etat(anyString())).thenThrow(new PayGateClient.SansReponse())
                .thenThrow(new BusinessException("PayGate est injoignable")).thenReturn(new PayGateClient.Etat(-1, null, null, null));
        service.verifierEnAttente();
        service.verifierEnAttente();
        verify(paiementsPayGate, never()).cloreSansTrace(any());
        service.verifierEnAttente();
        verify(paiementsPayGate).cloreSansTrace(p.getPaygateIdentifiant());
    }
}
