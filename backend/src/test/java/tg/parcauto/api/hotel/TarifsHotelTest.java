package tg.parcauto.api.hotel;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TarifsHotelTest {

    private static TypeChambre type(long id, int nuit, Integer weekend) {
        TypeChambre t = new TypeChambre();
        t.setId(id);
        t.setPrixNuit(BigDecimal.valueOf(nuit));
        t.setPrixWeekend(weekend == null ? null : BigDecimal.valueOf(weekend));
        return t;
    }

    private static Saison saison(String nom, LocalDate debut, LocalDate fin, Long typeId, int prix) {
        Saison s = new Saison();
        s.setNom(nom);
        s.setDebut(debut);
        s.setFin(fin);
        s.setTypeId(typeId);
        s.setPrixNuit(BigDecimal.valueOf(prix));
        return s;
    }

    @Test
    void weekEndPuisSaisonsParPriorite() {
        TypeChambre t = type(1, 20000, 25000);
        // Jeudi 2027-01-07 au lundi 2027-01-11 : jeudi, vendredi, samedi, dimanche.
        LocalDate jeudi = LocalDate.of(2027, 1, 7);
        List<TarifsHotel.Nuit> n = TarifsHotel.nuits(t, List.of(), jeudi, jeudi.plusDays(4));
        assertThat(n).extracting(x -> x.prix().intValue()).containsExactly(20000, 25000, 25000, 20000);
        // Saison generale le samedi, saison propre au type le dimanche (et la generale ce jour-la aussi).
        List<Saison> s = List.of(saison("Fetes", jeudi.plusDays(2), jeudi.plusDays(3), null, 30000),
                saison("Promo", jeudi.plusDays(3), jeudi.plusDays(3), 1L, 15000),
                saison("Autre type", jeudi, jeudi.plusDays(3), 2L, 99000));
        n = TarifsHotel.nuits(t, s, jeudi, jeudi.plusDays(4));
        assertThat(n).extracting(x -> x.prix().intValue()).containsExactly(20000, 25000, 30000, 15000);
        assertThat(TarifsHotel.total(n)).isEqualByComparingTo("90000");
    }

    @Test
    void taxeEtAcompte() {
        assertThat(TarifsHotel.taxe(BigDecimal.valueOf(500), 3, 2)).isEqualByComparingTo("3000");
        assertThat(TarifsHotel.taxe(BigDecimal.ZERO, 3, 2)).isEqualByComparingTo("0");
        // 30 % de 61 500 = 18 450, arrondi a la centaine superieure.
        assertThat(TarifsHotel.acompte(BigDecimal.valueOf(61500), BigDecimal.valueOf(30))).isEqualByComparingTo("18500");
        assertThat(TarifsHotel.acompte(BigDecimal.valueOf(150), BigDecimal.valueOf(100))).isEqualByComparingTo("150");
    }
}
