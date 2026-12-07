package tg.parcauto.api.pointdevente.financement;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.catalogue.Categorie;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CalculCompteTest {

    private static final Instant J1 = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant J5 = Instant.parse("2026-12-05T10:00:00Z");
    private static final Instant J10 = Instant.parse("2026-12-10T10:00:00Z");

    @Test
    @DisplayName("Un produit appartient au compte de sa ligne directe avant celui de sa categorie")
    void produitAvantCategorie() {
        CompteSpecial ciment = compte(1L);
        CompteSpecial fer = compte(2L);
        PerimetreCompte categorie = ligne(ciment, null, 7L, J1, null);
        PerimetreCompte produit = ligne(fer, 70L, null, J1, null);

        assertThat(CalculCompte.compteDe(List.of(categorie, produit), 70L, 7L, J5)).isEqualTo(2L);
        assertThat(CalculCompte.compteDe(List.of(categorie, produit), 71L, 7L, J5)).isEqualTo(1L);
        assertThat(CalculCompte.compteDe(List.of(categorie, produit), 72L, 8L, J5)).isNull();
    }

    @Test
    @DisplayName("Une vente reste au compte qui finançait le produit a sa date")
    void historique() {
        CompteSpecial ciment = compte(1L);
        PerimetreCompte ferme = ligne(ciment, 70L, null, J1, J5);

        assertThat(CalculCompte.compteDe(List.of(ferme), 70L, null, J1)).isEqualTo(1L);
        assertThat(CalculCompte.compteDe(List.of(ferme), 70L, null, J5)).isNull();
        assertThat(CalculCompte.compteDe(List.of(ferme), 70L, null, J10)).isNull();
    }

    @Test
    @DisplayName("Le cout d'une vente comptant revient entier a la date de la vente")
    void comptant() {
        var lignes = List.of(new CalculCompte.LigneVendue(1L, "V1", J1, dec("181250"), dec("225000"), BigDecimal.ZERO));

        var couts = CalculCompte.coutsEncaisses(lignes, List.of());

        assertThat(couts).hasSize(1);
        assertThat(couts.get(0).montant()).isEqualByComparingTo("181250");
        assertThat(couts.get(0).date()).isEqualTo(J1);
    }

    @Test
    @DisplayName("Une vente a credit rend son cout au prorata de l'acompte puis de chaque reglement")
    void credit() {
        // Ticket de 100 000 (cout 60 000) : 20 000 d'acompte, 30 000 regles le 5, reste du 50 000.
        var lignes = List.of(
                new CalculCompte.LigneVendue(1L, "V1", J1, dec("40000"), dec("100000"), dec("50000")),
                new CalculCompte.LigneVendue(1L, "V1", J1, dec("20000"), dec("100000"), dec("50000")));
        var reglements = List.of(new CalculCompte.Reglement(1L, J5, dec("30000")));

        var couts = CalculCompte.coutsEncaisses(lignes, reglements);

        assertThat(couts).hasSize(2);
        assertThat(couts.get(0).montant()).isEqualByComparingTo("12000");
        assertThat(couts.get(0).reglement()).isFalse();
        assertThat(couts.get(1).montant()).isEqualByComparingTo("18000");
        assertThat(couts.get(1).date()).isEqualTo(J5);
        assertThat(couts.get(1).reglement()).isTrue();
    }

    @Test
    @DisplayName("Une vente a credit sans acompte ni reglement ne rend rien")
    void creditNonRegle() {
        var lignes = List.of(new CalculCompte.LigneVendue(1L, "V1", J1, dec("60000"), dec("100000"), dec("100000")));

        assertThat(CalculCompte.coutsEncaisses(lignes, List.of())).isEmpty();
    }

    @Test
    @DisplayName("Le taux fait foi : part du capital au taux, ecart entre apporte et attendu")
    void parts() {
        Map<Long, BigDecimal> taux = new LinkedHashMap<>();
        taux.put(10L, dec("50"));
        taux.put(20L, dec("30"));
        Map<Long, BigDecimal> apports = new LinkedHashMap<>();
        apports.put(10L, dec("3000000"));
        apports.put(20L, dec("1000000"));

        var parts = CalculCompte.parts(taux, Map.of(10L, "A", 20L, "B"), apports, dec("5000000"));

        assertThat(parts).hasSize(3);
        // Total apporte 4 000 000 : A devait 2 000 000 et a avance 1 000 000 de trop.
        assertThat(parts.get(0).attendu()).isEqualByComparingTo("2000000");
        assertThat(parts.get(0).ecart()).isEqualByComparingTo("1000000");
        assertThat(parts.get(0).partCapital()).isEqualByComparingTo("2500000");
        // B devait 1 200 000 : il lui reste 200 000 a apporter.
        assertThat(parts.get(1).ecart()).isEqualByComparingTo("-200000");
        // L'entreprise : 20 %, rien apporte, 800 000 attendus.
        assertThat(parts.get(2).associeId()).isNull();
        assertThat(parts.get(2).tauxFinancement()).isEqualByComparingTo("20");
        assertThat(parts.get(2).ecart()).isEqualByComparingTo("-800000");
        assertThat(parts.get(2).partCapital()).isEqualByComparingTo("1000000");
    }

    @Test
    @DisplayName("Sans gain ni perte, l'avoir de chacun est ce qu'il a apporte net de ses retraits")
    void avoirApresRetrait() {
        // A 50 %, B 30 %, entreprise 20 % : 5 000 000, 3 000 000 et 2 000 000 apportes ; A reprend 1 000 000.
        Map<Long, BigDecimal> taux = new LinkedHashMap<>();
        taux.put(10L, dec("50"));
        taux.put(20L, dec("30"));
        Map<Long, BigDecimal> apports = new LinkedHashMap<>();
        apports.put(10L, dec("4000000"));
        apports.put(20L, dec("3000000"));
        apports.put(null, dec("2000000"));

        var parts = CalculCompte.parts(taux, Map.of(10L, "A", 20L, "B"), apports, dec("9000000"));

        assertThat(parts.get(0).avoir()).isEqualByComparingTo("4000000");
        assertThat(parts.get(1).avoir()).isEqualByComparingTo("3000000");
        assertThat(parts.get(2).avoir()).isEqualByComparingTo("2000000");
    }

    private static CompteSpecial compte(Long id) {
        CompteSpecial c = new CompteSpecial();
        c.setId(id);
        return c;
    }

    private static PerimetreCompte ligne(CompteSpecial c, Long articleId, Long categorieId, Instant du, Instant au) {
        PerimetreCompte p = new PerimetreCompte();
        p.setCompte(c);
        if (articleId != null) {
            Article a = new Article();
            a.setId(articleId);
            p.setArticle(a);
        }
        if (categorieId != null) {
            Categorie cat = new Categorie();
            cat.setId(categorieId);
            p.setCategorie(cat);
        }
        p.setAjouteLe(du);
        p.setRetireLe(au);
        return p;
    }

    private static BigDecimal dec(String v) {
        return new BigDecimal(v);
    }
}
