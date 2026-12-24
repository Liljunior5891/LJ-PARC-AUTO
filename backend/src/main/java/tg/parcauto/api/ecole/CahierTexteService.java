package tg.parcauto.api.ecole;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.structure.StructureService;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Cahier de texte d'une classe : tenu par les profs, lu par la direction et les parents. */
@Service
@RequiredArgsConstructor
@Transactional
public class CahierTexteService {

    private final CahierTexteRepository cahiers;
    private final NotesService notes;
    private final StructureService structure;

    public record Requete(@NotNull Long classeId, @NotNull Long matiereId, @NotNull LocalDate dateCours,
                          @NotBlank @Size(max = 2000) String lecon, @Size(max = 2000) String devoirs, LocalDate devoirsPour) {
    }

    public record Vue(Long id, Long classeId, Long matiereId, String matiere, LocalDate dateCours, String lecon, String devoirs,
                      LocalDate devoirsPour, String auteur) {
    }

    @Transactional(readOnly = true)
    public List<Vue> lister(Long classeId, LocalDate du, LocalDate au) {
        Map<Long, String> matieres = notes.nomsMatieres();
        return cahiers.findByClasseIdAndDateCoursBetweenOrderByDateCoursDescIdDesc(classeId, du, au).stream()
                .map(c -> new Vue(c.getId(), c.getClasseId(), c.getMatiereId(), matieres.get(c.getMatiereId()), c.getDateCours(), c.getLecon(),
                        c.getDevoirs(), c.getDevoirsPour(), c.getAuteur())).toList();
    }

    public CahierTexte charger(Long id) {
        return cahiers.findById(id).orElseThrow(() -> new ResourceNotFoundException("Lecon introuvable"));
    }

    public void enregistrer(Long id, Requete r, String auteur) {
        if (r.dateCours().isAfter(LocalDate.now(ScolariteService.FUSEAU))) {
            throw new BusinessException("Le cahier se remplit apres le cours : la date ne peut pas etre a venir");
        }
        if (r.devoirsPour() != null && r.devoirsPour().isBefore(r.dateCours())) {
            throw new BusinessException("Les devoirs se rendent apres le cours");
        }
        structure.classe(r.classeId());
        structure.matiere(r.matiereId());
        CahierTexte c = id == null ? new CahierTexte() : charger(id);
        c.setClasseId(r.classeId());
        c.setMatiereId(r.matiereId());
        c.setDateCours(r.dateCours());
        c.setLecon(r.lecon().trim());
        boolean sans = ScolariteService.vide(r.devoirs());
        c.setDevoirs(sans ? null : r.devoirs().trim());
        c.setDevoirsPour(sans ? null : r.devoirsPour());
        if (id == null) {
            c.setAuteur(auteur);
        }
        cahiers.save(c);
    }

    public void supprimer(Long id) {
        cahiers.delete(charger(id));
    }
}
