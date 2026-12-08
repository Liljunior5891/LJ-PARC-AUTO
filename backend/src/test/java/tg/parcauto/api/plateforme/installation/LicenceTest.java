package tg.parcauto.api.plateforme.installation;

import org.junit.jupiter.api.Test;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.LocalDate;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LicenceTest {

    private static final String CONTENU = """
            {"v":1,"numero":"LIC-2026-001","client":"Quincaillerie Dupont",
             "modules":["POINT_DE_VENTE:materiaux","PRESENCE"],"emiseLe":"2026-12-08","valableJusqu":"2027-12-31"}""";

    private static KeyPair cles() throws Exception {
        return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    }

    private static String publique(KeyPair cles) {
        return Base64.getEncoder().encodeToString(cles.getPublic().getEncoded());
    }

    private static String signer(KeyPair cles, String json) throws Exception {
        String corps = Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        Signature s = Signature.getInstance("Ed25519");
        s.initSign(cles.getPrivate());
        s.update(corps.getBytes(StandardCharsets.US_ASCII));
        return "# Licence Nova\n# Client : Quincaillerie Dupont\nNOVA1." + corps + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(s.sign()) + "\n";
    }

    @Test
    void lit_une_licence_signee() throws Exception {
        KeyPair cles = cles();
        Licence l = Licence.lire(signer(cles, CONTENU), publique(cles));
        assertThat(l.numero()).isEqualTo("LIC-2026-001");
        assertThat(l.client()).isEqualTo("Quincaillerie Dupont");
        assertThat(l.modules()).containsEntry(ModuleApplicatif.POINT_DE_VENTE, "MATERIAUX")
                .containsEntry(ModuleApplicatif.PRESENCE, null).hasSize(2);
        assertThat(l.valableJusqu()).isEqualTo(LocalDate.of(2027, 12, 31));
    }

    @Test
    void licence_sans_fin() throws Exception {
        KeyPair cles = cles();
        Licence l = Licence.lire(signer(cles, CONTENU.replace("\"2027-12-31\"", "null")), publique(cles));
        assertThat(l.valableJusqu()).isNull();
    }

    @Test
    void refuse_une_licence_retouchee() throws Exception {
        KeyPair cles = cles();
        String texte = signer(cles, CONTENU);
        // Le client allonge sa licence : le contenu ne correspond plus a la signature.
        String corps = texte.lines().filter(x -> x.startsWith("NOVA1.")).findFirst().orElseThrow().split("\\.")[1];
        String autre = Base64.getUrlEncoder().withoutPadding().encodeToString(
                CONTENU.replace("2027", "2099").getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> Licence.lire(texte.replace(corps, autre), publique(cles)))
                .isInstanceOf(Licence.LicenceInvalide.class).hasMessageContaining("signature");
    }

    @Test
    void refuse_une_licence_signee_par_une_autre_cle() throws Exception {
        String texte = signer(cles(), CONTENU);
        assertThatThrownBy(() -> Licence.lire(texte, publique(cles())))
                .isInstanceOf(Licence.LicenceInvalide.class).hasMessageContaining("signature");
    }

    @Test
    void refuse_un_fichier_sans_licence() {
        assertThatThrownBy(() -> Licence.lire("# rien\n"))
                .isInstanceOf(Licence.LicenceInvalide.class).hasMessageContaining("absente");
    }

    @Test
    void la_cle_de_l_editeur_verifie_une_licence_emise_par_l_outil() throws Exception {
        // Licence emise par outils/licences/generer-licence.mjs avec la vraie cle privee :
        // garantit que l'outil Node et la verification Java s'accordent.
        String fichier = System.getProperty("licence.exemple");
        if (fichier == null) {
            return;
        }
        Licence l = Licence.lire(java.nio.file.Files.readString(java.nio.file.Path.of(fichier)));
        assertThat(l.numero()).startsWith("LIC-");
    }
}
