package tg.parcauto.api.finance.depense;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tg.parcauto.api.common.BusinessException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ValidationDepenseServiceTest {

    private final ReglementFournisseurParcRepository reglements = mock(ReglementFournisseurParcRepository.class);
    private final DepenseService depenses = mock(DepenseService.class);
    private final ValidationDepenseService service = new ValidationDepenseService(mock(DepenseRepository.class),
            reglements, new com.fasterxml.jackson.databind.ObjectMapper(), depenses);

    @Test
    @DisplayName("Refuser une depense annule l'acompte saisi avec elle, et ne se fait qu'une fois")
    void refus() {
        Depense d = new Depense();
        d.setNumero("DEP-1");
        d.setStatut(StatutDepense.ATTENTE_ADMIN);
        ReglementFournisseurParc acompte = new ReglementFournisseurParc();
        acompte.setStatut(ReglementFournisseurParc.Statut.VALIDE);
        when(depenses.charger(1L)).thenReturn(d);
        when(reglements.findByDepenseIdOrderByDateReglementAscIdAsc(1L)).thenReturn(List.of(acompte));

        service.refuser(1L, " Doublon ");

        assertThat(d.getStatut()).isEqualTo(StatutDepense.REFUSEE);
        assertThat(d.getMotifRefus()).isEqualTo("Doublon");
        assertThat(acompte.getStatut()).isEqualTo(ReglementFournisseurParc.Statut.ANNULE);
        assertThatThrownBy(() -> service.valider(1L)).isInstanceOf(BusinessException.class);
    }
}
