package tg.parcauto.api.examen.epreuve;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RenduReponseTest {

    private static JsonNode json(String s) {
        return ContenuQuestion.lire(s);
    }

    @Test
    void qcmEnClair() {
        JsonNode d = json("{\"choix\":[{\"id\":\"a\",\"texte\":\"Lome\"},{\"id\":\"b\",\"texte\":\"Kara\"}],\"bonnes\":[\"a\"]}");
        assertThat(RenduReponse.eleve(TypeQuestion.QCM_UNIQUE, d, json("\"b\""), null)).isEqualTo("Kara");
        assertThat(RenduReponse.attendue(TypeQuestion.QCM_UNIQUE, d)).isEqualTo("Lome");
    }

    @Test
    void appariementEtOrdre() {
        JsonNode d = json("{\"paires\":[{\"id\":\"1\",\"gauche\":\"Togo\",\"droite\":\"Lome\"},{\"id\":\"2\",\"gauche\":\"Benin\",\"droite\":\"Porto-Novo\"}]}");
        assertThat(RenduReponse.eleve(TypeQuestion.APPARIEMENT, d, json("{\"1\":\"2\"}"), null))
                .isEqualTo("Togo → Porto-Novo ; Benin → —");
        JsonNode o = json("{\"elements\":[{\"id\":\"x\",\"texte\":\"un\"},{\"id\":\"y\",\"texte\":\"deux\"}]}");
        assertThat(RenduReponse.eleve(TypeQuestion.ORDRE, o, json("[\"y\",\"x\"]"), null)).isEqualTo("deux → un");
        assertThat(RenduReponse.attendue(TypeQuestion.ORDRE, o)).isEqualTo("un → deux");
    }

    @Test
    void sansReponseEtFichier() {
        assertThat(RenduReponse.eleve(TypeQuestion.REDACTION, json("{}"), null, null)).isNull();
        assertThat(RenduReponse.eleve(TypeQuestion.REDACTION, json("{}"), json("\"  \""), null)).isNull();
        assertThat(RenduReponse.eleve(TypeQuestion.FICHIER, json("{}"), null, "devoir.pdf")).isEqualTo("Fichier remis : devoir.pdf");
        assertThat(RenduReponse.attendue(TypeQuestion.REDACTION, json("{}"))).isNull();
    }

    @Test
    void numeriqueAvecUniteEtTolerance() {
        JsonNode d = json("{\"valeur\":3.14,\"tolerance\":0.01,\"unite\":\"cm\"}");
        assertThat(RenduReponse.eleve(TypeQuestion.NUMERIQUE, d, json("\"3,14\""), null)).isEqualTo("3,14 cm");
        assertThat(RenduReponse.attendue(TypeQuestion.NUMERIQUE, d)).isEqualTo("3.14 cm (± 0.01)");
    }
}
