package tg.parcauto.api.comptabilite;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tg.parcauto.api.common.BusinessException;

import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ClotureComptaServiceTest {

    private final YearMonth courant = YearMonth.now(SourcesComptables.FUSEAU);
    private final MoteurComptable moteur = mock(MoteurComptable.class);
    private final ClotureComptaRepository clotures = mock(ClotureComptaRepository.class);
    private final ClotureComptaService service =
            new ClotureComptaService(moteur, clotures, mock(EcritureComptableRepository.class));

    @Test
    @DisplayName("Les mois se cloturent dans l'ordre, et jamais le mois en cours")
    void ordreDesClotures() {
        ReglageCompta reglage = new ReglageCompta();
        reglage.setDateDebut(courant.minusMonths(3).atDay(1));
        when(moteur.reglage()).thenReturn(reglage);

        assertThatThrownBy(() -> service.cloturer(courant)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.cloturer(courant.minusMonths(1)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("Cloturez d'abord " + courant.minusMonths(2));
        verify(clotures, never()).save(any());

        when(clotures.existsByMois(courant.minusMonths(2).toString())).thenReturn(true);
        service.cloturer(courant.minusMonths(1));
        verify(clotures).save(any());
    }

    @Test
    @DisplayName("Aucune ecriture n'entre dans un mois cloture")
    void moisCloture() {
        when(clotures.existsByMois(courant.minusMonths(1).toString())).thenReturn(true);

        assertThatThrownBy(() -> service.exigerOuvert(courant.minusMonths(1).atDay(15)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("cloture");
        assertThatCode(() -> service.exigerOuvert(courant.atDay(1))).doesNotThrowAnyException();
    }
}
