package tg.parcauto.api.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class MessagesErreurTest {

    record Article(@NotBlank String nom, @PositiveOrZero BigDecimal prixAchat, @Size(max = 3) String codeBarres,
                   @Email String email, @Size(max = 5, message = "photo trop lourde") String image, LocalDate dateEntree) {
    }

    private final Validator validateur = Validation.buildDefaultValidatorFactory().getValidator();

    private String probleme(Article a, String champ) {
        return validateur.validate(a).stream().filter(v -> v.getPropertyPath().toString().equals(champ))
                .map(MessagesErreur::probleme).findFirst().orElseThrow();
    }

    @Test
    void libellesDesChampsEnFrancais() {
        assertThat(MessagesErreur.libelleChamp("prixAchat")).isEqualTo("Prix d'achat");
        assertThat(MessagesErreur.libelleChamp("categorieId")).isEqualTo("Catégorie");
        assertThat(MessagesErreur.libelleChamp("lignes[2].quantite")).isEqualTo("Ligne 3 : quantité");
        assertThat(MessagesErreur.libelleChamp("codeBarres")).isEqualTo("Code-barres");
        assertThat(MessagesErreur.motsBase("pdv_ligne_vente")).isEqualTo("ligne vente");
    }

    @Test
    void contraintesTraduitesEtMessagesPropresGardes() {
        Article a = new Article(" ", new BigDecimal("-1"), "12345", "pas-un-mail", "123456789", null);
        assertThat(probleme(a, "nom")).isEqualTo("obligatoire, à remplir");
        assertThat(probleme(a, "prixAchat")).isEqualTo("ne peut pas être négatif");
        assertThat(probleme(a, "codeBarres")).isEqualTo("au plus 3 caractères (actuellement 5)");
        assertThat(probleme(a, "email")).startsWith("adresse e-mail non valide");
        assertThat(probleme(a, "image")).isEqualTo("photo trop lourde");
    }

    @Test
    void valeurIllisibleNommeLeChamp() {
        ObjectMapper json = new ObjectMapper().findAndRegisterModules();
        Exception nombre = attraper(() -> json.readValue("{\"prixAchat\":\"abc\"}", Article.class));
        assertThat(MessagesErreur.valeurIllisible(nombre)).startsWith("Prix d'achat : nombre attendu");
        Exception date = attraper(() -> json.readValue("{\"dateEntree\":\"32/13/2026\"}", Article.class));
        assertThat(MessagesErreur.valeurIllisible(date)).startsWith("Date entrée : date ou heure non valide");
        assertThat(MessagesErreur.valeurIllisible(attraper(() -> json.readValue("{nom", Article.class))))
                .startsWith("Les données envoyées sont illisibles");
    }

    @Test
    void refusDeLaBaseExpliques() {
        assertThat(ContraintesBase.message(pg("23505", "ERROR: duplicate key value violates unique constraint \"ux\"\n  Detail: Key (entreprise_id, code)=(4, ABC) already exists.")))
                .isEqualTo("« code » : la valeur « ABC » existe déjà. Choisissez-en une autre ou modifiez l'élément existant.");
        assertThat(ContraintesBase.message(pg("23503", "ERROR: update or delete violates foreign key\n  Detail: Key (id)=(9) is still referenced from table \"pdv_ligne_vente\".")))
                .startsWith("Suppression impossible : cet élément est encore utilisé dans « ligne vente »");
        assertThat(ContraintesBase.message(pg("23503", "ERROR: insert violates foreign key\n  Detail: Key (categorie_id)=(9) is not present in table \"pdv_categorie\".")))
                .startsWith("« catégorie » : l'élément choisi n'existe plus");
        assertThat(ContraintesBase.message(pg("23502", "ERROR: null value in column \"telephone\" of relation \"client\" violates not-null constraint"))).startsWith("« téléphone » est obligatoire");
    }

    private static DataIntegrityViolationException pg(String etat, String message) {
        return new DataIntegrityViolationException("x", new java.sql.SQLException(message, etat));
    }

    private static Exception attraper(org.junit.jupiter.api.function.Executable e) {
        try {
            e.execute();
        } catch (Throwable t) {
            return (Exception) t;
        }
        throw new AssertionError("pas d'erreur");
    }
}
