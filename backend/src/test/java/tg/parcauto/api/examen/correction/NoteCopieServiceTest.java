package tg.parcauto.api.examen.correction;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.Question;
import tg.parcauto.api.examen.passation.Copie;
import tg.parcauto.api.examen.passation.EtatCorrection;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class NoteCopieServiceTest {

    private final CorrectionRepository corrections = mock(CorrectionRepository.class);
    private final ListeCorrectionService listes = mock(ListeCorrectionService.class);
    private final NoteCopieService service = new NoteCopieService(corrections, listes);
    private final Copie copie = new Copie();
    private final Examen examen = new Examen();
    private final Question question = new Question();

    @BeforeEach
    void preparer() {
        copie.setId(1L);
        examen.setId(2L);
        examen.setDoubleCorrection(true);
        question.setId(9L);
        question.setPoints(BigDecimal.TEN);
        when(listes.totalPoints(2L)).thenReturn(BigDecimal.TEN);
    }

    @Test
    @DisplayName("Double correction : la note est la moyenne des deux quand elles sont proches")
    void moyenne() {
        recalculer(correction(1, "6"), correction(2, "7"));

        assertThat(copie.getEtatCorrection()).isEqualTo(EtatCorrection.CORRIGEE);
        assertThat(copie.getNote()).isEqualByComparingTo("13");
    }

    @Test
    @DisplayName("Double correction trop ecartee : arbitrage, puis la note de l'arbitre")
    void arbitrage() {
        recalculer(correction(1, "3"), correction(2, "8"));
        assertThat(copie.getEtatCorrection()).isEqualTo(EtatCorrection.ARBITRAGE);
        assertThat(copie.getNote()).isNull();

        recalculer(correction(1, "3"), correction(2, "8"), correction(3, "5"));
        assertThat(copie.getNote()).isEqualByComparingTo("10");
    }

    private void recalculer(Correction... liste) {
        when(corrections.findByCopieIdOrderByTourAsc(1L)).thenReturn(List.of(liste));
        service.recalculer(copie, examen, List.of(question), Map.of());
    }

    private static Correction correction(int tour, String points) {
        Correction c = new Correction();
        c.setTour(tour);
        c.setTerminee(true);
        c.setTotal(new BigDecimal(points));
        c.setPoints("{\"9\":{\"points\":" + points + "}}");
        return c;
    }
}
