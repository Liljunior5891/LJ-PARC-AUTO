package tg.parcauto.api.examen.passation;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenService;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.structure.Classe;
import tg.parcauto.api.examen.structure.StructureService;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Suivi des copies d'un examen : qui a commence, qui est sorti, qui a remis ;
 * journal d'incidents de chaque copie ; deblocage et temps ajoute.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class SuiviCopiesService {

    private final CopieRepository copies;
    private final IncidentCopieRepository incidents;
    private final EleveRepository eleves;
    private final ExamenService examens;
    private final StructureService structure;
    private final PerimetreExamen perimetre;
    private final PassationService passation;

    public record LigneSuivi(Long eleveId, String matricule, String eleve, String classe, boolean tiersTemps,
                             Long copieId, String etat, Instant commenceeLe, Instant finPrevue, Instant remiseLe,
                             boolean remiseAuto, String motifRemise, boolean remiseTardive, int sorties,
                             long incidents, BigDecimal pointsAuto, boolean aCorriger, BigDecimal note) {
    }

    public record Suivi(Long examenId, String titre, String phase, int sortiesTolerees, Instant maintenant,
                        long attendus, long commences, long enCours, long verrouillees, long remises,
                        List<LigneSuivi> lignes) {
    }

    public record IncidentVue(Long id, String type, Instant survenuLe, String detail) {
    }

    /** Toutes les copies, et les eleves attendus qui n'ont pas commence. */
    @Transactional(readOnly = true)
    public Suivi suivi(Long examenId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen x = visible(examenId, pe, utilisateurId);
        List<Eleve> attendus = eleves.findByClasseIdInAndActifTrue(x.getClasses());
        List<Copie> liste = copies.findByExamenId(examenId);
        Map<Long, Copie> parEleve = liste.stream().collect(Collectors.toMap(Copie::getEleveId, Function.identity()));
        Map<Long, Long> nbIncidents = liste.isEmpty() ? Map.of()
                : incidents.compterParCopie(liste.stream().map(Copie::getId).toList()).stream()
                .collect(Collectors.toMap(o -> (Long) o[0], o -> (Long) o[1]));
        // Un eleve change de classe apres avoir compose : sa copie reste listee.
        List<Long> horsClasse = parEleve.keySet().stream()
                .filter(id -> attendus.stream().noneMatch(e -> e.getId().equals(id))).toList();
        List<Eleve> tous = new ArrayList<>(attendus);
        tous.addAll(eleves.findAllById(horsClasse));
        Map<Long, Classe> classes = structure.classesParId(tous.stream().map(Eleve::getClasseId)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet()));
        Instant maintenant = Instant.now();
        boolean fenetreFinie = maintenant.isAfter(x.getFin());
        List<LigneSuivi> lignes = tous.stream().map(e -> {
            Copie c = parEleve.get(e.getId());
            Classe cl = e.getClasseId() == null ? null : classes.get(e.getClasseId());
            String etat = c == null ? (fenetreFinie ? "ABSENT" : "PAS_COMMENCE")
                    : c.getStatut() == StatutCopie.EN_COURS && maintenant.isAfter(c.getFinPrevue()) ? "TEMPS_ECOULE"
                    : c.getStatut().name();
            return new LigneSuivi(e.getId(), e.getMatricule(), e.nomComplet(), cl == null ? null : cl.getNom(),
                    e.isTiersTemps(), c == null ? null : c.getId(), etat,
                    c == null ? null : c.getCommenceeLe(), c == null ? null : c.getFinPrevue(),
                    c == null ? null : c.getRemiseLe(), c != null && c.isRemiseAuto(), c == null ? null : c.getMotifRemise(),
                    c != null && c.isRemiseTardive(), c == null ? 0 : c.getSorties(),
                    c == null ? 0 : nbIncidents.getOrDefault(c.getId(), 0L),
                    c == null ? null : c.getPointsAuto(), c != null && c.isACorriger(), c == null ? null : c.getNote());
        }).sorted(Comparator.comparing(LigneSuivi::eleve, String.CASE_INSENSITIVE_ORDER)).toList();
        return new Suivi(x.getId(), x.getTitre(), ExamenService.phase(x, maintenant), x.getSortiesTolerees(), maintenant,
                attendus.size(), liste.size(),
                liste.stream().filter(c -> c.getStatut() == StatutCopie.EN_COURS).count(),
                liste.stream().filter(c -> c.getStatut() == StatutCopie.VERROUILLEE).count(),
                liste.stream().filter(c -> c.getStatut() == StatutCopie.REMISE).count(),
                lignes);
    }

    @Transactional(readOnly = true)
    public List<IncidentVue> incidents(Long copieId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Copie c = copie(copieId, pe, utilisateurId);
        return incidents.findByCopieIdOrderBySurvenuLeAsc(c.getId()).stream()
                .map(i -> new IncidentVue(i.getId(), i.getType(), i.getSurvenuLe(), i.getDetail())).toList();
    }

    /** Debloque une copie verrouillee ; une nouvelle sortie la rebloque. */
    public void debloquer(Long copieId, String qui, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        exigerSurveillance(pe);
        Copie c = copie(copieId, pe, utilisateurId);
        if (c.getStatut() != StatutCopie.VERROUILLEE) {
            throw new BusinessException("Cette copie n'est pas bloquee");
        }
        c.setStatut(StatutCopie.EN_COURS);
        passation.noterServeur(c, "DEBLOCAGE", "Debloquee par " + qui);
    }

    /** Temps supplementaire pour un eleve (incident technique, retard justifie). */
    public void ajouterTemps(Long copieId, int minutes, String qui, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        exigerSurveillance(pe);
        if (minutes < 1 || minutes > 240) {
            throw new BusinessException("Ajoutez de 1 a 240 minutes");
        }
        Copie c = copie(copieId, pe, utilisateurId);
        if (c.getStatut() == StatutCopie.REMISE) {
            throw new BusinessException("Cette copie est deja remise");
        }
        Instant base = c.getFinPrevue().isBefore(Instant.now()) ? Instant.now() : c.getFinPrevue();
        c.setFinPrevue(base.plus(Duration.ofMinutes(minutes)));
        c.setMinutesAjoutees(c.getMinutesAjoutees() + minutes);
        passation.noterServeur(c, "TEMPS_AJOUTE", minutes + " min ajoutees par " + qui);
    }

    /** Remet une copie a la place de l'eleve (il est parti, l'appareil est en panne). */
    public void remettre(Long copieId, String qui, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        exigerSurveillance(pe);
        Copie c = copie(copieId, pe, utilisateurId);
        if (c.getStatut() == StatutCopie.REMISE) {
            throw new BusinessException("Cette copie est deja remise");
        }
        passation.remettre(c, examens.examen(c.getExamenId()), true, "Remise par " + qui);
    }

    /**
     * Administrateur, surveillant, ou prof sur ses propres examens (le profil est
     * filtre par le controleur, l'examen par {@link #copie}) ; un correcteur seul n'agit pas.
     */
    private static void exigerSurveillance(PerimetreExamen.Perimetre pe) {
        if (!pe.admin() && pe.profId() == null && !pe.lecteur()) {
            throw new AccessDeniedException("Reserve aux surveillants");
        }
    }

    private Copie copie(Long copieId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Copie c = copies.findById(copieId).orElseThrow(() -> ResourceNotFoundException.of("Copie", copieId));
        visible(c.getExamenId(), pe, utilisateurId);
        return c;
    }

    private Examen visible(Long examenId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen x = examens.examen(examenId);
        if (!perimetre.voit(pe, x, utilisateurId)) {
            throw new AccessDeniedException("Cet examen ne fait pas partie de vos cours");
        }
        return x;
    }
}
