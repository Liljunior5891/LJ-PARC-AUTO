package tg.parcauto.api.comptabilite;

import org.junit.jupiter.api.Test;
import tg.parcauto.api.comptabilite.SourcesComptables.Mouvement;
import tg.parcauto.api.comptabilite.SourcesComptables.Piece;
import tg.parcauto.api.pointdevente.vente.ModePaiementPdv;
import tg.parcauto.api.pointdevente.vente.Vente;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ComptabiliteCalculTest {

    private static SourcesComptables.Contexte tva(boolean assujetti) {
        return new SourcesComptables.Contexte() {
            public boolean assujettiTva() {
                return assujetti;
            }

            public BigDecimal tauxTva() {
                return BigDecimal.valueOf(18);
            }

            public String compteDe(String cle, String defaut) {
                return defaut;
            }
        };
    }

    private static Map<String, BigDecimal> parCompte(Piece p) {
        Map<String, BigDecimal> m = new HashMap<>();
        for (Mouvement x : p.mouvements()) {
            m.merge(x.compte(), x.montant(), BigDecimal::add);
        }
        return m;
    }

    @Test
    void venteACreditPartielSepareTvaEtCreance() {
        Vente v = new Vente();
        v.setNumero("V-1");
        v.setDateVente(Instant.parse("2026-12-10T10:00:00Z"));
        v.setTotal(new BigDecimal("118000"));
        v.setResteDu(new BigDecimal("18000"));
        v.setModePaiement(ModePaiementPdv.MOBILE_MONEY);
        List<Piece> pieces = SourcesComptables.vente(v, tva(true));
        assertThat(pieces).hasSize(1);
        Map<String, BigDecimal> m = parCompte(pieces.get(0));
        assertThat(m.get("5212")).isEqualByComparingTo("100000");
        assertThat(m.get("4111")).isEqualByComparingTo("18000");
        assertThat(m.get("7011")).isEqualByComparingTo("-100000");
        assertThat(m.get("4431")).isEqualByComparingTo("-18000");
        assertThat(m.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)).isZero();

        v.setStatut(Vente.Statut.ANNULEE);
        assertThat(SourcesComptables.vente(v, tva(true))).isEmpty();
    }

    @Test
    void sansTvaToutVaAuProduit() {
        Vente v = new Vente();
        v.setNumero("V-2");
        v.setTotal(new BigDecimal("5000"));
        v.setModePaiement(ModePaiementPdv.ESPECES);
        Map<String, BigDecimal> m = parCompte(SourcesComptables.vente(v, tva(false)).get(0));
        assertThat(m).containsOnlyKeys("5711", "7011");
    }

    @Test
    void bilanEquilibreEtResultat() {
        Map<String, BigDecimal> soldes = new HashMap<>();
        soldes.put("5711", new BigDecimal("150000"));   // caisse
        soldes.put("4621", new BigDecimal("-100000"));  // apport
        soldes.put("7011", new BigDecimal("-100000"));  // ventes
        soldes.put("4431", new BigDecimal("-18000"));   // TVA due
        soldes.put("6011", new BigDecimal("60000"));    // achats
        soldes.put("4011", new BigDecimal("-30000"));   // fournisseur
        soldes.put("6611", new BigDecimal("38000"));    // salaires
        EtatsFinanciers.Bilan b = EtatsFinanciers.bilan(soldes);
        assertThat(b.resultat()).isEqualByComparingTo("2000");
        assertThat(b.totalActif()).isEqualByComparingTo(b.totalPassif());
        List<EtatsFinanciers.Ligne> r = EtatsFinanciers.resultat(soldes);
        assertThat(r.stream().filter(l -> l.code().equals("XA")).findFirst().orElseThrow().montant()).isEqualByComparingTo("40000");
        assertThat(r.get(r.size() - 1).montant()).isEqualByComparingTo("2000");
    }
}
