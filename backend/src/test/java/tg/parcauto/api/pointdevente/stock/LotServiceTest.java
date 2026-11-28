package tg.parcauto.api.pointdevente.stock;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tg.parcauto.api.pointdevente.catalogue.Article;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Cout par lot, premier entre premier sorti, sur des depots en memoire. */
class LotServiceTest {

    private final List<LotStock> lots = new ArrayList<>();
    private final List<SortieLot> sorties = new ArrayList<>();
    private final AtomicLong ids = new AtomicLong();
    private LotService service;
    private Article barre;

    @BeforeEach
    void preparer() {
        LotStockRepository lotRepo = mock(LotStockRepository.class);
        SortieLotRepository sortieRepo = mock(SortieLotRepository.class);
        when(lotRepo.save(any())).thenAnswer(i -> {
            LotStock l = i.getArgument(0);
            if (l.getId() == null) {
                l.setId(ids.incrementAndGet());
                lots.add(l);
            }
            return l;
        });
        when(lotRepo.ouverts(anyLong())).thenAnswer(i -> lots.stream()
                .filter(l -> l.getArticle().getId().equals(i.getArgument(0)) && l.getQuantiteRestante().signum() > 0)
                .sorted(Comparator.comparing(LotStock::getDateEntree).thenComparing(LotStock::getId))
                .toList());
        when(sortieRepo.save(any())).thenAnswer(i -> {
            SortieLot s = i.getArgument(0);
            if (s.getId() == null) {
                s.setId(ids.incrementAndGet());
                sorties.add(s);
            }
            return s;
        });
        doAnswer(i -> sorties.remove((SortieLot) i.getArgument(0))).when(sortieRepo).delete(any());
        when(sortieRepo.deLaSource(any(), anyLong(), any())).thenAnswer(i -> sorties.stream()
                .filter(s -> s.getSource() == i.getArgument(0) && s.getSourceId().equals(i.getArgument(1))
                        && (i.getArgument(2) == null || s.getArticle().getId().equals(i.getArgument(2))))
                .sorted(Comparator.comparing(SortieLot::getId).reversed())
                .toList());
        when(sortieRepo.aCouvrir(anyLong())).thenAnswer(i -> sorties.stream()
                .filter(s -> s.getArticle().getId().equals(i.getArgument(0)) && s.isACouvrir() && s.getLot() == null)
                .sorted(Comparator.comparing(SortieLot::getId))
                .toList());
        service = new LotService(lotRepo, sortieRepo);

        barre = new Article();
        barre.setId(1L);
        barre.setNom("Barre de fer");
        barre.setPrixAchat(new BigDecimal("1225"));
    }

    private void entrer(String quantite, String cout) {
        service.entrer(barre, new BigDecimal(quantite), new BigDecimal(cout), LotStock.Origine.ENTREE, "Reception");
        // Deux entrees dans la meme milliseconde : l'identifiant departage, comme en base.
        lots.get(lots.size() - 1).setDateEntree(java.time.Instant.ofEpochSecond(lots.size()));
    }

    private BigDecimal reste(int lot) {
        return lots.get(lot).getQuantiteRestante();
    }

    @Test
    @DisplayName("150 barres vendues sur 100 a 1 200 et 150 a 1 225 : cout 181 250, benefice 43 750")
    void exempleDuDocumentBenefices() {
        entrer("100", "1200");
        entrer("150", "1225");

        BigDecimal cout = service.consommer(barre, new BigDecimal("150"), SortieLot.Source.VENTE, 10L, false);

        assertThat(cout).isEqualByComparingTo("181250");
        assertThat(new BigDecimal("225000").subtract(cout)).isEqualByComparingTo("43750");
        assertThat(reste(0)).isEqualByComparingTo("0");
        assertThat(reste(1)).isEqualByComparingTo("100");
        // Le cout unitaire de la ligne, multiplie par sa quantite, retombe sur le cout exact.
        BigDecimal unitaire = LotService.unitaire(cout, new BigDecimal("150"));
        assertThat(unitaire.multiply(new BigDecimal("150")).setScale(2, java.math.RoundingMode.HALF_UP))
                .isEqualByComparingTo("181250");
    }

