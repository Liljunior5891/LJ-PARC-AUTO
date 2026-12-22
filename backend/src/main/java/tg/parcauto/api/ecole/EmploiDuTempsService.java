package tg.parcauto.api.ecole;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.personne.Prof;
import tg.parcauto.api.examen.personne.ProfRepository;
import tg.parcauto.api.examen.structure.Classe;
import tg.parcauto.api.examen.structure.ClasseRepository;
import tg.parcauto.api.security.Utilisateur;
import tg.parcauto.api.security.UtilisateurRepository;

import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/** Salles et cours de la semaine, sans chevauchement de classe, de prof ou de salle. */
@Service
@RequiredArgsConstructor
@Transactional
public class EmploiDuTempsService {

    private static final String[] JOURS = {"", "lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche"};

    private final SalleClasseRepository salles;
    private final CoursEdtRepository cours;
    private final ClasseRepository classes;
    private final ProfRepository profs;
    private final UtilisateurRepository utilisateurs;
    private final NotesService notes;

    public record SalleRequete(@NotNull Long etablissementId, @NotBlank @Size(max = 80) String nom, @Positive Integer capacite, boolean actif) {
    }

    public record SalleVue(Long id, Long etablissementId, String nom, Integer capacite, boolean actif) {
    }

    @Transactional(readOnly = true)
    public List<SalleVue> salles(Long etablissementId) {
        return salles.findByEtablissementIdOrderByNomAsc(etablissementId).stream()
                .map(s -> new SalleVue(s.getId(), s.getEtablissementId(), s.getNom(), s.getCapacite(), s.isActif())).toList();
    }

    public void enregistrerSalle(Long id, SalleRequete r) {
        SalleClasse s = id == null ? new SalleClasse() : salles.findById(id).orElseThrow(() -> new ResourceNotFoundException("Salle introuvable"));
        s.setEtablissementId(r.etablissementId());
        s.setNom(r.nom().trim());
        s.setCapacite(r.capacite());
        s.setActif(r.actif());
        salles.save(s);
    }

    public record CoursRequete(@NotNull Long classeId, @NotNull Long matiereId, Long profId, Long salleId,
                               @Min(1) @Max(7) int jour, @NotNull LocalTime heureDebut, @NotNull LocalTime heureFin) {
    }

    public record CoursVue(Long id, Long classeId, String classe, Long matiereId, String matiere, Long profId, String prof,
                           Long salleId, String salle, int jour, LocalTime heureDebut, LocalTime heureFin) {
    }

    /** Cours d'une classe, d'un prof ou d'une salle (un seul filtre a la fois). */
    @Transactional(readOnly = true)
    public List<CoursVue> cours(Long classeId, Long profId, Long salleId) {
        List<CoursEdt> l = classeId != null ? cours.findByClasseId(classeId)
                : profId != null ? cours.findByProfId(profId)
                : salleId != null ? cours.findBySalleId(salleId) : List.of();
        return vues(l);
    }

    public CoursVue enregistrerCours(Long id, CoursRequete r) {
        if (!r.heureFin().isAfter(r.heureDebut())) {
            throw new BusinessException("L'heure de fin doit suivre l'heure de debut");
        }
        classes.findById(r.classeId()).orElseThrow(() -> new ResourceNotFoundException("Classe introuvable"));
        for (CoursEdt x : cours.findByJour(r.jour())) {
            if (x.getId().equals(id) || !chevauche(x, r.heureDebut(), r.heureFin())) {
                continue;
            }
            String quand = " le " + JOURS[r.jour()] + " de " + x.getHeureDebut() + " a " + x.getHeureFin();
            if (x.getClasseId().equals(r.classeId())) {
                throw new BusinessException("La classe a deja cours" + quand);
            }
            if (r.profId() != null && r.profId().equals(x.getProfId())) {
                throw new BusinessException("Ce prof enseigne deja dans une autre classe" + quand);
            }
            if (r.salleId() != null && r.salleId().equals(x.getSalleId())) {
                throw new BusinessException("Cette salle est deja occupee" + quand);
            }
        }
        CoursEdt c = id == null ? new CoursEdt() : cours.findById(id).orElseThrow(() -> new ResourceNotFoundException("Cours introuvable"));
        c.setClasseId(r.classeId());
        c.setMatiereId(r.matiereId());
        c.setProfId(r.profId());
        c.setSalleId(r.salleId());
        c.setJour(r.jour());
        c.setHeureDebut(r.heureDebut());
        c.setHeureFin(r.heureFin());
        return vues(List.of(cours.save(c))).get(0);
    }

    public void supprimerCours(Long id) {
        cours.deleteById(id);
    }

    static boolean chevauche(CoursEdt x, LocalTime debut, LocalTime fin) {
        return x.getHeureDebut().isBefore(fin) && debut.isBefore(x.getHeureFin());
    }

    List<CoursVue> vues(List<CoursEdt> l) {
        Map<Long, String> nomsClasses = classes.findAllById(l.stream().map(CoursEdt::getClasseId).distinct().toList()).stream()
                .collect(Collectors.toMap(Classe::getId, Classe::getNom));
        Map<Long, String> nomsMatieres = notes.nomsMatieres();
        Map<Long, String> nomsSalles = salles.findAllById(l.stream().map(CoursEdt::getSalleId).filter(Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(SalleClasse::getId, SalleClasse::getNom));
        Map<Long, Long> profUtilisateur = profs.findAllById(l.stream().map(CoursEdt::getProfId).filter(Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(Prof::getId, Prof::getUtilisateurId));
        Map<Long, String> nomsUtilisateurs = utilisateurs.findAllById(profUtilisateur.values()).stream()
                .collect(Collectors.toMap(Utilisateur::getId, Utilisateur::nomComplet));
        return l.stream()
                .sorted(Comparator.comparingInt(CoursEdt::getJour).thenComparing(CoursEdt::getHeureDebut))
                .map(c -> new CoursVue(c.getId(), c.getClasseId(), nomsClasses.get(c.getClasseId()), c.getMatiereId(),
                        nomsMatieres.get(c.getMatiereId()), c.getProfId(),
                        c.getProfId() == null ? null : nomsUtilisateurs.get(profUtilisateur.get(c.getProfId())),
                        c.getSalleId(), c.getSalleId() == null ? null : nomsSalles.get(c.getSalleId()), c.getJour(), c.getHeureDebut(),
                        c.getHeureFin()))
                .toList();
    }
}
