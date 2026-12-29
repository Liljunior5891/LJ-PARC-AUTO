package tg.parcauto.api.ecole;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tg.parcauto.api.common.BusinessException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AnnulationInscriptionTest {

    @Mock
    private InscriptionEcoleRepository inscriptions;
    @Mock
    private PaiementEcoleEnLigneRepository paiementsEnLigne;
    @InjectMocks
    private ScolariteService service;

    @Test
    void refuseePendantQuUnParentPaie() {
        InscriptionEcole i = new InscriptionEcole();
        when(inscriptions.verrouiller(4L)).thenReturn(Optional.of(i));
        when(paiementsEnLigne.existsByInscriptionIdAndStatut(4L, "ATTENTE")).thenReturn(true);
        assertThatThrownBy(() -> service.annuler(4L)).isInstanceOf(BusinessException.class).hasMessageContaining("mobile money");
        assertThat(i.getStatut()).isNotEqualTo("ANNULEE");
    }
}
