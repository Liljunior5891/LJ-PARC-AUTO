package tg.parcauto.api.marketplace;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tg.parcauto.api.common.BusinessException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReservationStockEnLigneServiceTest {

    private final OffreRepository offres = mock(OffreRepository.class);
    private final ReservationStockEnLigneService service = new ReservationStockEnLigneService(offres,
            mock(OffreService.class), mock(tg.parcauto.api.pointdevente.catalogue.ArticleRepository.class),
            mock(tg.parcauto.api.pointdevente.stock.StockService.class),
            mock(tg.parcauto.api.pointdevente.stock.LotService.class),
            mock(tg.parcauto.api.pointdevente.lieu.LieuStockService.class));

    @Test
    @DisplayName("La derniere unite d'une offre libre ne se vend qu'une fois, et revient a l'annulation")
    void offreLibre() {
        Offre offre = new Offre();
        offre.setId(4L);
        offre.setTitre("Panier");
        offre.setType(Offre.Type.LIBRE);
        offre.setStock(1);
        when(offres.findById(4L)).thenReturn(Optional.of(offre));
        LigneCommandeEnLigne ligne = new LigneCommandeEnLigne();
        ligne.setOffreId(4L);
        ligne.setQuantite(2);

        when(offres.retirerStock(4L, 2)).thenReturn(0);
        assertThatThrownBy(() -> service.reserver(offre, ligne, "CL-1", false))
                .isInstanceOf(BusinessException.class).hasMessageContaining("1 disponible(s)");

        CommandeEnLigne commande = new CommandeEnLigne();
        commande.setLignes(new java.util.ArrayList<>(List.of(ligne)));
        service.liberer(commande);
        commande.setEnCaisse(true);
        service.liberer(commande);
        verify(offres, times(1)).rendreStock(4L, 2);
    }
}
