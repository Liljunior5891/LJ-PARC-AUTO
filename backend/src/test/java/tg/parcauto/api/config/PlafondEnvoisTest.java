package tg.parcauto.api.config;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class PlafondEnvoisTest {

    @ParameterizedTest
    @CsvSource({
            "/api/pdv/ventes, application/json, 11, 413",
            "/api/finance/depenses/1/justificatif, multipart/form-data, 15, 200",
            "/api/finance/depenses/1/justificatif, multipart/form-data, 17, 413",
            "/api/public/ecole/etablissements/ABC/preinscription, multipart/form-data, 25, 200",
            "/api/public/ecole/etablissements/ABC/preinscription, multipart/form-data, 27, 413",
            "/api/examen/salle/paquets, multipart/form-data, 60, 200",
            "/api/examen/examens/12/copies-hors-ligne, multipart/form-data, 60, 200",
            "/api/pdv/rapports/import/produits, multipart/form-data, 66, 413"})
    void chaqueEnvoiASonPlafond(String uri, String type, int mo, int statut) throws Exception {
        MockHttpServletRequest requete = new MockHttpServletRequest("POST", uri) {
            @Override
            public long getContentLengthLong() {
                return mo * 1024L * 1024;
            }
        };
        requete.setContentType(type);
        MockHttpServletResponse reponse = new MockHttpServletResponse();
        new PlafondEnvois().doFilter(requete, reponse, new MockFilterChain());
        assertThat(reponse.getStatus()).isEqualTo(statut);
    }
}
