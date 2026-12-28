package tg.parcauto.api.comptabilite;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Cloture des mois : un mois clos ne recoit plus d'ecriture.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ClotureComptaService {

    private final MoteurComptable moteur;
    private final ClotureComptaRepository clotures;
    private final EcritureComptableRepository ecritures;

    public record Mois(String mois, boolean cloture, long ecritures, BigDecimal total) {
    }

    public List<Mois> mois() {
        ReglageCompta r = moteur.reglage();
        Set<String> clos = clotures.findAllByOrderByMoisAsc().stream().map(ClotureCompta::getMois).collect(Collectors.toSet());
        YearMonth courant = YearMonth.now(SourcesComptables.FUSEAU);
        YearMonth debut = YearMonth.from(r.getDateDebut());
        for (String m : clos) {
            if (YearMonth.parse(m).isBefore(debut)) {
                debut = YearMonth.parse(m);
            }
        }
        List<Mois> l = new ArrayList<>();
        for (YearMonth m = courant; !m.isBefore(debut) && l.size() < 60; m = m.minusMonths(1)) {
            List<EcritureComptable> e = ecritures.periode(m.atDay(1), m.atEndOfMonth());
            BigDecimal total = e.stream().flatMap(x -> x.getLignes().stream()).map(LigneEcriture::getDebit)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            l.add(new Mois(m.toString(), clos.contains(m.toString()), e.size(), total));
        }
        return l;
    }

    /** Clot un mois termine ; les mois d'avant doivent l'etre deja. */
    public void cloturer(YearMonth mois) {
        if (!mois.isBefore(YearMonth.now(SourcesComptables.FUSEAU))) {
            throw new BusinessException("Seul un mois termine peut etre cloture");
        }
        if (clotures.existsByMois(mois.toString())) {
            return;
        }
        ReglageCompta r = moteur.reglage();
        YearMonth precedent = mois.minusMonths(1);
        if (!precedent.isBefore(YearMonth.from(r.getDateDebut())) && !clotures.existsByMois(precedent.toString())) {
            throw new BusinessException("Cloturez d'abord " + precedent);
        }
        ClotureCompta c = new ClotureCompta();
        c.setMois(mois.toString());
        clotures.save(c);
    }

    /** Rouvre le dernier mois cloture (administrateur). */
    public void rouvrir(YearMonth mois) {
        ClotureCompta c = clotures.findByMois(mois.toString())
                .orElseThrow(() -> new BusinessException("Ce mois n'est pas cloture"));
        if (clotures.existsByMois(mois.plusMonths(1).toString())) {
            throw new BusinessException("Rouvrez d'abord " + mois.plusMonths(1));
        }
        clotures.delete(c);
    }

    void exigerOuvert(LocalDate date) {
        if (clotures.existsByMois(YearMonth.from(date).toString())) {
            throw new BusinessException("Le mois " + YearMonth.from(date) + " est cloture : aucune ecriture n'y entre plus");
        }
    }
}
