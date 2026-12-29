package tg.parcauto.api.hotel;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tg.parcauto.api.common.notification.NotificationService;
import tg.parcauto.api.plateforme.abonnement.paygate.PayGateClient;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** L'acompte arrive apres que la chambre a ete rendue. */
class AcompteEnLigneTest {

    private static final String ID = "HTL0123456789ABCDEF01234567";
    private final PayGateClient.Etat paye = new PayGateClient.Etat(PayGateClient.PAYE, "TX1", "REF", "TMONEY");
    private final ReservationHotelRepository reservations = mock(ReservationHotelRepository.class);
    private final EncaissementHotelService encaissements = mock(EncaissementHotelService.class);
    private final EnLigneHotelService service = new EnLigneHotelService(null, null, null, encaissements, null, reservations,
            null, mock(ChambreRepository.class), mock(NotificationService.class), null, null);
    private final ReservationHotel r = new ReservationHotel();

    @BeforeEach
    void preparer() {
        ContexteEntreprise.definir(1L);
        r.setId(5L);
        r.setChambreId(2L);
        r.setStatut("ANNULEE");
        r.setMotifAnnulation(EnLigneHotelService.SANS_NOUVELLE);
        r.setArrivee(SejoursService.aujourdhui().plusDays(2));
        r.setDepart(SejoursService.aujourdhui().plusDays(4));
        r.setAcompteDemande(new BigDecimal("20000"));
        r.setTelephone("90123456");
        when(reservations.verrouillerPayGate(ID)).thenReturn(Optional.of(r));
    }

    @AfterEach
    void nettoyer() {
        ContexteEntreprise.effacer();
    }

    @Test
    void chambreEncoreLibre_laReservationRevientEtLAcompteNeCompteQuUneFois() {
        service.appliquer(ID, paye);
        service.appliquer(ID, paye);
        assertThat(r.getStatut()).isEqualTo("CONFIRMEE");
        assertThat(r.getAcomptePayeLe()).isNotNull();
        verify(encaissements, times(1)).enregistrerPaiement(any(), any(), anyString(), anyString(), any(), anyString());
    }

    @Test
    void chambreReprise_lAcompteEstARembourser() {
        when(reservations.chevauche(2L, 5L, r.getArrivee(), r.getDepart())).thenReturn(true);
        service.appliquer(ID, paye);
        assertThat(r.getStatut()).isEqualTo("ANNULEE");
        assertThat(r.isARembourser()).isTrue();
        verify(encaissements, never()).enregistrerPaiement(any(), any(), anyString(), anyString(), any(), anyString());
    }

    @Test
    void uneVerificationSansPaiementArreteLeSuivi() {
        service.appliquer(ID, new PayGateClient.Etat(PayGateClient.EXPIRE, null, null, null));
        assertThat(r.getMotifAnnulation()).isNotEqualTo(EnLigneHotelService.SANS_NOUVELLE);
    }
}
