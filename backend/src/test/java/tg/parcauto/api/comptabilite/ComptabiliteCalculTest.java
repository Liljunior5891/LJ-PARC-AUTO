package tg.parcauto.api.comptabilite;

import org.junit.jupiter.api.Test;
import tg.parcauto.api.comptabilite.SourcesComptables.Mouvement;
import tg.parcauto.api.comptabilite.SourcesComptables.Piece;
import tg.parcauto.api.pointdevente.materiaux.ReglementClient;
import tg.parcauto.api.pointdevente.materiaux.RetourClient;
import tg.parcauto.api.pointdevente.materiaux.SoldeReste;
import tg.parcauto.api.pointdevente.reserve.ApportFonds;
import tg.parcauto.api.pointdevente.vente.ModePaiementPdv;
import tg.parcauto.api.pointdevente.vente.Vente;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ComptabiliteCalculTest {

    private static SourcesComptables.Contexte tva(boolean assujetti) {
        return new SourcesComptables.Contexte() {
            public BigDecimal tauxTva(LocalDate jour) {
                return assujetti ? BigDecimal.valueOf(18) : BigDecimal.ZERO;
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
        v.setMontantPaye(new BigDecimal("100000"));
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
        v.setMontantPaye(new BigDecimal("5000"));
        v.setModePaiement(ModePaiementPdv.ESPECES);
        Map<String, BigDecimal> m = parCompte(SourcesComptables.vente(v, tva(false)).get(0));
        assertThat(m).containsOnlyKeys("5711", "7011");
    }

    private static Vente credit(String total, String paye) {
        Vente v = new Vente();
        v.setNumero("V-3");
        v.setTotal(new BigDecimal(total));
        v.setMontantPaye(new BigDecimal(paye));
        v.setModePaiement(ModePaiementPdv.ESPECES);
        return v;
    }

    @SafeVarargs
    private static Map<String, BigDecimal> cumul(List<Piece>... pieces) {
        Map<String, BigDecimal> m = new HashMap<>();
        for (List<Piece> l : pieces) {
            l.forEach(p -> parCompte(p).forEach((c, x) -> m.merge(c, x, BigDecimal::add)));
        }
        return m;
    }

    @Test
    void venteACreditRegleePlusTardNEstEncaisseeQuUneFois() {
        Vente v = credit("10000", "4000");
        v.setResteDu(BigDecimal.ZERO); // le client a tout regle depuis
        ReglementClient r = new ReglementClient();
        r.setMontant(new BigDecimal("6000"));
        r.setModePaiement(ModePaiementPdv.ESPECES);
        Map<String, BigDecimal> m = cumul(SourcesComptables.vente(v, tva(false)), SourcesComptables.reglementClient(r, tva(false)));
        assertThat(m.get("5711")).isEqualByComparingTo("10000");
        assertThat(m.get("4111")).isEqualByComparingTo("0");
    }

    @Test
    void retourEtResteSoldeLaissentLeClientAZero() {
        // Payee 10 000, 3 000 rendus en avoir.
        RetourClient retour = new RetourClient();
        retour.setStatut(RetourClient.Statut.VALIDE);
        retour.setMontantAvoir(new BigDecimal("3000"));
        Map<String, BigDecimal> m = cumul(SourcesComptables.vente(credit("7000", "10000"), tva(false)),
                SourcesComptables.retourClient(retour, tva(false)));
        assertThat(m.get("4111")).isEqualByComparingTo("0");
        assertThat(m.get("4191")).isEqualByComparingTo("-3000");
        assertThat(m.get("5711")).isEqualByComparingTo("10000");
        // Payee 10 000, 3 000 rendus en especes.
        SoldeReste solde = new SoldeReste();
        solde.setMontantRembourse(new BigDecimal("3000"));
        solde.setModeRemboursement(ModePaiementPdv.ESPECES);
        m = cumul(SourcesComptables.vente(credit("7000", "10000"), tva(false)), SourcesComptables.soldeReste(solde, tva(false)));
        assertThat(m.get("4111")).isEqualByComparingTo("0");
        assertThat(m.get("5711")).isEqualByComparingTo("7000");
    }

    @Test
    void toutRenduGardeLEncaissementEtSoldeLeClient() {
        RetourClient retour = new RetourClient();
        retour.setStatut(RetourClient.Statut.VALIDE);
        retour.setMontantAvoir(new BigDecimal("10000"));
        Map<String, BigDecimal> m = cumul(SourcesComptables.vente(credit("0", "10000"), tva(false)),
                SourcesComptables.retourClient(retour, tva(false)));
        assertThat(m.get("4111")).isEqualByComparingTo("0");
        assertThat(m.get("5711")).isEqualByComparingTo("10000");
        assertThat(m.get("4191")).isEqualByComparingTo("-10000");
    }

    @Test
    void retourSurUneVenteDAvantLaComptabiliteBaisseLeChiffreDAffaires() {
        SourcesComptables.Contexte jamaisReprise = new SourcesComptables.Contexte() {
            public BigDecimal tauxTva(LocalDate jour) {
                return BigDecimal.valueOf(18);
            }

            public String compteDe(String cle, String defaut) {
                return defaut;
            }

            @Override
            public boolean venteReprise(Vente v) {
                return false;
            }
        };
        RetourClient retour = new RetourClient();
        retour.setVente(credit("0", "11800"));
        retour.setStatut(RetourClient.Statut.VALIDE);
        retour.setMontantDeduit(new BigDecimal("1800"));
        retour.setMontantAvoir(new BigDecimal("10000"));
        Map<String, BigDecimal> m = cumul(SourcesComptables.retourClient(retour, jamaisReprise));
        assertThat(m.get("7011")).isEqualByComparingTo("10000");
        assertThat(m.get("4431")).isEqualByComparingTo("1800");
        assertThat(m.get("4111")).isEqualByComparingTo("-1800");
        assertThat(m.get("4191")).isEqualByComparingTo("-10000");

        SoldeReste solde = new SoldeReste();
        solde.setVente(credit("0", "11800"));
        solde.setMontantDeduit(new BigDecimal("1800"));
        solde.setMontantRenduDepot(new BigDecimal("4000"));
        solde.setMontantRembourse(new BigDecimal("6000"));
        solde.setModeRemboursement(ModePaiementPdv.ESPECES);
        m = cumul(SourcesComptables.soldeReste(solde, jamaisReprise));
        assertThat(m.get("7011")).isEqualByComparingTo("10000");
        assertThat(m.get("4111")).isEqualByComparingTo("-1800");
        assertThat(m.get("4191")).isEqualByComparingTo("-4000");
        assertThat(m.get("5711")).isEqualByComparingTo("-6000");
    }

    @Test
    void lApportAlimenteLeFondsDeReserve() {
        ApportFonds a = new ApportFonds();
        a.setMontant(new BigDecimal("50000"));
        a.setOrigine(ApportFonds.Origine.ENTREPRISE);
        assertThat(parCompte(SourcesComptables.apportFonds(a, tva(false)).get(0))).containsOnlyKeys("5713", "5211");
        a.setOrigine(ApportFonds.Origine.ASSOCIE);
        assertThat(cumul(SourcesComptables.apportFonds(a, tva(false))).get("4621")).isEqualByComparingTo("-50000");
    }

    @Test
    void changerLaTvaNeTouchePasLesVentesDAvant() {
        ReglageCompta reglage = new ReglageCompta();
        reglage.setAssujettiTva(false);
        TauxTvaRepository depot = mock(TauxTvaRepository.class);
        List<TauxTva> lignes = new ArrayList<>();
        when(depot.findAllByOrderByDepuisDesc()).thenAnswer(i -> lignes.stream()
                .sorted(Comparator.comparing(TauxTva::getDepuis).reversed()).toList());
        when(depot.save(any())).thenAnswer(i -> {
            lignes.add(i.getArgument(0));
            return i.getArgument(0);
        });
        doAnswer(i -> lignes.removeAll(i.<List<TauxTva>>getArgument(0))).when(depot).deleteAllInBatch(any());
        MoteurComptable moteur = mock(MoteurComptable.class);
        when(moteur.reglage()).thenReturn(reglage);
        ReglagesComptaService service = new ReglagesComptaService(moteur, depot);
        MoteurComptable reel = new MoteurComptable(null, null, null, null, depot, null, null, null);
        LocalDate debut = LocalDate.of(2026, 1, 1);
        LocalDate effet = LocalDate.of(2026, 6, 1);

        service.modifierReglages(new ReglagesComptaService.Reglages(debut, true, BigDecimal.valueOf(18), effet));
        assertThat(reel.contexte(reglage).tauxTva(effet.minusDays(1))).isEqualByComparingTo("0");
        assertThat(reel.contexte(reglage).tauxTva(effet)).isEqualByComparingTo("18");
        // Corrige le meme jour : la ligne est remplacee, pas doublee.
        service.modifierReglages(new ReglagesComptaService.Reglages(debut, true, BigDecimal.TEN, effet));
        assertThat(lignes).hasSize(2);
        assertThat(reel.contexte(reglage).tauxTva(effet)).isEqualByComparingTo("10");
        // Meme taux, autre date : le changement est deplace, plus tard puis plus tot.
        service.modifierReglages(new ReglagesComptaService.Reglages(debut, true, BigDecimal.TEN, effet.plusDays(9)));
        assertThat(reel.contexte(reglage).tauxTva(effet.plusDays(8))).isEqualByComparingTo("0");
        assertThat(reel.contexte(reglage).tauxTva(effet.plusDays(9))).isEqualByComparingTo("10");
        service.modifierReglages(new ReglagesComptaService.Reglages(debut, true, BigDecimal.TEN, effet.minusDays(9)));
        assertThat(lignes).hasSize(2);
        assertThat(reel.contexte(reglage).tauxTva(effet.minusDays(9))).isEqualByComparingTo("10");
        assertThatThrownBy(() -> service.modifierReglages(new ReglagesComptaService.Reglages(debut, false, BigDecimal.TEN,
                LocalDate.now().plusDays(3)))).isInstanceOf(tg.parcauto.api.common.BusinessException.class);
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
