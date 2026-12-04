package tg.parcauto.api.parametrage;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Echanges de l'ecran de parametrage. */
public final class SocieteDto {

    private SocieteDto() {
    }

    public record Reponse(
            String nom,
            String sigle,
            String formeJuridique,
            String adresse,
            String ville,
            String pays,
            String telephone,
            String email,
            String siteWeb,
            String nif,
            String rccm,
            String banque,
            String compteBancaire,
            String mentionsFacture,
            java.math.BigDecimal tauxTva,
            /** Logo pret a etre affiche : « data:image/png;base64,... ». */
            String logo,
            /** Format des documents imprimes : A4 ou A5. */
            String formatDocuments,
            /** Modele des factures et documents clients : CLASSIQUE ou MODERNE. */
            String modeleFacture) {
    }

    public record Requete(
            @NotBlank @Size(max = 150) String nom,
            @Size(max = 60) String sigle,
            @Size(max = 60) String formeJuridique,
            @Size(max = 255) String adresse,
            @Size(max = 100) String ville,
            @Size(max = 100) String pays,
            @Size(max = 40) String telephone,
            @Email @Size(max = 150) String email,
            @Size(max = 150) String siteWeb,
            @Size(max = 60) String nif,
            @Size(max = 60) String rccm,
            @Size(max = 120) String banque,
            @Size(max = 60) String compteBancaire,
            @Size(max = 500) String mentionsFacture,
            @NotNull @DecimalMin("0") @DecimalMax("100") java.math.BigDecimal tauxTva,
            /** A4 ou A5 ; absent : le format actuel est garde. */
            @jakarta.validation.constraints.Pattern(regexp = "A4|A5", message = "A4 ou A5") String formatDocuments,
            /** CLASSIQUE ou MODERNE ; absent : le modele actuel est garde. */
            @jakarta.validation.constraints.Pattern(regexp = "CLASSIQUE|MODERNE", message = "CLASSIQUE ou MODERNE")
            String modeleFacture) {
    }
}
