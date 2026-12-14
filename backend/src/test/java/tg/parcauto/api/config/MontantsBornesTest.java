package tg.parcauto.api.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MontantsBornesTest {

    private final ObjectMapper json = new ObjectMapper().registerModule(new MontantsBornes().montantsBornesModule());

    record Prix(BigDecimal prix) {
    }

    @Test
    void troisDecimalesDePlusSontArrondiesPasRefusees() throws Exception {
        assertThat(json.readValue("{\"prix\":1629.6296296296}", Prix.class).prix()).isEqualByComparingTo("1629.62963");
        assertThat(json.readValue("{\"prix\":\"1629.6296296296\"}", Prix.class).prix()).isEqualByComparingTo("1629.62963");
    }

    @Test
    void lesExposantsGeantsRestentRefuses() {
        assertThatThrownBy(() -> json.readValue("{\"prix\":1E-999999999}", Prix.class)).isInstanceOf(InvalidFormatException.class);
        assertThatThrownBy(() -> json.readValue("{\"prix\":1E+999999999}", Prix.class)).isInstanceOf(InvalidFormatException.class);
    }
}
