package tg.parcauto.api.examen.passation;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChiffrementHorsLigneTest {

    @Test
    void leSujetNeSOuvreQuAvecLeCodeDeDepart() throws Exception {
        String code = ChiffrementHorsLigne.code();
        byte[] sel = ChiffrementHorsLigne.aleatoire(16);
        byte[] chiffre = ChiffrementHorsLigne.chiffrer(ChiffrementHorsLigne.deriver(code, sel), "sujet".getBytes(StandardCharsets.UTF_8));
        // Saisie avec tiret et minuscules : meme cle.
        String saisi = code.substring(0, 5).toLowerCase() + "-" + code.substring(5);
        assertThat(new String(ChiffrementHorsLigne.dechiffrer(ChiffrementHorsLigne.deriver(saisi, sel), chiffre), StandardCharsets.UTF_8))
                .isEqualTo("sujet");
        assertThatThrownBy(() -> ChiffrementHorsLigne.dechiffrer(ChiffrementHorsLigne.deriver("AAAAAAAAAA", sel), chiffre))
                .isInstanceOf(java.security.GeneralSecurityException.class);
    }

    @Test
    void codesLisiblesEtSignaturesVerifiees() {
        String code = ChiffrementHorsLigne.code();
        assertThat(code).hasSize(10).matches("[A-HJ-NP-Z2-9]{10}");
        byte[] secret = ChiffrementHorsLigne.aleatoire(32);
        String preuve = ChiffrementHorsLigne.signer(secret, HorsLigneService.messageDepart(45L, 7L));
        assertThat(ChiffrementHorsLigne.signatureValide(secret, HorsLigneService.messageDepart(45L, 7L), preuve)).isTrue();
        assertThat(ChiffrementHorsLigne.signatureValide(secret, HorsLigneService.messageDepart(45L, 8L), preuve)).isFalse();
        assertThat(ChiffrementHorsLigne.signatureValide(secret, HorsLigneService.messageDepart(45L, 7L), null)).isFalse();
    }

    @Test
    void pinDeSalleStableEtPropreAChaqueEleve() {
        String jeton = ChiffrementHorsLigne.b64(ChiffrementHorsLigne.aleatoire(32));
        assertThat(KitSalleService.pin(jeton, 52L)).matches("\\d{6}").isEqualTo(KitSalleService.pin(jeton, 52L));
        assertThat(KitSalleService.pin(jeton, 52L)).isNotEqualTo(KitSalleService.pin(jeton, 54L));
        assertThat(KitSalleService.pin("autre-jeton", 52L)).isNotEqualTo(KitSalleService.pin(jeton, 52L));
    }
}
