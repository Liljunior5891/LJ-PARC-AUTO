package tg.parcauto.api.pointdevente.recette;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tg.parcauto.api.pointdevente.catalogue.ArticleRepository;
import tg.parcauto.api.pointdevente.stock.LotService;
import tg.parcauto.api.pointdevente.stock.SortieLot;
import tg.parcauto.api.pointdevente.stock.StockService;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RecettePlatServiceTest {

    @Test
    @DisplayName("Partager une ligne repartit quantite, manque et cout sans rien perdre a l'arrondi")
    void partage() {
        ConsommationIngredientRepository consommations = mock(ConsommationIngredientRepository.class);
        RecettePlatService service = new RecettePlatService(mock(IngredientPlatRepository.class), consommations,
                mock(ArticleRepository.class), mock(StockService.class), mock(LotService.class));
        ConsommationIngredient c = new ConsommationIngredient();
        c.setQuantite(new BigDecimal("1.000"));
        c.setManque(new BigDecimal("0.100"));
        c.setCout(new BigDecimal("500.00"));
        when(consommations.utilisees(SortieLot.Source.LIGNE_COMMANDE, 1L)).thenReturn(List.of(c));

        service.partager(SortieLot.Source.LIGNE_COMMANDE, 1L, 2L, BigDecimal.ONE, new BigDecimal("3"));

        ArgumentCaptor<ConsommationIngredient> part = ArgumentCaptor.forClass(ConsommationIngredient.class);
        verify(consommations).save(part.capture());
        assertThat(part.getValue().getSourceId()).isEqualTo(2L);
        assertThat(part.getValue().getQuantite()).isEqualByComparingTo("0.333");
        assertThat(part.getValue().getManque()).isEqualByComparingTo("0.033");
        assertThat(part.getValue().getCout()).isEqualByComparingTo("166.67");
        assertThat(c.getQuantite()).isEqualByComparingTo("0.667");
        assertThat(c.getManque()).isEqualByComparingTo("0.067");
        assertThat(c.getCout()).isEqualByComparingTo("333.33");
    }
}
