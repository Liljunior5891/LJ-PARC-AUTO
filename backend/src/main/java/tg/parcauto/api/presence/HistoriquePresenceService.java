package tg.parcauto.api.presence;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Historique d'un employe sur une periode, avec ses totaux.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class HistoriquePresenceService {

    private final PointagePresenceRepository pointages;
    private final EmployePresenceService employesPresence;
    private final PerimetrePresenceService perimetrePresence;
    private final CongesService conges;
    private final PointageService pointagesEmploye;

    public record LigneHistorique(LocalDate date, JourPresenceService.Statut statut, Instant arriveeLe, int retardMinutes, boolean apresLimite,
                                  String lieu, PointagePresence.Mode mode, Integer distanceMetres, String detail) {
    }

    /** {@code conges} : jours de conge qui auraient ete travailles. */
    public record Totaux(int joursAttendus, int presents, int retards, int minutesRetard, int absences, int conges,
                         /** Arrivees a l'heure sur les jours attendus, en pourcentage. */
                         int ponctualite) {
    }

    public record Historique(Long employeId, String nom, String matricule, String fonction, YearMonth mois,
                             Totaux totaux, List<LigneHistorique> jours) {
    }

    /** Mois d'un employe, jour par jour, avec ses totaux. */
    @Transactional(readOnly = true)
    public Historique historique(Long employeId, YearMonth mois, UtilisateurPrincipal p) {
        EmployePresence e = employesPresence.chargerEmploye(employeId);
        perimetrePresence.exigerVisible(e, perimetrePresence.perimetre(p));
        return historique(e, mois);
    }

    public Historique historique(EmployePresence e, YearMonth mois) {
        LocalDate debut = mois.atDay(1);
        LocalDate fin = auPlusTardAujourdhui(mois.atEndOfMonth());
        Map<LocalDate, PointagePresence> parJour = pointages.deLEmploye(e.getId(), debut, fin).stream()
                .collect(Collectors.toMap(PointagePresence::getJour, Function.identity()));
        Bilan b = bilan(e, debut, fin, parJour, conges.calendrier(debut, fin));
        return new Historique(e.getId(), e.nomComplet(), e.getMatricule(), e.getFonction(), mois, b.totaux(), b.jours());
    }

    static LocalDate auPlusTardAujourdhui(LocalDate fin) {
        LocalDate aujourdhui = LocalDate.now(PointageService.FUSEAU);
        return fin.isAfter(aujourdhui) ? aujourdhui : fin;
    }

    record Bilan(Totaux totaux, List<LigneHistorique> jours) {
    }

    /** Periode d'un employe, du jour le plus recent au plus ancien, avec ses totaux ; vide si {@code fin} precede {@code debut}. */
    static Bilan bilan(EmployePresence e, LocalDate debut, LocalDate fin, Map<LocalDate, PointagePresence> parJour,
                       CalendrierPresence calendrier) {
        List<LigneHistorique> jours = new ArrayList<>();
        int attendus = 0, presents = 0, retards = 0, minutes = 0, absences = 0, enConge = 0, aLHeure = 0;
        for (LocalDate d = fin; !d.isBefore(debut); d = d.minusDays(1)) {
            PointagePresence pt = parJour.get(d);
            JourPresenceService.Statut s = JourPresenceService.statut(e, d, pt, calendrier);
            if (s == JourPresenceService.Statut.NON_EMBAUCHE) {
                continue;
            }
            int retard = pt == null ? 0 : calendrier.retard(e.getId(), pt);
            boolean attendu = calendrier.ouvre(d) && s != JourPresenceService.Statut.PAS_ENCORE && calendrier.conge(e.getId(), d) == null;
            if (attendu) {
                attendus++;
            }
            if (pt != null) {
                presents++;
                if (retard > 0) {
                    retards++;
                    minutes += retard;
                } else if (attendu) {
                    aLHeure++;
                }
            } else if (s == JourPresenceService.Statut.ABSENT) {
                absences++;
            } else if (s == JourPresenceService.Statut.CONGE) {
                enConge++;
            }
            jours.add(new LigneHistorique(d, s, pt == null ? null : pt.getArriveeLe(), retard,
                    pt != null && calendrier.apresLimite(e.getId(), pt),
                    pt == null || pt.getLieu() == null ? null : pt.getLieu().getNom(),
                    pt == null ? null : pt.getMode(), pt == null ? null : pt.getDistanceMetres(), JourPresenceService.detail(e, d, pt, calendrier)));
        }
        int ponctualite = attendus == 0 ? 100 : Math.round(aLHeure * 100f / attendus);
        return new Bilan(new Totaux(attendus, presents, retards, minutes, absences, enConge, ponctualite), jours);
    }

    /** L'employe consulte son propre historique avec son PIN, depuis la page de pointage. */
    @Transactional(readOnly = true)
    public Historique monHistorique(String pin, YearMonth mois, String appareil) {
        EmployePresence e = pointagesEmploye.reconnaitre(pin, appareil);
        return historique(e, mois == null ? YearMonth.now(PointageService.FUSEAU) : mois);
    }

    /** Depuis le telephone : le code QR du moment est exige, comme pour pointer (on est sur place). */
    public Historique monHistorique(LieuPresence lieu, String code, String pin, YearMonth mois, String appareil) {
        pointagesEmploye.exigerCode(lieu, code, appareil);
        EmployePresence e = pointagesEmploye.reconnaitre(pin, appareil);
        return historique(e, mois == null ? YearMonth.now(PointageService.FUSEAU) : mois);
    }

    private static String heure(Instant instant) {
        return LocalTime.ofInstant(instant, PointageService.FUSEAU).withSecond(0).withNano(0).toString().replace(':', 'h');
    }
}
