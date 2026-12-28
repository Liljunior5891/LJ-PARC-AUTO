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

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/** Conges et permissions des employes, jours feries de l'entreprise. */
@Service
@RequiredArgsConstructor
@Transactional
public class CongesService {

    private static final int JOURS_MAX = 366;

    private final CongePresenceRepository conges;
    private final JourFerieRepository feries;
    private final ReglagePresenceService reglagesPresence;
    private final PerimetrePresenceService perimetrePresence;
    private final EmployePresenceService employesPresence;

    /** Calendrier des jours attendus sur une periode, conges de tous les employes compris. */
    @Transactional(readOnly = true)
    public CalendrierPresence calendrier(LocalDate du, LocalDate au) {
        return new CalendrierPresence(reglagesPresence.reglageCourant(), feries.findByJourBetweenOrderByJour(du, au), conges.periode(du, au));
    }

    List<CongePresence> periode(LocalDate du, LocalDate au) {
        return conges.periode(du, au);
    }

    /** Refuse une periode a l'envers ou de plus d'un an. */
    static void exigerPeriode(LocalDate du, LocalDate au) {
        if (au.isBefore(du)) {
            throw new BusinessException("La date de fin est avant la date de début");
        }
        if (!au.isBefore(du.plusDays(JOURS_MAX))) {
            throw new BusinessException("La période ne peut pas dépasser un an");
        }
    }

    // ------------------------------------------------------------- conges

    public record CongeRequete(@NotNull Long employeId, @NotNull CongePresence.Type type, @NotNull LocalDate du,
                               @NotNull LocalDate au, @Size(max = 255) String motif) {
    }

    /** {@code jours} : jours ou l'employe aurait ete attendu (hors repos et jours feries), sur toute la duree du conge. */
    public record CongeReponse(Long id, Long employeId, String employe, String matricule, CongePresence.Type type,
                               String typeLibelle, LocalDate du, LocalDate au, int jours, String motif) {
    }

    @Transactional(readOnly = true)
    public List<CongeReponse> lister(LocalDate du, LocalDate au, UtilisateurPrincipal p) {
        exigerPeriode(du, au);
        Set<Long> perimetre = perimetrePresence.perimetre(p);
        List<CongePresence> trouves = conges.periode(du, au).stream()
                .filter(c -> PerimetrePresenceService.visible(c.getEmploye(), perimetre)).toList();
        // Un conge peut deborder de la periode affichee : les jours feries sont lus sur toute sa duree.
        LocalDate debut = trouves.stream().map(CongePresence::getDu).min(LocalDate::compareTo).orElse(du);
        LocalDate fin = trouves.stream().map(CongePresence::getAu).max(LocalDate::compareTo).orElse(au);
        CalendrierPresence calendrier = calendrier(debut, fin);
        return trouves.stream().map(c -> reponse(c, calendrier)).toList();
    }

    public CongeReponse creer(CongeRequete r, UtilisateurPrincipal p) {
        return enregistrer(new CongePresence(), r, p);
    }

    public CongeReponse modifier(Long id, CongeRequete r, UtilisateurPrincipal p) {
        CongePresence c = charger(id);
        perimetrePresence.exigerVisible(c.getEmploye(), perimetrePresence.perimetre(p));
        return enregistrer(c, r, p);
    }

    public void supprimer(Long id, UtilisateurPrincipal p) {
        CongePresence c = charger(id);
        perimetrePresence.exigerVisible(c.getEmploye(), perimetrePresence.perimetre(p));
        conges.delete(c);
    }

    private CongeReponse enregistrer(CongePresence c, CongeRequete r, UtilisateurPrincipal p) {
        exigerPeriode(r.du(), r.au());
        EmployePresence e = employesPresence.chargerEmploye(r.employeId());
        perimetrePresence.exigerVisible(e, perimetrePresence.perimetre(p));
        conges.periode(r.du(), r.au()).stream()
                .filter(autre -> autre.getEmploye().getId().equals(e.getId()) && !autre.getId().equals(c.getId()))
                .findFirst().ifPresent(autre -> {
                    throw new BusinessException(e.nomComplet() + " a déjà une absence autorisée du " + date(autre.getDu())
                            + " au " + date(autre.getAu()));
                });
        c.setEmploye(e);
        c.setType(r.type());
        c.setDu(r.du());
        c.setAu(r.au());
        c.setMotif(r.motif() == null || r.motif().isBlank() ? null : r.motif().trim());
        conges.saveAndFlush(c);
        return reponse(c, calendrier(c.getDu(), c.getAu()));
    }

    private static CongeReponse reponse(CongePresence c, CalendrierPresence calendrier) {
        EmployePresence e = c.getEmploye();
        return new CongeReponse(c.getId(), e.getId(), e.nomComplet(), e.getMatricule(), c.getType(), c.getType().getLibelle(),
                c.getDu(), c.getAu(), jours(c.getDu(), c.getAu(), calendrier), c.getMotif());
    }

    static int jours(LocalDate du, LocalDate au, CalendrierPresence calendrier) {
        return (int) du.datesUntil(au.plusDays(1)).filter(calendrier::ouvre).count();
    }

    private CongePresence charger(Long id) {
        return conges.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Congé", id));
    }

    static String date(LocalDate d) {
        return String.format("%02d/%02d/%d", d.getDayOfMonth(), d.getMonthValue(), d.getYear());
    }

    // ------------------------------------------------------------- jours feries

    public record FerieRequete(@NotNull LocalDate jour, @NotBlank @Size(max = 80) String libelle) {
    }

    public record FerieReponse(Long id, LocalDate jour, String libelle) {
        static FerieReponse de(JourFerie f) {
            return new FerieReponse(f.getId(), f.getJour(), f.getLibelle());
        }
    }

    @Transactional(readOnly = true)
    public List<FerieReponse> feries(int annee) {
        return feries.findByJourBetweenOrderByJour(LocalDate.of(annee, 1, 1), LocalDate.of(annee, 12, 31)).stream()
                .map(FerieReponse::de).toList();
    }

    public FerieReponse ajouterFerie(FerieRequete r) {
        if (feries.existsByJour(r.jour())) {
            throw new BusinessException("Le " + date(r.jour()) + " est déjà un jour férié");
        }
        JourFerie f = new JourFerie();
        f.setJour(r.jour());
        f.setLibelle(r.libelle().trim());
        return FerieReponse.de(feries.saveAndFlush(f));
    }

    public void supprimerFerie(Long id) {
        feries.delete(feries.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Jour férié", id)));
    }
}
