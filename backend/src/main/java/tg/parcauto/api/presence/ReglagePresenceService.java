package tg.parcauto.api.presence;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;

import java.time.LocalTime;
import java.util.HashSet;
import java.util.Set;

/**
 * Reglages du pointage : horaire, tolerance et jours travailles.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ReglagePresenceService {

    private final ReglagePresenceRepository reglages;

    public record ReglageRequete(
            @NotNull LocalTime heureArrivee,
            @NotNull @Min(0) @Max(240) Integer toleranceMinutes,
            @NotNull Set<Integer> joursTravailles,
            @NotNull LocalTime heureLimite) {
    }

    public record ReglageReponse(LocalTime heureArrivee, int toleranceMinutes, Set<Integer> joursTravailles,
                                 LocalTime heureLimite) {
        static ReglageReponse de(ReglagePresence r) {
            return new ReglageReponse(r.getHeureArrivee(), r.getToleranceMinutes(), r.jours(), r.getHeureLimite());
        }
    }

    @Transactional(readOnly = true)
    public ReglageReponse reglage() {
        return ReglageReponse.de(reglageCourant());
    }

    public ReglageReponse modifierReglage(ReglageRequete r) {
        if (r.joursTravailles().isEmpty() || r.joursTravailles().stream().anyMatch(j -> j < 1 || j > 7)) {
            throw new BusinessException("Choisissez au moins un jour travaille");
        }
        if (!r.heureLimite().isAfter(r.heureArrivee())) {
            throw new BusinessException("L'heure limite doit etre apres l'heure d'arrivee");
        }
        ReglagePresence reglage = reglages.findFirstByOrderByIdAsc().orElseGet(ReglagePresence::new);
        reglage.setHeureArrivee(r.heureArrivee());
        reglage.setToleranceMinutes(r.toleranceMinutes());
        reglage.jours(new HashSet<>(r.joursTravailles()));
        reglage.setHeureLimite(r.heureLimite());
        return ReglageReponse.de(reglages.saveAndFlush(reglage));
    }

    /** Horaire enregistre, ou celui par defaut (8 h, 10 min, lundi-samedi, limite 12 h). */
    ReglagePresence reglageCourant() {
        return reglages.findFirstByOrderByIdAsc().orElseGet(ReglagePresence::new);
    }
}
