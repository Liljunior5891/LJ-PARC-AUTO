package tg.parcauto.api.ecole;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.structure.AnneeScolaire;
import tg.parcauto.api.examen.structure.AnneeScolaireRepository;
import tg.parcauto.api.examen.structure.StructureService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.security.Utilisateur;
import tg.parcauto.api.security.UtilisateurRepository;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.stream.Collectors;

/**
 * Pointage par badge a l'entree et a la sortie. Le retard d'un eleve se compte
 * depuis son premier cours du jour, sinon depuis l'heure d'entree des reglages ;
 * il s'inscrit avec les absences et le parent est prevenu.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PointageEcoleService {

    static final String ENTREE = "ENTREE";
    private static final String ABSENCE = "ABSENCE";
    private static final String RETARD = "RETARD";
    private static final java.util.regex.Pattern NUMERO = java.util.regex.Pattern.compile("^(EMP|PERS)-(\\d{1,15})$");

    private final PointageEcoleRepository pointages;
    private final AbsenceEleveRepository absences;
    private final InscriptionEcoleRepository inscriptions;
    private final CoursEdtRepository cours;
    private final BadgeEcoleRepository badges;
    private final EleveRepository eleves;
    private final UtilisateurRepository utilisateurs;
    private final AnneeScolaireRepository annees;
    private final StructureService structure;
    private final ScolariteService scolarite;
    private final ReglagesEcoleService reglages;
    private final JdbcTemplate jdbc;

    public record Lecture(@NotNull Long etablissementId, @NotBlank @Size(max = 40) String code,
                          @NotNull @Pattern(regexp = "^(ENTREE|SORTIE)$") String sens) {
    }

    /** {@code deja} : ce badge venait d'etre lu dans le meme sens, rien n'est ajoute. */
    public record Passage(Long id, String nom, String numero, String fonction, String sens, LocalTime heure, int retardMinutes,
                          boolean eleve, boolean deja, String photo) {
    }

    public record NonPointe(Long eleveId, String eleve, String matricule, String classe, String telephoneParent, boolean absenceNotee) {
    }

    public record Journee(LocalDate jour, int presents, int retards, int inscrits, List<Passage> passages, List<NonPointe> nonPointes) {
    }

    private record Porteur(Eleve eleve, Utilisateur compte, BadgeEcole badge) {
        String nom() {
            return eleve != null ? eleve.nomComplet() : compte != null ? compte.nomComplet() : badge.getNom();
        }

        String numero() {
            return eleve != null ? eleve.getMatricule()
                    : compte != null ? String.format("EMP-%04d", compte.getId()) : String.format("PERS-%04d", badge.getId());
        }
    }

    // ------------------------------------------------------------- lecture d'un badge

    public Passage pointer(Lecture r, String auteur) {
        structure.etablissement(r.etablissementId());
        Porteur p = porteur(r.etablissementId(), r.code().trim().toUpperCase());
        // Badge lu deux fois de suite par la douchette : la seconde lecture attend la premiere.
        jdbc.query("select pg_advisory_xact_lock(hashtext(?))", rs -> {
        }, "pointage:" + ContexteEntreprise.exiger() + ":" + p.numero());
        LocalDate jour = LocalDate.now(ScolariteService.FUSEAU);
        LocalTime heure = LocalTime.now(ScolariteService.FUSEAU).truncatedTo(ChronoUnit.SECONDS);
        List<PointageEcole> duJour = p.eleve() != null ? pointages.findByEleveIdAndJourOrderByIdDesc(p.eleve().getId(), jour)
                : p.compte() != null ? pointages.findByUtilisateurIdAndJourOrderByIdDesc(p.compte().getId(), jour)
                : pointages.findByBadgeIdAndJourOrderByIdDesc(p.badge().getId(), jour);
        if (!duJour.isEmpty() && duJour.get(0).getSens().equals(r.sens())) {
            return passage(duJour.get(0), p, true, photo(p));
        }
        PointageEcole x = new PointageEcole();
        x.setEtablissementId(r.etablissementId());
        x.setJour(jour);
        x.setHeure(heure);
        x.setSens(r.sens());
        x.setSaisiPar(auteur);
        if (p.eleve() != null) {
            x.setEleveId(p.eleve().getId());
            x.setClasseId(p.eleve().getClasseId());
            boolean premiereEntree = ENTREE.equals(r.sens()) && duJour.stream().noneMatch(d -> ENTREE.equals(d.getSens()));
            if (premiereEntree && p.eleve().getClasseId() != null) {
                x.setRetardMinutes(noterArrivee(p.eleve(), jour, heure, auteur));
            }
            prevenir(p.eleve(), x);
        } else if (p.compte() != null) {
            x.setUtilisateurId(p.compte().getId());
        } else {
            x.setBadgeId(p.badge().getId());
        }
        return passage(pointages.save(x), p, false, photo(p));
    }

    private Porteur porteur(Long etablissementId, String code) {
        Eleve e = eleves.findByEtablissementIdAndMatriculeIgnoreCase(etablissementId, code).orElse(null);
        if (e != null) {
            if (!e.isActif()) {
                throw new BusinessException("Le badge de " + e.nomComplet() + " n'est plus valable");
            }
            return new Porteur(e, null, null);
        }
        Matcher m = NUMERO.matcher(code);
        if (m.matches()) {
            Long id = Long.valueOf(m.group(2));
            if ("EMP".equals(m.group(1))) {
                Utilisateur u = utilisateurs.findByIdAndEntrepriseId(id, ContexteEntreprise.exiger()).filter(Utilisateur::isActif).orElse(null);
                if (u != null) {
                    return new Porteur(null, u, null);
                }
            } else {
                BadgeEcole b = badges.findById(id).filter(x -> x.isActif() && etablissementId.equals(x.getEtablissementId())).orElse(null);
                if (b != null) {
                    return new Porteur(null, null, b);
                }
            }
        }
        throw new ResourceNotFoundException("Badge inconnu dans cet etablissement : " + code);
    }

    /** Minutes de retard ; les absences deja notees ce jour sont ramenees a ce qui a ete vraiment manque. */
    private int noterArrivee(Eleve e, LocalDate jour, LocalTime heure, String auteur) {
        List<CoursEdt> seances = seances(cours.findByClasseId(e.getClasseId()), jour);
        LocalTime attendu = attendu(cours.findByClasseId(e.getClasseId()), seances);
        int retard = attendu == null ? 0 : retard(attendu, reglages.reglage().getToleranceMinutes(), heure);
        List<AbsenceEleve> notees = absences.findByEleveIdInAndDateAbsenceBetween(List.of(e.getId()), jour, jour).stream()
                .filter(a -> ABSENCE.equals(a.getType()) && a.getHeureDebut() != null).toList();
        if (!notees.isEmpty()) {
            for (AbsenceEleve a : notees) {
                if (!a.getHeureDebut().isBefore(heure) || retard == 0) {
                    absences.delete(a);
                } else if (a.getHeureFin() == null || a.getHeureFin().isAfter(heure)) {
                    a.setType(RETARD);
                    a.setMinutes((int) Duration.between(a.getHeureDebut(), heure).toMinutes());
                    a.setSaisiPar(auteur);
                }
            }
        } else if (retard > 0) {
            AbsenceEleve a = absences.findByEleveIdInAndDateAbsenceBetween(List.of(e.getId()), jour, jour).stream()
                    .filter(x -> attendu.equals(x.getHeureDebut())).findFirst().orElseGet(AbsenceEleve::new);
            a.setEleveId(e.getId());
            a.setClasseId(e.getClasseId());
            a.setDateAbsence(jour);
            a.setHeureDebut(attendu);
            a.setType(RETARD);
            a.setMinutes(retard);
            a.setSaisiPar(auteur);
            seances.stream().findFirst().ifPresent(c -> {
                a.setHeureFin(c.getHeureFin());
                a.setMatiereId(c.getMatiereId());
            });
            absences.save(a);
        }
        return retard;
    }

    /** Retard compte depuis l'heure attendue ; nul dans la tolerance. */
    static int retard(LocalTime attendu, int tolerance, LocalTime arrivee) {
        long minutes = Duration.between(attendu, arrivee).toMinutes();
        return minutes > tolerance ? (int) minutes : 0;
    }

    private static List<CoursEdt> seances(List<CoursEdt> semaine, LocalDate jour) {
        return semaine.stream().filter(c -> c.getJour() == jour.getDayOfWeek().getValue())
                .sorted(Comparator.comparing(CoursEdt::getHeureDebut)).toList();
    }

    /** Premier cours du jour ; sans emploi du temps, l'heure des reglages ; nulle si la classe n'a pas cours ce jour. */
    private LocalTime attendu(List<CoursEdt> semaine, List<CoursEdt> seances) {
        return semaine.isEmpty() ? reglages.reglage().getHeureEntree() : seances.isEmpty() ? null : seances.get(0).getHeureDebut();
    }

    private void prevenir(Eleve e, PointageEcole x) {
        ReglageEcole r = reglages.reglage();
        String heure = x.getHeure().truncatedTo(ChronoUnit.MINUTES).toString();
        if (x.getRetardMinutes() > 0 && r.isNotifierAbsences()) {
            reglages.prevenirParent(e, e.nomComplet() + " est arrive(e) a l'ecole a " + heure + ", avec " + x.getRetardMinutes()
                    + " min de retard.", "ECOLE_ABSENCE");
        } else if (r.isNotifierPointages()) {
            reglages.prevenirParent(e, e.nomComplet() + (ENTREE.equals(x.getSens()) ? " est arrive(e) a l'ecole a " : " a quitte l'ecole a ")
                    + heure + ".", "ECOLE_POINTAGE");
        }
    }

    // ------------------------------------------------------------- journee

    @Transactional(readOnly = true)
    public Journee journee(Long etablissementId, LocalDate jour, Long classeId) {
        List<PointageEcole> liste = pointages.findByEtablissementIdAndJourOrderByIdDesc(etablissementId, jour).stream()
                .filter(x -> classeId == null || classeId.equals(x.getClasseId())).toList();
        Map<Long, Eleve> parEleve = eleves.findAllById(liste.stream().map(PointageEcole::getEleveId).filter(Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(Eleve::getId, Function.identity()));
        Map<Long, Utilisateur> parCompte = utilisateurs.findAllById(liste.stream().map(PointageEcole::getUtilisateurId).filter(Objects::nonNull)
                .distinct().toList()).stream().collect(Collectors.toMap(Utilisateur::getId, Function.identity()));
        Map<Long, BadgeEcole> parBadge = badges.findAllById(liste.stream().map(PointageEcole::getBadgeId).filter(Objects::nonNull).distinct()
                .toList()).stream().collect(Collectors.toMap(BadgeEcole::getId, Function.identity()));
        Map<Long, String> classes = scolarite.nomsClasses();
        List<Passage> passages = liste.stream().map(x -> {
            Porteur p = new Porteur(parEleve.get(x.getEleveId()), parCompte.get(x.getUtilisateurId()), parBadge.get(x.getBadgeId()));
            return passage(x, p, false, null, classes);
        }).toList();
        Set<Long> entres = liste.stream().filter(x -> x.getEleveId() != null && ENTREE.equals(x.getSens())).map(PointageEcole::getEleveId)
                .collect(Collectors.toSet());
        Set<Long> enRetard = liste.stream().filter(x -> x.getRetardMinutes() > 0).map(PointageEcole::getEleveId).collect(Collectors.toSet());
        List<InscriptionEcole> inscrits = inscrits(etablissementId, classeId);
        List<Long> manquants = inscrits.stream().map(InscriptionEcole::getEleveId).filter(id -> !entres.contains(id)).toList();
        Set<Long> notes = absences.findByEleveIdInAndDateAbsenceBetween(manquants, jour, jour).stream().map(AbsenceEleve::getEleveId)
                .collect(Collectors.toSet());
        Map<Long, Eleve> fiches = eleves.findAllById(manquants).stream().collect(Collectors.toMap(Eleve::getId, Function.identity()));
        List<NonPointe> nonPointes = inscrits.stream().filter(i -> fiches.containsKey(i.getEleveId())).map(i -> {
            Eleve e = fiches.get(i.getEleveId());
            return new NonPointe(e.getId(), e.nomComplet(), e.getMatricule(), classes.get(i.getClasseId()), e.getTelephoneParent(),
                    notes.contains(e.getId()));
        }).sorted(Comparator.comparing(NonPointe::classe, Comparator.nullsLast(String::compareTo)).thenComparing(NonPointe::eleve)).toList();
        return new Journee(jour, entres.size(), enRetard.size(), inscrits.size(), passages, nonPointes);
    }

    /**
     * Note absents, a chaque cours du jour, les eleves non pointes des classes deja
     * entrees ; renvoie leur nombre. Ceux qui ont deja une absence sont laisses.
     */
    public int marquerAbsents(Long etablissementId, Long classeId, String auteur) {
        LocalDate jour = LocalDate.now(ScolariteService.FUSEAU);
        LocalTime maintenant = LocalTime.now(ScolariteService.FUSEAU);
        ReglageEcole r = reglages.reglage();
        Map<Long, List<CoursEdt>> semaines = new HashMap<>();
        Set<Long> aNoter = journee(etablissementId, jour, classeId).nonPointes().stream().filter(n -> !n.absenceNotee())
                .map(NonPointe::eleveId).collect(Collectors.toCollection(HashSet::new));
        Map<Long, Eleve> fiches = eleves.findAllById(aNoter).stream().collect(Collectors.toMap(Eleve::getId, Function.identity()));
        int n = 0;
        for (InscriptionEcole i : inscrits(etablissementId, classeId)) {
            if (!aNoter.contains(i.getEleveId())) {
                continue;
            }
            List<CoursEdt> semaine = semaines.computeIfAbsent(i.getClasseId(), cours::findByClasseId);
            List<CoursEdt> seances = seances(semaine, jour);
            LocalTime attendu = attendu(semaine, seances);
            if (attendu == null || !maintenant.isAfter(attendu.plusMinutes(r.getToleranceMinutes()))) {
                continue;
            }
            if (seances.isEmpty()) {
                absences.save(absence(i, jour, attendu, null, null, auteur));
            }
            seances.forEach(c -> absences.save(absence(i, jour, c.getHeureDebut(), c.getHeureFin(), c.getMatiereId(), auteur)));
            if (r.isNotifierAbsences()) {
                Eleve e = fiches.get(i.getEleveId());
                reglages.prevenirParent(e, e.nomComplet() + " n'est pas arrive(e) a l'ecole ce matin. Contactez l'etablissement si vous n'etes pas"
                        + " au courant.", "ECOLE_ABSENCE");
            }
            n++;
        }
        return n;
    }

    private static AbsenceEleve absence(InscriptionEcole i, LocalDate jour, LocalTime debut, LocalTime fin, Long matiereId, String auteur) {
        AbsenceEleve a = new AbsenceEleve();
        a.setEleveId(i.getEleveId());
        a.setClasseId(i.getClasseId());
        a.setDateAbsence(jour);
        a.setHeureDebut(debut);
        a.setHeureFin(fin);
        a.setMatiereId(matiereId);
        a.setType(ABSENCE);
        a.setMinutes(fin == null ? 0 : (int) Duration.between(debut, fin).toMinutes());
        a.setSaisiPar(auteur);
        return a;
    }

    /** Inscriptions actives de l'annee en cours. */
    private List<InscriptionEcole> inscrits(Long etablissementId, Long classeId) {
        AnneeScolaire a = annees.findFirstByEtablissementIdAndCouranteTrue(etablissementId).orElse(null);
        return a == null ? List.of() : inscriptions.findByAnneeIdAndStatutNot(a.getId(), "ANNULEE").stream()
                .filter(i -> "ACTIVE".equals(i.getStatut()) && (classeId == null || classeId.equals(i.getClasseId()))).toList();
    }

    public record PassageEnfant(LocalDate jour, LocalTime heure, String sens, int retardMinutes) {
    }

    @Transactional(readOnly = true)
    public List<PassageEnfant> derniers(Long eleveId) {
        return pointages.findTop20ByEleveIdOrderByIdDesc(eleveId).stream()
                .map(x -> new PassageEnfant(x.getJour(), x.getHeure(), x.getSens(), x.getRetardMinutes())).toList();
    }

    // ------------------------------------------------------------- outils

    private String photo(Porteur p) {
        return (p.eleve() != null ? badges.findByEleveId(p.eleve().getId())
                : p.compte() != null ? badges.findByUtilisateurId(p.compte().getId()) : java.util.Optional.of(p.badge()))
                .map(BadgeEcole::getPhoto).orElse(null);
    }

    private Passage passage(PointageEcole x, Porteur p, boolean deja, String photo) {
        return passage(x, p, deja, photo, x.getClasseId() == null ? Map.of() : scolarite.nomsClasses());
    }

    private static Passage passage(PointageEcole x, Porteur p, boolean deja, String photo, Map<Long, String> classes) {
        String fonction = p.eleve() != null ? classes.get(x.getClasseId()) : p.badge() != null ? p.badge().getFonction() : "Personnel";
        return new Passage(x.getId(), p.nom(), p.numero(), fonction, x.getSens(), x.getHeure(), x.getRetardMinutes(), p.eleve() != null, deja, photo);
    }
}
