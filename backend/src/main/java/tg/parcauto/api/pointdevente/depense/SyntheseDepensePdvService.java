package tg.parcauto.api.pointdevente.depense;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Totaux des depenses du point de vente sur une periode, par categorie et par moyen de paiement.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class SyntheseDepensePdvService {

    private static final ZoneId FUSEAU = ZoneId.of("Africa/Lome");

    private final DepensePdvRepository repository;

    public record ParCategorie(Long categorieId, String categorie, String icone, BigDecimal total, long nombre) {
    }

    public record ParMode(ModeSortie mode, String libelle, BigDecimal total, long nombre) {
    }

    public record Synthese(LocalDate debut, LocalDate fin, BigDecimal total, long nombre,
                           List<ParCategorie> parCategorie, List<ParMode> parMode) {
    }

    @Transactional(readOnly = true)
    public Synthese synthese(LocalDate debut, LocalDate fin) {
        LocalDate[] p = periode(debut, fin);
        List<ParCategorie> categories = parCategorie(p[0], p[1]);
        List<ParMode> modes = repository.parMode(p[0], p[1]).stream()
                .map(l -> new ParMode((ModeSortie) l[0], ((ModeSortie) l[0]).getLibelle(), (BigDecimal) l[1], (Long) l[2]))
                .toList();
        BigDecimal total = categories.stream().map(ParCategorie::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        long nombre = categories.stream().mapToLong(ParCategorie::nombre).sum();
        return new Synthese(p[0], p[1], total, nombre, categories, modes);
    }

    @Transactional(readOnly = true)
    public List<ParCategorie> parCategorie(LocalDate debut, LocalDate fin) {
        return repository.parCategorie(debut, fin).stream()
                .map(l -> new ParCategorie((Long) l[0], (String) l[1], (String) l[2], (BigDecimal) l[3], (Long) l[4]))
                .toList();
    }

    @Transactional(readOnly = true)
    public BigDecimal total(LocalDate debut, LocalDate fin) {
        return repository.totalPeriode(debut, fin);
    }

    /** Periode par defaut : le mois en cours. */
    static LocalDate[] periode(LocalDate debut, LocalDate fin) {
        LocalDate aujourdhui = LocalDate.now(FUSEAU);
        LocalDate d = debut == null ? aujourdhui.withDayOfMonth(1) : debut;
        LocalDate f = fin == null ? aujourdhui : fin;
        if (f.isBefore(d)) {
            throw new BusinessException("La fin de la periode precede son debut");
        }
        return new LocalDate[]{d, f};
    }
}
