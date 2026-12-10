package tg.parcauto.api.examen.epreuve;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import tg.parcauto.api.common.BusinessException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContenuQuestionTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final BigDecimal QUATRE = BigDecimal.valueOf(4);

    private static JsonNode j(String json) throws Exception {
        return JSON.readTree(json.replace('\'', '"'));
    }

    private static JsonNode valide(TypeQuestion type, String json) throws Exception {
        return ContenuQuestion.lire(ContenuQuestion.valider(type, j(json)));
    }

    private static BigDecimal note(TypeQuestion type, JsonNode d, String reponse) throws Exception {
        return ContenuQuestion.corriger(type, d, reponse == null ? null : j(reponse), QUATRE);
    }

    @Test
    void choixEnImages() throws Exception {
        java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(4, 4, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", png);
        String image = "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(png.toByteArray());
        JsonNode d = valide(TypeQuestion.QCM_MULTIPLE, "{'choix':[{'id':'a','texte':'','image':'" + image
                + "'},{'id':'b','texte':'Chat','image':'" + image + "'},{'id':'c','texte':'Chien'}],'bonnes':['a','b']}");
        assertThat(d.get("choix").get(0).get("image").asText()).isEqualTo(image);
        assertThat(d.get("choix").get(2).has("image")).isFalse();
        JsonNode eleve = ContenuQuestion.pourEleve(TypeQuestion.QCM_MULTIPLE, d, List.of("c", "a", "b"));
        assertThat(eleve.get("choix").get(1).get("image").asText()).isEqualTo(image);
        assertThat(RenduReponse.eleve(TypeQuestion.QCM_MULTIPLE, d, j("['a','c']"), null)).contains("Image A").contains("Chien");

        assertThatThrownBy(() -> valide(TypeQuestion.QCM_UNIQUE, "{'choix':[{'id':'a','texte':''},{'id':'b','texte':'x'}],'bonnes':['a']}"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("vide");
        assertThatThrownBy(() -> valide(TypeQuestion.QCM_UNIQUE, "{'choix':[{'id':'a','texte':'','image':'data:image/svg+xml;base64,PHN2Zz4='},{'id':'b','texte':'x'}],'bonnes':['a']}"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("PNG ou JPEG");
        assertThatThrownBy(() -> valide(TypeQuestion.QCM_UNIQUE, "{'choix':[{'id':'a','texte':'','image':'data:image/png;base64,AAAA'},{'id':'b','texte':'x'}],'bonnes':['a']}"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void qcmUniqueCorrigeEtNeLaissePasVoirLaBonneReponse() throws Exception {
        JsonNode d = valide(TypeQuestion.QCM_UNIQUE,
                "{'choix':[{'id':'a','texte':'Lome'},{'id':'b','texte':'Kara'}],'bonnes':['a']}");
        assertThat(note(TypeQuestion.QCM_UNIQUE, d, "'a'")).isEqualByComparingTo("4");
        assertThat(note(TypeQuestion.QCM_UNIQUE, d, "'b'")).isEqualByComparingTo("0");
        assertThat(note(TypeQuestion.QCM_UNIQUE, d, null)).isEqualByComparingTo("0");
        JsonNode eleve = ContenuQuestion.pourEleve(TypeQuestion.QCM_UNIQUE, d, List.of("b", "a"));
        assertThat(eleve.has("bonnes")).isFalse();
        assertThat(eleve.get("choix").get(0).get("id").asText()).isEqualTo("b");
    }

    @Test
    void qcmMultipleToutOuRienEtPartiel() throws Exception {
        String choix = "'choix':[{'id':'a','texte':'2'},{'id':'b','texte':'3'},{'id':'c','texte':'4'}],'bonnes':['a','b']";
        JsonNode strict = valide(TypeQuestion.QCM_MULTIPLE, "{" + choix + "}");
        assertThat(note(TypeQuestion.QCM_MULTIPLE, strict, "['b','a']")).isEqualByComparingTo("4");
        assertThat(note(TypeQuestion.QCM_MULTIPLE, strict, "['a']")).isEqualByComparingTo("0");
        JsonNode partiel = valide(TypeQuestion.QCM_MULTIPLE, "{" + choix + ",'partiel':true}");
        assertThat(note(TypeQuestion.QCM_MULTIPLE, partiel, "['a']")).isEqualByComparingTo("2");
        // Une bonne et une mauvaise case se compensent ; jamais en dessous de zero.
        assertThat(note(TypeQuestion.QCM_MULTIPLE, partiel, "['a','c']")).isEqualByComparingTo("0");
        assertThat(note(TypeQuestion.QCM_MULTIPLE, partiel, "['c']")).isEqualByComparingTo("0");
    }

    @Test
    void reponseCourteIgnoreCasseAccentsEtEspaces() throws Exception {
        JsonNode d = valide(TypeQuestion.REPONSE_COURTE, "{'acceptees':['Eléphant']}");
        assertThat(note(TypeQuestion.REPONSE_COURTE, d, "'  elephant '")).isEqualByComparingTo("4");
        assertThat(note(TypeQuestion.REPONSE_COURTE, d, "'girafe'")).isEqualByComparingTo("0");
        JsonNode sensible = valide(TypeQuestion.REPONSE_COURTE, "{'acceptees':['NaCl'],'sensibleCasse':true}");
        assertThat(note(TypeQuestion.REPONSE_COURTE, sensible, "'nacl'")).isEqualByComparingTo("0");
        assertThat(ContenuQuestion.pourEleve(TypeQuestion.REPONSE_COURTE, d, null).has("acceptees")).isFalse();
    }

    @Test
    void numeriqueAvecToleranceEtVirgule() throws Exception {
        JsonNode d = valide(TypeQuestion.NUMERIQUE, "{'valeur':3.14,'tolerance':0.01,'unite':'cm'}");
        assertThat(note(TypeQuestion.NUMERIQUE, d, "'3,15'")).isEqualByComparingTo("4");
        assertThat(note(TypeQuestion.NUMERIQUE, d, "3.2")).isEqualByComparingTo("0");
        assertThat(note(TypeQuestion.NUMERIQUE, d, "'abc'")).isEqualByComparingTo("0");
        JsonNode eleve = ContenuQuestion.pourEleve(TypeQuestion.NUMERIQUE, d, null);
        assertThat(eleve.has("valeur")).isFalse();
        assertThat(eleve.get("unite").asText()).isEqualTo("cm");
    }

    @Test
    void appariementProportionnel() throws Exception {
        JsonNode d = valide(TypeQuestion.APPARIEMENT, "{'paires':[{'id':'1','gauche':'Togo','droite':'Lome'},"
                + "{'id':'2','gauche':'Benin','droite':'Porto-Novo'}]}");
        assertThat(note(TypeQuestion.APPARIEMENT, d, "{'1':'1','2':'2'}")).isEqualByComparingTo("4");
        assertThat(note(TypeQuestion.APPARIEMENT, d, "{'1':'1','2':'1'}")).isEqualByComparingTo("2");
    }

    @Test
    void ordreToujoursMelangeEtToutOuRien() throws Exception {
        JsonNode d = valide(TypeQuestion.ORDRE, "{'elements':[{'id':'a','texte':'1'},{'id':'b','texte':'2'},{'id':'c','texte':'3'}]}");
        List<String> ordre = ContenuQuestion.ordre(TypeQuestion.ORDRE, d, false, new Random(7));
        assertThat(ordre).containsExactlyInAnyOrder("a", "b", "c").isNotEqualTo(List.of("a", "b", "c"));
        assertThat(note(TypeQuestion.ORDRE, d, "['a','b','c']")).isEqualByComparingTo("4");
        assertThat(note(TypeQuestion.ORDRE, d, "['b','a','c']")).isEqualByComparingTo("0");
    }

    @Test
    void texteATrous() throws Exception {
        JsonNode d = valide(TypeQuestion.TEXTE_A_TROUS,
                "{'texte':'La capitale du Togo est [[1]] et celle du Ghana est [[2]].',"
                        + "'trous':[{'id':'1','acceptees':['Lome','Lomé']},{'id':'2','acceptees':['Accra']}]}");
        assertThat(note(TypeQuestion.TEXTE_A_TROUS, d, "{'1':'lomé','2':'Accra'}")).isEqualByComparingTo("4");
        assertThat(note(TypeQuestion.TEXTE_A_TROUS, d, "{'1':'Lome'}")).isEqualByComparingTo("2");
        assertThat(ContenuQuestion.pourEleve(TypeQuestion.TEXTE_A_TROUS, d, null).toString()).doesNotContain("Accra");
    }

    @Test
    void redactionEtFichierSeCorrigentALaMain() throws Exception {
        JsonNode d = valide(TypeQuestion.REDACTION, "{'motsMax':300}");
        assertThat(note(TypeQuestion.REDACTION, d, "'Mon texte'")).isNull();
    }

    @Test
    void reglagesIncoherentsRefuses() {
        assertThatThrownBy(() -> valide(TypeQuestion.QCM_UNIQUE,
                "{'choix':[{'id':'a','texte':'x'},{'id':'b','texte':'y'}],'bonnes':['a','b']}"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> valide(TypeQuestion.QCM_UNIQUE,
                "{'choix':[{'id':'a','texte':'x'},{'id':'b','texte':'y'}],'bonnes':['z']}"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> valide(TypeQuestion.TEXTE_A_TROUS, "{'texte':'pas de trou','trous':[]}"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> valide(TypeQuestion.VRAI_FAUX, "{}")).isInstanceOf(BusinessException.class);
    }
}
