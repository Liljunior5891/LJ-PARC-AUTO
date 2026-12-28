package tg.parcauto.api.hotel;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tg.parcauto.api.common.BusinessException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DisponibiliteHotelServiceTest {

    private static final LocalDate LUNDI = LocalDate.of(2026, 12, 7);

    private final ReservationHotelRepository reservations = mock(ReservationHotelRepository.class);
    private final ChambreRepository chambres = mock(ChambreRepository.class);
    private final TypeChambreRepository types = mock(TypeChambreRepository.class);
    private final DisponibiliteHotelService service =
            new DisponibiliteHotelService(reservations, chambres, types, mock(SaisonRepository.class));

    @Test
    @DisplayName("Une chambre tenue par un sejour n'est pas proposee, sauf s'il finit le jour de l'arrivee")
    void chambresLibres() {
        TypeChambre standard = new TypeChambre();
        standard.setId(1L);
        standard.setNom("Standard");
        standard.setPrixNuit(new BigDecimal("20000"));
        when(types.findAllByOrderByPrixNuitAscNomAsc()).thenReturn(List.of(standard));
        when(chambres.findAllByOrderByNumeroAsc()).thenReturn(List.of(chambre(1L), chambre(2L), chambre(3L)));
        when(reservations.periode(any(), any())).thenReturn(List.of(
                reservation(1L, LUNDI.minusDays(1), LUNDI.plusDays(1), "EN_COURS"),
                reservation(2L, LUNDI.minusDays(2), LUNDI, "EN_COURS"),
                reservation(3L, LUNDI, LUNDI.plusDays(2), "ANNULEE")));

        var libres = service.disponibilites(LUNDI, LUNDI.plusDays(2), 2);

        assertThat(libres).singleElement().satisfies(t -> {
            assertThat(t.chambres()).extracting(DisponibiliteHotelService.ChambreLibre::id).containsExactly(2L, 3L);
            assertThat(t.total()).isEqualByComparingTo("40000");
        });
        assertThat(service.disponibilites(LUNDI, LUNDI.plusDays(2), 3)).isEmpty();
    }

    @Test
    @DisplayName("Le depart suit l'arrivee d'au moins une nuit")
    void datesRefusees() {
        assertThatThrownBy(() -> service.disponibilites(LUNDI, LUNDI, 1)).isInstanceOf(BusinessException.class);
    }

    private static Chambre chambre(Long id) {
        Chambre c = new Chambre();
        c.setId(id);
        c.setNumero("10" + id);
        c.setTypeId(1L);
        return c;
    }

    private static ReservationHotel reservation(Long chambre, LocalDate arrivee, LocalDate depart, String statut) {
        ReservationHotel r = new ReservationHotel();
        r.setChambreId(chambre);
        r.setArrivee(arrivee);
        r.setDepart(depart);
        r.setStatut(statut);
        return r;
    }
}
