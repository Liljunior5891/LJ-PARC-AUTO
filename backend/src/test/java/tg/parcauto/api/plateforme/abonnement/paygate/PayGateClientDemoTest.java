package tg.parcauto.api.plateforme.abonnement.paygate;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PayGateClientDemoTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    // Port ferme : un appel qui partirait vraiment donnerait « injoignable ».
    private final PayGateClient client = new PayGateClient("cle", "http://127.0.0.1:9", jdbc);

    @AfterEach
    void effacer() {
        ContexteEntreprise.effacer();
    }

    private void demander() {
        client.demanderPaiement("90000000", 1000, "X1", PayGateClient.TMONEY, "essai");
    }

    @Test
    void la_demo_ne_paie_jamais_et_les_autres_oui() {
        when(jdbc.queryForList(anyString(), eq(Integer.class), eq(7L))).thenReturn(List.of(1));
        when(jdbc.queryForList(anyString(), eq(Integer.class), eq(8L))).thenReturn(List.of());

        ContexteEntreprise.definir(7L);
        assertThatThrownBy(this::demander).isInstanceOf(BusinessException.class).hasMessageContaining("demonstration");

        ContexteEntreprise.definir(8L);
        assertThatThrownBy(this::demander).isInstanceOf(BusinessException.class).hasMessageContaining("injoignable");
    }
}
