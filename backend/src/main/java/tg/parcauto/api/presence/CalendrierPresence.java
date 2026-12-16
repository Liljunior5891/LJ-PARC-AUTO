package tg.parcauto.api.presence;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Jours ou l'on attend les employes : horaire de l'entreprise, jours feries et conges de chacun. */
class CalendrierPresence {

    private final ReglagePresence reglage;
    private final Map<LocalDate, JourFerie> feries;
    private final Map<Long, List<CongePresence>> conges;

    CalendrierPresence(ReglagePresence reglage, List<JourFerie> feries, List<CongePresence> conges) {
        this.reglage = reglage;
        this.feries = feries.stream().collect(Collectors.toMap(JourFerie::getJour, Function.identity()));
        this.conges = conges.stream().collect(Collectors.groupingBy(c -> c.getEmploye().getId()));
    }

    ReglagePresence reglage() {
        return reglage;
    }

    /** Jour travaille de la semaine, et pas ferie. */
    boolean ouvre(LocalDate jour) {
        return reglage.travaille(jour.getDayOfWeek()) && !feries.containsKey(jour);
    }

    /** Nom du jour ferie, ou nul. */
    String ferie(LocalDate jour) {
        JourFerie f = feries.get(jour);
        return f == null ? null : f.getLibelle();
    }

    /** Conge de l'employe ce jour-la, ou nul. */
    CongePresence conge(Long employeId, LocalDate jour) {
        return conges.getOrDefault(employeId, List.of()).stream().filter(c -> c.couvre(jour)).findFirst().orElse(null);
    }

    /**
     * Retard retenu pour un pointage : aucun un jour ferie ou de conge. Le pointage garde le retard
     * calcule a l'arrivee, qui reapparait si le conge ou le jour ferie est supprime.
     */
    int retard(Long employeId, PointagePresence p) {
        return excuse(employeId, p.getJour()) ? 0 : p.getRetardMinutes();
    }

    boolean apresLimite(Long employeId, PointagePresence p) {
        return p.isApresLimite() && !excuse(employeId, p.getJour());
    }

    private boolean excuse(Long employeId, LocalDate jour) {
        return feries.containsKey(jour) || conge(employeId, jour) != null;
    }
}
