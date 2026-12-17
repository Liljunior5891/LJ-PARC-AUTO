package tg.parcauto.api.plateforme.fete;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class FetesTest {

    private static Fete leJour(String jour, Map<Fete, FetesService.Reglage> reglages) {
        FetesService.FeteDuJour f = FetesService.duJour(LocalDate.parse(jour), reglages);
        return f == null ? null : f.code();
    }

    @Test
    void datesCalculees() {
        assertThat(Fete.PAQUES.periode(LocalDate.parse("2027-01-01"), 0).debut()).isEqualTo("2027-03-26");
        assertThat(Fete.PAQUES.periode(LocalDate.parse("2026-01-01"), 0).debut()).isEqualTo("2026-04-03");
        assertThat(Fete.RAMADAN.periode(LocalDate.parse("2027-01-01"), 0).debut()).isEqualTo("2027-02-08");
        assertThat(Fete.TABASKI.periode(LocalDate.parse("2027-01-01"), 0).debut()).isEqualTo("2027-05-13");
        // Le decalage deplace la periode, et une fete passee laisse place a la suivante.
        assertThat(Fete.TABASKI.periode(LocalDate.parse("2027-01-01"), 1).debut()).isEqualTo("2027-05-14");
        assertThat(Fete.NOEL.periode(LocalDate.parse("2026-12-29"), 0).debut()).isEqualTo("2027-12-10");
    }

    @Test
    void feteDuJour() {
        assertThat(leJour("2026-12-17", Map.of())).isEqualTo(Fete.NOEL);
        assertThat(leJour("2026-12-29", Map.of())).isEqualTo(Fete.NOUVEL_AN);
        assertThat(FetesService.duJour(LocalDate.parse("2026-12-30"), Map.of()).souhait()).isEqualTo("Bonne année 2027");
        assertThat(FetesService.duJour(LocalDate.parse("2027-01-02"), Map.of()).souhait()).isEqualTo("Bonne année 2027");
        assertThat(leJour("2027-01-20", Map.of())).isNull();
        assertThat(leJour("2027-04-27", Map.of())).isEqualTo(Fete.FETE_NATIONALE);
        // Le 8 mars 2027 tombe pendant le Ramadan : la fete la plus courte passe devant.
        assertThat(leJour("2027-03-08", Map.of())).isEqualTo(Fete.JOURNEE_FEMME);
        assertThat(leJour("2026-12-17", Map.of(Fete.NOEL, new FetesService.Reglage(false, 0)))).isNull();
    }
}
