package tg.parcauto.api.pointdevente.catalogue;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public final class CatalogueDto {

    /** Une photo reduite a 480 pixels pese moins de 100 Ko ; la limite laisse de la marge. */
    public static final int PHOTO_MAX = 400_000;

    private CatalogueDto() {
    }

    public record CategorieRequete(
            @NotBlank @Size(max = 80) String nom,
            @Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "couleur au format #rrggbb") String couleur,
            Integer ordre,
            Boolean actif,
            PostePreparation poste,
            @Size(max = 16) String icone) {
    }

    public record CategorieReponse(Long id, String nom, String couleur, int ordre, boolean actif,
                                   PostePreparation poste, String posteLibelle, String icone) {

        public static CategorieReponse de(Categorie c) {
            return new CategorieReponse(c.getId(), c.getNom(), c.getCouleur(), c.getOrdre(), c.isActif(),
                    c.getPoste(), c.getPoste().getLibelle(), c.getIcone());
        }
    }

    public record ArticleRequete(
            @Size(max = 40) String code,
            @Size(max = 60) String codeBarres,
            @NotBlank @Size(max = 150) String nom,
            Long categorieId,
            @NotNull @PositiveOrZero BigDecimal prixVente,
            @PositiveOrZero BigDecimal prixAchat,
            @Size(max = 20) String unite,
            Boolean suiviStock,
            /** Stock d'ouverture, a la creation seulement : il genere une entree de stock. */
            @PositiveOrZero BigDecimal stockInitial,
            @PositiveOrZero BigDecimal seuilAlerte,
            Boolean actif,
            /** Photo en data URL ; nulle ou vide, l'article n'a pas de photo. */
            @Size(max = PHOTO_MAX) @Pattern(regexp = "^data:image/(jpeg|png|webp);base64,[A-Za-z0-9+/=]+$",
                    message = "photo au format JPEG, PNG ou WebP") String image,
            /** Ingredient de recette, jamais vendu ; nul : inchange. */
            Boolean ingredient) {

        public ArticleRequete(String code, String codeBarres, String nom, Long categorieId, BigDecimal prixVente,
                              BigDecimal prixAchat, String unite, Boolean suiviStock, BigDecimal stockInitial,
                              BigDecimal seuilAlerte, Boolean actif, String image) {
            this(code, codeBarres, nom, categorieId, prixVente, prixAchat, unite, suiviStock, stockInitial,
                    seuilAlerte, actif, image, null);
        }
    }

    public record ArticleReponse(
            Long id,
            String code,
            String codeBarres,
            String nom,
            Long categorieId,
            String categorieNom,
            String categorieCouleur,
            BigDecimal prixVente,
            BigDecimal prixAchat,
            String unite,
            boolean suiviStock,
            BigDecimal stockActuel,
            BigDecimal seuilAlerte,
            boolean stockBas,
            boolean actif,
            String image,
            String categorieIcone,
            /** Vendu mais pas encore remis au client ; le disponible en est deduit. */
            BigDecimal stockReserve,
            BigDecimal stockDisponible,
            boolean ingredient,
            /** Plat dont le stock et le cout viennent de sa recette. */
            boolean recette) {

        public static ArticleReponse de(Article a) {
            return de(a, gestionnaire());
        }

        /**
         * Ecran de caisse : jamais de prix d'achat, meme pour le gerant. Ce catalogue est garde
         * sur l'appareil pour vendre hors ligne et y resterait apres la deconnexion.
         */
        public static ArticleReponse pourCaisse(Article a) {
            return de(a, false);
        }

        private static ArticleReponse de(Article a, boolean avecPrixAchat) {
            Categorie c = a.getCategorie();
            return new ArticleReponse(
                    a.getId(), a.getCode(), a.getCodeBarres(), a.getNom(),
                    c == null ? null : c.getId(), c == null ? null : c.getNom(), c == null ? null : c.getCouleur(),
                    // Prix d'achat (donc la marge) : reserve au gerant et a l'administrateur.
                    a.getPrixVente(), avecPrixAchat ? a.getPrixAchat() : null, a.getUnite(), a.isSuiviStock(),
                    a.getStockActuel(), a.getSeuilAlerte(), a.stockBas(), a.isActif(),
                    a.getImage(), c == null ? null : c.getIcone(), a.getStockReserve(), a.stockDisponible(),
                    a.isIngredient(), a.isRecette());
        }
    }

    /** Vrai si la personne connectee est gerant ou administrateur. */
    public static boolean gestionnaire() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a ->
                "ROLE_ADMIN".equals(a.getAuthority()) || "ROLE_GERANT".equals(a.getAuthority()));
    }
}
