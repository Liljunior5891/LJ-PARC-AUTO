package tg.parcauto.api.presence;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Arrivee saisie a la main par un responsable.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PointageManuelService {

    private final PointagePresenceRepository pointages;
    private final EmployePresenceService employesPresence;
    private final PerimetrePresenceService perimetrePresence;
    private final ReglagePresenceService reglagesPresence;

    public record PointageManuel(@NotNull Long employeId, @NotNull LocalDate jour, @NotNull LocalTime heure,
                                 @NotBlank @Size(max = 255) String motif) {
    }

    /** Arrivee saisie par le gerant (telephone en panne, oubli) : motif exige, auteur garde. */
    public void pointerManuellement(PointageManuel r, UtilisateurPrincipal p) {
        EmployePresence e = employesPresence.chargerEmploye(r.employeId());
        perimetrePresence.exigerVisible(e, perimetrePresence.perimetre(p));
        Instant arrivee = r.jour().atTime(r.heure()).atZone(PointageService.FUSEAU).toInstant();
        if (arrivee.isAfter(Instant.now())) {
            throw new BusinessException("L'heure d'arrivée est dans le futur");
        }
        if (JourPresenceService.horsContrat(e, r.jour())) {
            throw new BusinessException(e.nomComplet() + " n'était pas en poste ce jour-là");
        }
        pointages.findByEmployeIdAndJour(e.getId(), r.jour()).ifPresent(x -> {
            throw new BusinessException(e.nomComplet() + " a déjà pointé ce jour-là à " + heure(x.getArriveeLe()));
        });
        PointagePresence pt = new PointagePresence();
        pt.setEmploye(e);
        pt.setJour(r.jour());
        pt.setArriveeLe(arrivee);
        // Un seul lieu possible : c'est le sien ; sinon le lieu reste inconnu.
        pt.setLieu(e.getLieux().size() == 1 ? e.getLieux().iterator().next() : null);
        pt.setMode(PointagePresence.Mode.MANUEL);
        pt.setMotif(r.motif().trim());
        pt.setSaisiPar(p.getNomComplet());
        PointageService.calculerRetard(pt, reglagesPresence.reglageCourant());
        pointages.saveAndFlush(pt);
    }

    /** Retire une saisie manuelle erronee ; un pointage fait par l'employe ne s'efface pas. */
    public void supprimerManuel(Long id, UtilisateurPrincipal p) {
        PointagePresence pt = pointages.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Pointage", id));
        perimetrePresence.exigerVisible(pt.getEmploye(), perimetrePresence.perimetre(p));
        if (pt.getMode() != PointagePresence.Mode.MANUEL) {
            throw new BusinessException("Seule une arrivée saisie à la main peut être retirée");
        }
        pointages.delete(pt);
    }

    private static String heure(Instant instant) {
        return LocalTime.ofInstant(instant, PointageService.FUSEAU).withSecond(0).withNano(0).toString().replace(':', 'h');
    }
}
