package tg.parcauto.api.paie;

import org.junit.jupiter.api.Test;
import tg.parcauto.api.paie.LigneBulletin.Nature;
import tg.parcauto.api.paie.LigneBulletin.Origine;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CalculPaieTest {

    private static final List<CalculPaie.Tranche> BAREME = List.of(
            new CalculPaie.Tranche(bd(0), bd(0)), new CalculPaie.Tranche(bd(900_000), bd(3)),
            new CalculPaie.Tranche(bd(3_000_000), bd(10)), new CalculPaie.Tranche(bd(6_000_000), bd(15)));

    private static final CalculPaie.Parametres TOGO = new CalculPaie.Parametres(bd(28), bd(833_333), bd(10_000), 6,
            List.of(new CalculPaie.Cotisation("CNSS", bd(4), new BigDecimal("17.5"), null)), BAREME);

    @Test
    void baremeProgressif() {
        assertThat(CalculPaie.impotAnnuel(bd(900_000), BAREME)).isEqualByComparingTo("0");
        // 2 100 000 a 3 %, puis 1 000 000 a 10 %
        assertThat(CalculPaie.impotAnnuel(bd(4_000_000), BAREME)).isEqualByComparingTo("163000");
        // 63 000 + 300 000 + 1 000 000 a 15 %
        assertThat(CalculPaie.impotAnnuel(bd(7_000_000), BAREME)).isEqualByComparingTo("513000");
    }

    @Test
    void bulletinComplet() {
        BulletinPaie b = new BulletinPaie();
        b.setPersonnesACharge(2);
        b.getLignes().add(LigneBulletin.de(Nature.GAIN, Origine.BASE, "Base", bd(300_000), true, true));
        b.getLignes().add(LigneBulletin.de(Nature.GAIN, Origine.FIXE, "Transport", bd(20_000), false, false));
        b.getLignes().add(LigneBulletin.de(Nature.DEDUCTION, Origine.PRESENCE, "Absences", bd(11_538), true, true));
        b.getLignes().add(LigneBulletin.de(Nature.RETENUE, Origine.AVANCE, "Avance", bd(50_000), false, false));

        CalculPaie.calculer(b, true, true, TOGO);

        assertThat(b.getBrut()).isEqualByComparingTo("308462");
        // CNSS sur 288 462 : 4 % et 17,5 %
        assertThat(b.getCotisationsSalariales()).isEqualByComparingTo("11538");
        assertThat(b.getCotisationsPatronales()).isEqualByComparingTo("50481");
        // 288 462 - 11 538 = 276 924 ; abattement 28 % = 77 539 ; charges 20 000
        assertThat(b.getBaseImposable()).isEqualByComparingTo("179385");
        // 2 152 620 par an : 1 252 620 a 3 % = 37 578,60 -> 3 132 par mois
        assertThat(b.getIrpp()).isEqualByComparingTo("3132");
        assertThat(b.getNetAPayer()).isEqualByComparingTo("243792");

        // Un second calcul ne double pas les lignes calculees.
        CalculPaie.calculer(b, true, true, TOGO);
        assertThat(b.getLignes()).hasSize(6);
        assertThat(b.getNetAPayer()).isEqualByComparingTo("243792");
    }

    @Test
    void sansCotisationNiImpot() {
        BulletinPaie b = new BulletinPaie();
        b.getLignes().add(LigneBulletin.de(Nature.GAIN, Origine.BASE, "Base", bd(50_000), true, true));
        CalculPaie.calculer(b, false, false, TOGO);
        assertThat(b.getNetAPayer()).isEqualByComparingTo("50000");
        assertThat(b.getLignes()).hasSize(1);
    }

    private static BigDecimal bd(long v) {
        return BigDecimal.valueOf(v);
    }
}
