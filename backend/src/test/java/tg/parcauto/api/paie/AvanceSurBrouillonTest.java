package tg.parcauto.api.paie;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AvanceSurBrouillonTest {

    @Test
    void lAvanceEntreDansLeBrouillonEtEnSort() {
        EmployePaieRepository employes = mock(EmployePaieRepository.class);
        AvancePaieRepository avances = mock(AvancePaieRepository.class);
        BulletinPaieRepository bulletins = mock(BulletinPaieRepository.class);
        PaieService service = Mockito.spy(new PaieService(employes, avances, bulletins, null, null, null, null, null, null));
        Mockito.doReturn(new CalculPaie.Parametres(BigDecimal.ZERO, null, BigDecimal.ZERO, 0, java.util.List.of(), java.util.List.of()))
                .when(service).parametres();
        EmployePaie e = new EmployePaie();
        e.setId(3L);
        e.setSoumisCotisations(false);
        e.setSoumisIrpp(false);
        BulletinPaie b = new BulletinPaie();
        b.setEmploye(e);
        b.getLignes().add(LigneBulletin.de(LigneBulletin.Nature.GAIN, LigneBulletin.Origine.BASE, "Base", new BigDecimal("100000"), true, true));
        when(employes.findById(3L)).thenReturn(Optional.of(e));
        when(bulletins.findByEmployeIdAndMois(3L, "2026-12")).thenReturn(Optional.of(b));
        AvancePaie[] creee = new AvancePaie[1];
        when(avances.save(any())).thenAnswer(i -> creee[0] = i.getArgument(0));

        service.creerAvance(new PaieService.AvanceRequete(3L, LocalDate.of(2026, 12, 10), new BigDecimal("30000"), "2026-12", null));
        assertThat(b.getNetAPayer()).isEqualByComparingTo("70000");

        when(avances.findById(9L)).thenReturn(Optional.of(creee[0]));
        service.supprimerAvance(9L);
        assertThat(b.getNetAPayer()).isEqualByComparingTo("100000");
        assertThat(b.getLignes()).hasSize(1);
    }
}
