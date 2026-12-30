package tg.parcauto.api.pointdevente.rapport;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tg.parcauto.api.pointdevente.associe.AssocieService;
import tg.parcauto.api.pointdevente.associe.CompteAssocieService;
import tg.parcauto.api.pointdevente.financement.CompteSpecialService;
import tg.parcauto.api.pointdevente.financement.RetraitCompteService;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class VentesAssociesTest {

    private static final Instant DEBUT = Instant.parse("2026-12-01T00:00:00Z");
    private static final Instant FIN = Instant.parse("2027-01-01T00:00:00Z");

    @Test
    @DisplayName("Un produit partage compte une fois dans le total ; rembourse et disponible par associe")
    void totaux() {
        AssocieService associes = mock(AssocieService.class);
        CompteAssocieService comptes = mock(CompteAssocieService.class);
        RetraitCompteService retraits = mock(RetraitCompteService.class);
        when(associes.benefices(DEBUT, FIN)).thenReturn(new AssocieService.Benefices(DEBUT, FIN, n(1500), n(500),
                n(150), n(350), List.of(associe(7L, "Ama", ligne(1L, "Ciment", 1000), ligne(2L, "Fer", 500)),
                        associe(8L, "Kofi", ligne(1L, "Ciment", 1000))), false));
        when(comptes.synthese()).thenReturn(new CompteAssocieService.Synthese(
                List.of(solde(7L, 40), solde(8L, 25)), List.of()));
        LocalDate du = LocalDate.of(2026, 12, 1);
        LocalDate au = LocalDate.of(2026, 12, 31);
        when(comptes.versesEntre(du, au)).thenReturn(Map.of(7L, n(60)));
        when(retraits.versesEntre(du, au)).thenReturn(Map.of(8L, n(200)));

        Rapport r = new RapportProduitsFinancesService(mock(CompteSpecialService.class), retraits, associes, comptes)
                .ventesAssocies(DEBUT, FIN, ZoneId.of("Africa/Lome"), "Decembre");

        assertThat(r.totaux()).containsEntry("ventes", n(1500)).containsEntry("disponible", n(65))
                .containsEntry("verse", n(60)).containsEntry("capital", n(200));
        assertThat(r.lignes().get(1)).containsEntry("ventes", n(1000)).containsEntry("disponible", n(25));
        assertThat(r.indicateurs().get(1).valeur()).isEqualTo(n(260));
    }

    private static AssocieService.BeneficeAssocie associe(Long id, String nom, AssocieService.LigneBenefice... lignes) {
        BigDecimal ca = List.of(lignes).stream().map(AssocieService.LigneBenefice::chiffreAffaires)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new AssocieService.BeneficeAssocie(id, nom, null, ca, n(0), n(0), List.of(lignes));
    }

    private static AssocieService.LigneBenefice ligne(Long id, String produit, long ca) {
        return new AssocieService.LigneBenefice(id, produit, null, n(1), n(ca), n(0), n(ca), n(10), n(ca / 10), "Produit");
    }

    private static CompteAssocieService.Ligne solde(Long id, long reste) {
        return new CompteAssocieService.Ligne(id, "", null, true, n(0), n(0), n(0), n(0), n(reste), n(0));
    }

    private static BigDecimal n(long v) {
        return BigDecimal.valueOf(v);
    }
}
