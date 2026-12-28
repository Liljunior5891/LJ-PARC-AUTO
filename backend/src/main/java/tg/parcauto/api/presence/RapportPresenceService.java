package tg.parcauto.api.presence;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.pointdevente.rapport.Rapport;
import tg.parcauto.api.pointdevente.rapport.Rapport.Format;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Rapports de presence sur une periode, sous la forme commune aux autres modules (ecran, Excel, PDF, CSV). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RapportPresenceService {

    private static final int LIGNES_MAX = 5000;

    public enum Type { RECAPITULATIF, RETARDS_ABSENCES, CONGES }

    private final EmployePresenceRepository employes;
    private final PointagePresenceRepository pointages;
    private final PerimetrePresenceService perimetrePresence;
    private final LieuPresenceService lieuxPresence;
    private final CongesService conges;

    public Rapport rapport(Type type, LocalDate du, LocalDate au, Long lieuId, UtilisateurPrincipal p) {
        CongesService.exigerPeriode(du, au);
        Set<Long> perimetre = perimetrePresence.perimetre(p);
        List<EmployePresence> suivis = employes.findAllByOrderByNomAscPrenomAsc().stream()
                .filter(e -> PerimetrePresenceService.visible(e, perimetre)
                        && (lieuId == null || e.getLieux().stream().anyMatch(l -> l.getId().equals(lieuId))))
                .toList();
        String periode = "Du " + CongesService.date(du) + " au " + CongesService.date(au)
                + (lieuId == null ? "" : " · " + lieuxPresence.chargerLieu(lieuId).getNom());
        return switch (type) {
            case RECAPITULATIF -> recapitulatif(suivis, du, au, periode);
            case RETARDS_ABSENCES -> retardsAbsences(suivis, du, au, periode);
            case CONGES -> conges(suivis, du, au, periode);
        };
    }

    /** Bilan de chaque employe, jusqu'a aujourd'hui au plus ; un employe hors contrat sur toute la periode est omis. */
    private Map<EmployePresence, HistoriquePresenceService.Bilan> bilans(List<EmployePresence> suivis, LocalDate du, LocalDate au) {
        LocalDate fin = HistoriquePresenceService.auPlusTardAujourdhui(au);
        CalendrierPresence calendrier = conges.calendrier(du, au);
        Map<Long, Map<LocalDate, PointagePresence>> parEmploye = pointages.periode(du, au).stream()
                .collect(Collectors.groupingBy(x -> x.getEmploye().getId(),
                        Collectors.toMap(PointagePresence::getJour, Function.identity())));
        Map<EmployePresence, HistoriquePresenceService.Bilan> bilans = new LinkedHashMap<>();
        for (EmployePresence e : suivis) {
            HistoriquePresenceService.Bilan b = HistoriquePresenceService.bilan(e, du, fin, parEmploye.getOrDefault(e.getId(), Map.of()), calendrier);
            if (!b.jours().isEmpty()) {
                bilans.put(e, b);
            }
        }
        return bilans;
    }

    private Rapport recapitulatif(List<EmployePresence> suivis, LocalDate du, LocalDate au, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur(Type.RECAPITULATIF.name(), "Récapitulatif par employé", periode)
                .colonne("matricule", "Matricule", Format.TEXTE)
                .colonne("employe", "Employé", Format.TEXTE)
                .colonne("fonction", "Fonction", Format.TEXTE)
                .colonne("attendus", "Jours attendus", Format.NOMBRE)
                .colonne("presents", "Présences", Format.NOMBRE)
                .colonne("absences", "Jours d'absence", Format.NOMBRE)
                .colonne("conges", "Jours de congé", Format.NOMBRE)
                .colonne("retards", "Retards", Format.NOMBRE)
                .colonne("minutes", "Retard (min)", Format.NOMBRE)
                .colonne("ponctualite", "Ponctualité", Format.POURCENT);
        int attendus = 0, presents = 0, absences = 0, enConge = 0, retards = 0, minutes = 0;
        var bilans = bilans(suivis, du, au);
        for (var entree : bilans.entrySet()) {
            EmployePresence e = entree.getKey();
            HistoriquePresenceService.Totaux t = entree.getValue().totaux();
            // Sans jour attendu, la ponctualite n'a pas de sens.
            r.ligne(e.getMatricule(), e.nomComplet(), e.getFonction(), t.joursAttendus(), t.presents(), t.absences(), t.conges(),
                    t.retards(), t.minutesRetard(), t.joursAttendus() == 0 ? null : t.ponctualite());
            attendus += t.joursAttendus();
            presents += t.presents();
            absences += t.absences();
            enConge += t.conges();
            retards += t.retards();
            minutes += t.minutesRetard();
        }
        return r.indicateur("Employés", bilans.size(), Format.NOMBRE)
                .indicateur("Présences", presents, Format.NOMBRE)
                .indicateur("Retards", retards, Format.NOMBRE)
                .indicateur("Absences", absences, Format.NOMBRE)
                .total("attendus", attendus).total("presents", presents).total("absences", absences).total("conges", enConge)
                .total("retards", retards).total("minutes", minutes)
                .construire();
    }

    private record Fait(EmployePresence employe, HistoriquePresenceService.LigneHistorique jour) {
        boolean absent() {
            return jour.statut() == JourPresenceService.Statut.ABSENT;
        }
    }

    private Rapport retardsAbsences(List<EmployePresence> suivis, LocalDate du, LocalDate au, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur(Type.RETARDS_ABSENCES.name(), "Retards et absences", periode)
                .colonne("date", "Date", Format.DATE)
                .colonne("employe", "Employé", Format.TEXTE)
                .colonne("matricule", "Matricule", Format.TEXTE)
                .colonne("etat", "État", Format.TEXTE)
                .colonne("arrivee", "Arrivée", Format.DATE_HEURE)
                .colonne("minutes", "Retard (min)", Format.NOMBRE);
        List<Fait> faits = bilans(suivis, du, au).entrySet().stream()
                .flatMap(x -> x.getValue().jours().stream().map(j -> new Fait(x.getKey(), j)))
                .filter(f -> f.absent() || f.jour().statut() == JourPresenceService.Statut.EN_RETARD)
                // Tri stable : le plus recent d'abord, puis l'ordre alphabetique des employes.
                .sorted(Comparator.comparing((Fait f) -> f.jour().date()).reversed())
                .toList();
        if (faits.size() > LIGNES_MAX) {
            throw new BusinessException("Plus de " + LIGNES_MAX + " lignes : choisissez une période plus courte ou un lieu");
        }
        int absences = 0, minutes = 0;
        for (Fait f : faits) {
            r.ligne(f.jour().date(), f.employe().nomComplet(), f.employe().getMatricule(), f.absent() ? "Absent" : "En retard",
                    f.jour().arriveeLe(), f.absent() ? null : f.jour().retardMinutes());
            absences += f.absent() ? 1 : 0;
            minutes += f.jour().retardMinutes();
        }
        return r.indicateur("Retards", faits.size() - absences, Format.NOMBRE)
                .indicateur("Absences", absences, Format.NOMBRE)
                .total("minutes", minutes)
                .construire();
    }

    private Rapport conges(List<EmployePresence> suivis, LocalDate du, LocalDate au, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur(Type.CONGES.name(), "Congés et permissions", periode)
                .colonne("employe", "Employé", Format.TEXTE)
                .colonne("matricule", "Matricule", Format.TEXTE)
                .colonne("type", "Type", Format.TEXTE)
                .colonne("du", "Du", Format.DATE)
                .colonne("au", "Au", Format.DATE)
                .colonne("jours", "Jours sur la période", Format.NOMBRE)
                .colonne("motif", "Motif", Format.TEXTE);
        Set<Long> ids = suivis.stream().map(EmployePresence::getId).collect(Collectors.toSet());
        CalendrierPresence calendrier = conges.calendrier(du, au);
        Map<CongePresence.Type, Integer> parType = new EnumMap<>(CongePresence.Type.class);
        int total = 0;
        for (CongePresence c : conges.periode(du, au)) {
            if (!ids.contains(c.getEmploye().getId())) {
                continue;
            }
            // Seule la part du conge qui tombe dans la periode est comptee.
            int jours = CongesService.jours(c.getDu().isBefore(du) ? du : c.getDu(), c.getAu().isAfter(au) ? au : c.getAu(), calendrier);
            r.ligne(c.getEmploye().nomComplet(), c.getEmploye().getMatricule(), c.getType().getLibelle(), c.getDu(), c.getAu(),
                    jours, c.getMotif());
            parType.merge(c.getType(), jours, Integer::sum);
            total += jours;
        }
        parType.forEach((type, jours) -> r.indicateur(type.getLibelle() + " (jours)", jours, Format.NOMBRE));
        return r.total("jours", total).construire();
    }
}
