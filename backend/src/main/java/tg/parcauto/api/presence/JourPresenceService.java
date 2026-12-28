package tg.parcauto.api.presence;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Presences d'un jour : qui est la, en retard, absent ou en conge.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class JourPresenceService {

    private final EmployePresenceRepository employes;
    private final PointagePresenceRepository pointages;
    private final PerimetrePresenceService perimetrePresence;
    private final CongesService conges;

    public enum Statut { A_L_HEURE, EN_RETARD, PAS_ENCORE, ABSENT, CONGE, FERIE, REPOS, NON_EMBAUCHE }

    public record LigneJour(Long employeId, String matricule, String nom, String fonction, Statut statut,
                            Instant arriveeLe, int retardMinutes, boolean apresLimite, String lieu,
                            PointagePresence.Mode mode, Integer distanceMetres,
                            /** Nul sans pointage ; sert a retirer une saisie manuelle. */
                            Long pointageId,
                            /** Type de conge, nom du jour ferie, ou motif et auteur d'une saisie manuelle. */
                            String detail) {
    }

    public record Compteurs(int attendus, int presents, int aLHeure, int enRetard, int pasEncore, int absents, int conges) {
    }

    public record Jour(LocalDate date, boolean jourTravaille, String ferie, LocalTime heureArrivee, int toleranceMinutes,
                       LocalTime heureLimite, Compteurs compteurs, List<LigneJour> lignes) {
    }

    /** Situation d'une journee : qui est arrive, a quelle heure, avec quel retard, qui manque. */
    @Transactional(readOnly = true)
    public Jour jour(LocalDate date, Long lieuId, UtilisateurPrincipal p) {
        Set<Long> perimetre = perimetrePresence.perimetre(p);
        CalendrierPresence calendrier = conges.calendrier(date, date);
        ReglagePresence reglage = calendrier.reglage();
        Map<Long, PointagePresence> parEmploye = pointages.duJour(date).stream()
                .collect(Collectors.toMap(x -> x.getEmploye().getId(), Function.identity()));
        List<LigneJour> lignes = new ArrayList<>();
        for (EmployePresence e : employes.findAllByOrderByNomAscPrenomAsc()) {
            if (!PerimetrePresenceService.visible(e, perimetre)
                    || (lieuId != null && e.getLieux().stream().noneMatch(l -> l.getId().equals(lieuId)))) {
                continue;
            }
            PointagePresence pt = parEmploye.get(e.getId());
            if (pt == null && !e.isActif()) {
                continue;
            }
            Statut statut = statut(e, date, pt, calendrier);
            if (statut == Statut.NON_EMBAUCHE) {
                continue;
            }
            lignes.add(new LigneJour(e.getId(), e.getMatricule(), e.nomComplet(), e.getFonction(), statut,
                    pt == null ? null : pt.getArriveeLe(), pt == null ? 0 : calendrier.retard(e.getId(), pt),
                    pt != null && calendrier.apresLimite(e.getId(), pt), pt == null || pt.getLieu() == null ? null : pt.getLieu().getNom(),
                    pt == null ? null : pt.getMode(), pt == null ? null : pt.getDistanceMetres(),
                    pt == null ? null : pt.getId(), detail(e, date, pt, calendrier)));
        }
        lignes.sort(Comparator.comparing((LigneJour l) -> ordre(l.statut())).thenComparing(LigneJour::nom));
        int aLHeure = compter(lignes, Statut.A_L_HEURE);
        int enRetard = compter(lignes, Statut.EN_RETARD);
        int pasEncore = compter(lignes, Statut.PAS_ENCORE);
        int absents = compter(lignes, Statut.ABSENT);
        return new Jour(date, calendrier.ouvre(date), calendrier.ferie(date), reglage.getHeureArrivee(),
                reglage.getToleranceMinutes(), reglage.getHeureLimite(),
                new Compteurs(aLHeure + enRetard + pasEncore + absents, aLHeure + enRetard, aLHeure, enRetard, pasEncore, absents,
                        compter(lignes, Statut.CONGE)),
                lignes);
    }

    static Statut statut(EmployePresence e, LocalDate date, PointagePresence pt, CalendrierPresence calendrier) {
        if (pt != null) {
            return calendrier.retard(e.getId(), pt) > 0 ? Statut.EN_RETARD : Statut.A_L_HEURE;
        }
        if (horsContrat(e, date)) {
            return Statut.NON_EMBAUCHE;
        }
        if (calendrier.ferie(date) != null) {
            return Statut.FERIE;
        }
        if (!calendrier.ouvre(date)) {
            return Statut.REPOS;
        }
        if (calendrier.conge(e.getId(), date) != null) {
            return Statut.CONGE;
        }
        LocalDate aujourdhui = LocalDate.now(PointageService.FUSEAU);
        if (date.isAfter(aujourdhui)
                || (date.equals(aujourdhui) && LocalTime.now(PointageService.FUSEAU).isBefore(calendrier.reglage().getHeureLimite()))) {
            return Statut.PAS_ENCORE;
        }
        return Statut.ABSENT;
    }

    /** Pas encore embauche, ou desactive : plus attendu a partir de ce jour (ni absent, ni compte dans la ponctualite). */
    static boolean horsContrat(EmployePresence e, LocalDate date) {
        return (e.getDateEmbauche() != null && date.isBefore(e.getDateEmbauche()))
                || (e.getDesactiveLe() != null && !date.isBefore(e.getDesactiveLe()));
    }

    /** Precision affichee sous l'etat : saisie manuelle, jour ferie ou type de conge. */
    static String detail(EmployePresence e, LocalDate date, PointagePresence pt, CalendrierPresence calendrier) {
        if (pt != null) {
            return pt.getMode() == PointagePresence.Mode.MANUEL ? pt.getMotif() + " (saisi par " + pt.getSaisiPar() + ")" : null;
        }
        if (calendrier.ferie(date) != null) {
            return calendrier.ferie(date);
        }
        CongePresence conge = calendrier.conge(e.getId(), date);
        return conge == null ? null : conge.getType().getLibelle();
    }

    private static int ordre(Statut s) {
        return switch (s) {
            case EN_RETARD -> 0;
            case ABSENT -> 1;
            case PAS_ENCORE -> 2;
            case A_L_HEURE -> 3;
            default -> 4;
        };
    }

    private static int compter(List<LigneJour> lignes, Statut s) {
        return (int) lignes.stream().filter(l -> l.statut() == s).count();
    }

    private static String heure(Instant instant) {
        return LocalTime.ofInstant(instant, PointageService.FUSEAU).withSecond(0).withNano(0).toString().replace(':', 'h');
    }
}
