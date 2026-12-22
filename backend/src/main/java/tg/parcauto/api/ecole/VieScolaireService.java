package tg.parcauto.api.ecole;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Appel, absences et retards, justifications, sanctions ; parents prevenus par WhatsApp. */
@Service
@RequiredArgsConstructor
@Transactional
public class VieScolaireService {

    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final AbsenceEleveRepository absences;
    private final SanctionRepository sanctions;
    private final EleveRepository eleves;
    private final NotesService notes;
    private final ReglagesEcoleService reglages;

    // ------------------------------------------------------------- appel

    public record LigneAppel(@NotNull Long eleveId, @NotNull @Pattern(regexp = "^(PRESENT|ABSENT|RETARD)$") String statut,
                             @PositiveOrZero Integer minutesRetard) {
    }

    public record Appel(@NotNull Long classeId, @NotNull LocalDate date, LocalTime heureDebut, LocalTime heureFin, Long matiereId,
                        @NotNull List<@Valid LigneAppel> lignes) {
    }

    public record LigneFeuille(Long eleveId, String matricule, String eleve, String statut, Integer minutesRetard, boolean justifiee) {
    }

    /** Feuille d'appel d'une seance (classe, jour, heure de debut) : la saisie precedente si elle existe. */
    @Transactional(readOnly = true)
    public List<LigneFeuille> feuille(Long classeId, LocalDate date, LocalTime heureDebut) {
        Map<Long, AbsenceEleve> deja = absences.findByClasseIdAndDateAbsenceAndHeureDebut(classeId, date, heureDebut).stream()
                .collect(Collectors.toMap(AbsenceEleve::getEleveId, a -> a, (a, b) -> a));
        return notes.inscrits(classeId).stream().map(e -> {
            AbsenceEleve a = deja.get(e.getId());
            String statut = a == null ? "PRESENT" : "ABSENCE".equals(a.getType()) ? "ABSENT" : "RETARD";
            return new LigneFeuille(e.getId(), e.getMatricule(), e.nomComplet(), statut,
                    a != null && "RETARD".equals(a.getType()) ? a.getMinutes() : null, a != null && a.isJustifiee());
        }).toList();
    }

    /** Enregistre l'appel : remplace la saisie de la meme seance ; previent les parents des nouvelles absences. */
    public int faireAppel(Appel r, String auteur) {
        if (r.date().isAfter(LocalDate.now(ScolariteService.FUSEAU))) {
            throw new BusinessException("L'appel ne se fait pas pour un jour a venir");
        }
        if (r.heureDebut() != null && r.heureFin() != null && !r.heureFin().isAfter(r.heureDebut())) {
            throw new BusinessException("L'heure de fin doit suivre l'heure de debut");
        }
        Set<Long> inscrits = notes.inscrits(r.classeId()).stream().map(Eleve::getId).collect(Collectors.toSet());
        Map<Long, AbsenceEleve> deja = absences.findByClasseIdAndDateAbsenceAndHeureDebut(r.classeId(), r.date(), r.heureDebut()).stream()
                .collect(Collectors.toMap(AbsenceEleve::getEleveId, a -> a, (a, b) -> a));
        int minutesSeance = r.heureDebut() != null && r.heureFin() != null
                ? (int) Duration.between(r.heureDebut(), r.heureFin()).toMinutes() : 0;
        Map<Long, Eleve> parId = eleves.findAllById(inscrits).stream().collect(Collectors.toMap(Eleve::getId, Function.identity()));
        boolean prevenir = reglages.reglage().isNotifierAbsences();
        int nouvelles = 0;
        for (LigneAppel l : r.lignes()) {
            if (!inscrits.contains(l.eleveId())) {
                throw new BusinessException("Un eleve de la liste n'est pas inscrit dans cette classe");
            }
            AbsenceEleve a = deja.remove(l.eleveId());
            if ("PRESENT".equals(l.statut())) {
                if (a != null) {
                    absences.delete(a);
                }
                continue;
            }
            String type = "ABSENT".equals(l.statut()) ? "ABSENCE" : "RETARD";
            boolean nouvelle = a == null || !type.equals(a.getType());
            if (a == null) {
                a = new AbsenceEleve();
                a.setEleveId(l.eleveId());
                a.setClasseId(r.classeId());
                a.setDateAbsence(r.date());
                a.setHeureDebut(r.heureDebut());
            }
            a.setHeureFin(r.heureFin());
            a.setMatiereId(r.matiereId());
            a.setType(type);
            a.setMinutes("ABSENCE".equals(type) ? minutesSeance : l.minutesRetard() == null ? 0 : l.minutesRetard());
            a.setSaisiPar(auteur);
            absences.save(a);
            if (nouvelle && prevenir) {
                Eleve e = parId.get(l.eleveId());
                String quand = r.date().format(JOUR) + (r.heureDebut() == null ? "" : " a " + r.heureDebut());
                reglages.prevenirParent(e, "ABSENCE".equals(type)
                        ? e.nomComplet() + " a ete absent(e) le " + quand + "."
                        : e.nomComplet() + " est arrive(e) en retard le " + quand + " (" + a.getMinutes() + " min).", "ECOLE_ABSENCE");
                nouvelles++;
            }
        }
        // Eleves sortis de la liste : la saisie de la seance ne les concerne plus.
        deja.values().forEach(absences::delete);
        return nouvelles;
    }

