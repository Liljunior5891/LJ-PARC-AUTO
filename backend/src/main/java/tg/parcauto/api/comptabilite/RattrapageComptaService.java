package tg.parcauto.api.comptabilite;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;

import java.time.LocalDate;

/**
 * Rattrapage : repasse les operations d'une periode en comptabilite.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class RattrapageComptaService {

    private final MoteurComptable moteur;
    private final SourcesComptables sources;

    /** Repasse toutes les operations de la periode : cree ce qui manque, n'ecrit rien pour ce qui est a jour. */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    public int rattraper(LocalDate du, LocalDate au) {
        if (au.isBefore(du) || du.plusYears(3).isBefore(au)) {
            throw new BusinessException("Periode invalide (trois ans au plus)");
        }
        int n = 0;
        for (SourcesComptables.Source<?> s : sources.toutes()) {
            for (Long id : moteur.operations(s, du, au)) {
                n += moteur.synchroniser(s.type(), id);
            }
        }
        return n;
    }
}