    @Test
    @DisplayName("Les 100 barres restantes partent au cout du second lot")
    void venteSuivante() {
        entrer("100", "1200");
        entrer("150", "1225");
        service.consommer(barre, new BigDecimal("150"), SortieLot.Source.VENTE, 10L, false);

        BigDecimal cout = service.consommer(barre, new BigDecimal("100"), SortieLot.Source.VENTE, 11L, false);

        assertThat(cout).isEqualByComparingTo("122500");
        assertThat(lots).allMatch(l -> l.getQuantiteRestante().signum() == 0);
    }

    @Test
    @DisplayName("Une vente annulee remet chaque quantite dans son lot d'origine")
    void annulationRemetDansLesLots() {
        entrer("100", "1200");
        entrer("150", "1225");
        service.consommer(barre, new BigDecimal("150"), SortieLot.Source.VENTE, 10L, false);

        service.restituerTout(SortieLot.Source.VENTE, 10L);

        assertThat(reste(0)).isEqualByComparingTo("100");
        assertThat(reste(1)).isEqualByComparingTo("150");
        assertThat(sorties).isEmpty();
        // L'ancien lot repart en premier.
        assertThat(service.consommer(barre, BigDecimal.ONE, SortieLot.Source.VENTE, 12L, false))
                .isEqualByComparingTo("1200");
    }

    @Test
    @DisplayName("Un solde partiel rend d'abord ce qui a ete pris en dernier")
    void restitutionPartielle() {
        entrer("100", "1200");
        entrer("150", "1225");
        service.consommer(barre, new BigDecimal("150"), SortieLot.Source.VENTE, 10L, false);

        service.restituer(barre, new BigDecimal("30"), SortieLot.Source.VENTE, 10L, null);

        assertThat(reste(0)).isEqualByComparingTo("0");
        assertThat(reste(1)).isEqualByComparingTo("130");
    }

    @Test
    @DisplayName("Vendu sur arrivage au-dela du stock : la reception couvre d'abord la vente")
    void venteSurArrivage() {
        entrer("10", "1200");

        BigDecimal cout = service.consommer(barre, new BigDecimal("25"), SortieLot.Source.VENTE, 10L, true);

        // 10 au lot, 15 au dernier cout connu.
        assertThat(cout).isEqualByComparingTo(new BigDecimal("12000").add(new BigDecimal("18375")));
        entrer("40", "1250");
        assertThat(reste(1)).isEqualByComparingTo("25");
        assertThat(sorties).filteredOn(s -> s.getLot() == null).isEmpty();

        // Annulee ensuite : les 15 reviennent dans le lot qui les a couverts.
        service.restituerTout(SortieLot.Source.VENTE, 10L);
        assertThat(reste(0)).isEqualByComparingTo("10");
        assertThat(reste(1)).isEqualByComparingTo("40");
    }

    @Test
    @DisplayName("Hors ligne, le manque n'est pas couvert par la reception suivante")
    void manqueHorsLigneNonCouvert() {
        entrer("10", "1200");
        service.consommer(barre, new BigDecimal("12"), SortieLot.Source.VENTE, 10L, false);

        entrer("20", "1250");

        assertThat(reste(1)).isEqualByComparingTo("20");
    }

    @Test
    @DisplayName("Une couverture partielle laisse le reste en attente")
    void couverturePartielle() {
        service.consommer(barre, new BigDecimal("30"), SortieLot.Source.VENTE, 10L, true);

        entrer("20", "1250");

        assertThat(reste(0)).isEqualByComparingTo("0");
        assertThat(sorties).filteredOn(s -> s.getLot() == null)
                .singleElement().extracting(SortieLot::getQuantite)
                .satisfies(q -> assertThat(q).isEqualByComparingTo("10"));
        assertThat(sorties).filteredOn(s -> Objects.equals(s.getLot(), lots.get(0)))
                .singleElement().extracting(SortieLot::getQuantite)
                .satisfies(q -> assertThat(q).isEqualByComparingTo("20"));
    }
}
