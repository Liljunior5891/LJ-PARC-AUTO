package tg.parcauto.api.ecole;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import tg.parcauto.api.common.BusinessException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GestionEcoleTest {

    @Test
    void leRetardSeCompteDepuisLHeureAttendueAuDelaDeLaTolerance() {
        LocalTime attendu = LocalTime.of(7, 30);
        assertThat(PointageEcoleService.retard(attendu, 5, LocalTime.of(7, 10))).isZero();
        assertThat(PointageEcoleService.retard(attendu, 5, LocalTime.of(7, 35, 59))).isZero();
        assertThat(PointageEcoleService.retard(attendu, 5, LocalTime.of(7, 36))).isEqualTo(6);
        assertThat(PointageEcoleService.retard(attendu, 0, LocalTime.of(7, 31))).isEqualTo(1);
    }

    private static AbonnementEcole abonnement(boolean mensuel, LocalDate debut, LocalDate fin) {
        AbonnementEcole a = new AbonnementEcole();
        a.setMensuel(mensuel);
        a.setMontant(new BigDecimal("15000"));
        a.setDebut(debut);
        a.setFin(fin);
        return a;
    }

    @Test
    void unServiceMensuelFaitUneEcheanceParMoisCommence() {
        List<FraisScolarite> l = ScolariteService.echeancesDe(abonnement(true, LocalDate.of(2026, 10, 31), LocalDate.of(2027, 1, 30)), "Cantine");
        // Fin de mois : le jour revient au 31 quand le mois en a un, sans glisser.
        assertThat(l).extracting(FraisScolarite::getEcheance)
                .containsExactly(LocalDate.of(2026, 10, 31), LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 31));
        assertThat(l.get(0).getLibelle()).isEqualTo("Cantine - octobre 2026");
        assertThat(ScolariteService.echeancesDe(abonnement(false, LocalDate.of(2026, 10, 1), LocalDate.of(2027, 6, 30)), "Bus")).hasSize(1);
        assertThat(ScolariteService.echeancier(l, BigDecimal.ZERO, new BigDecimal("15000"), LocalDate.of(2026, 12, 5)).enRetard())
                .isEqualByComparingTo("15000");
    }

    @Test
    void unePieceDeguiseeEstRefusee() {
        assertThatCode(() -> PreinscriptionService.verifierPiece(new MockMultipartFile("p", "acte.pdf", null, "%PDF-1.7".getBytes())))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> PreinscriptionService.verifierPiece(new MockMultipartFile("p", "acte.pdf", null, "<html>".getBytes())))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> PreinscriptionService.verifierPiece(new MockMultipartFile("p", "virus.exe", null, "%PDF".getBytes())))
                .isInstanceOf(BusinessException.class);
    }
}