    // ------------------------------------------------------------- absences

    public record AbsenceVue(Long id, Long eleveId, String eleve, String matricule, LocalDate date, LocalTime heureDebut,
                             LocalTime heureFin, String type, int minutes, boolean justifiee, String motif, String saisiPar) {
    }

    @Transactional(readOnly = true)
    public List<AbsenceVue> absences(Long classeId, LocalDate du, LocalDate au) {
        List<AbsenceEleve> l = absences.findByClasseIdAndDateAbsenceBetweenOrderByDateAbsenceDescIdDesc(classeId, du, au);
        return vues(l);
    }

    @Transactional(readOnly = true)
    public List<AbsenceVue> absencesDe(Long eleveId) {
        return vues(absences.findByEleveIdOrderByDateAbsenceDescIdDesc(eleveId));
    }

    public record Justification(boolean justifiee, @Size(max = 255) String motif) {
    }

    public AbsenceVue justifier(Long id, Justification r) {
        AbsenceEleve a = absences.findById(id).orElseThrow(() -> new ResourceNotFoundException("Absence introuvable"));
        a.setJustifiee(r.justifiee());
        a.setMotif(r.motif() == null || r.motif().isBlank() ? null : r.motif().trim());
        return vues(List.of(a)).get(0);
    }

    private List<AbsenceVue> vues(List<AbsenceEleve> l) {
        Map<Long, Eleve> parId = eleves.findAllById(l.stream().map(AbsenceEleve::getEleveId).distinct().toList()).stream()
                .collect(Collectors.toMap(Eleve::getId, Function.identity()));
        return l.stream().map(a -> {
            Eleve e = parId.get(a.getEleveId());
            return new AbsenceVue(a.getId(), a.getEleveId(), e.nomComplet(), e.getMatricule(), a.getDateAbsence(), a.getHeureDebut(),
                    a.getHeureFin(), a.getType(), a.getMinutes(), a.isJustifiee(), a.getMotif(), a.getSaisiPar());
        }).toList();
    }

    // ------------------------------------------------------------- sanctions

    public record SanctionRequete(@NotNull Long eleveId, @NotNull LocalDate date,
                                  @NotNull @Pattern(regexp = "^(AVERTISSEMENT|BLAME|RETENUE|EXCLUSION_TEMPORAIRE|EXCLUSION_DEFINITIVE)$") String type,
                                  @NotBlank @Size(max = 300) String motif, @PositiveOrZero int jours) {
    }

    public record SanctionVue(Long id, Long eleveId, String eleve, LocalDate date, String type, String motif, int jours, String auteur) {
    }

    @Transactional(readOnly = true)
    public List<SanctionVue> sanctions(Long classeId) {
        List<Long> ids = notes.inscrits(classeId).stream().map(Eleve::getId).toList();
        Map<Long, Eleve> parId = eleves.findAllById(ids).stream().collect(Collectors.toMap(Eleve::getId, Function.identity()));
        return sanctions.findByEleveIdInOrderByDateSanctionDescIdDesc(ids).stream()
                .map(s -> new SanctionVue(s.getId(), s.getEleveId(), parId.get(s.getEleveId()).nomComplet(), s.getDateSanction(), s.getType(),
                        s.getMotif(), s.getJours(), s.getAuteur()))
                .toList();
    }

    public void sanctionner(SanctionRequete r, String auteur) {
        Eleve e = eleves.findById(r.eleveId()).orElseThrow(() -> new ResourceNotFoundException("Eleve introuvable"));
        if ("EXCLUSION_TEMPORAIRE".equals(r.type()) && r.jours() < 1) {
            throw new BusinessException("Indiquez le nombre de jours d'exclusion");
        }
        Sanction s = new Sanction();
        s.setEleveId(e.getId());
        s.setDateSanction(r.date());
        s.setType(r.type());
        s.setMotif(r.motif().trim());
        s.setJours(r.jours());
        s.setAuteur(auteur);
        sanctions.save(s);
        if (reglages.reglage().isNotifierAbsences()) {
            reglages.prevenirParent(e, "Sanction pour " + e.nomComplet() + " le " + r.date().format(JOUR) + " : "
                    + r.type().replace('_', ' ').toLowerCase() + (r.jours() > 0 ? " (" + r.jours() + " j)" : "") + ". Motif : "
                    + r.motif().trim() + ".", "ECOLE_SANCTION");
        }
    }

    public void supprimerSanction(Long id) {
        sanctions.deleteById(id);
    }
}
