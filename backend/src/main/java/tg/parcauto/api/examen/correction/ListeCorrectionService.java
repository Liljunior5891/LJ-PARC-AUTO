package tg.parcauto.api.examen.correction;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenService;
import tg.parcauto.api.examen.epreuve.Question;
import tg.parcauto.api.examen.epreuve.QuestionRepository;
import tg.parcauto.api.examen.epreuve.TypeExamen;
import tg.parcauto.api.examen.passation.Copie;
import tg.parcauto.api.examen.passation.CopieRepository;
import tg.parcauto.api.examen.passation.EtatCorrection;
import tg.parcauto.api.examen.passation.StatutCopie;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.structure.Classe;
import tg.parcauto.api.examen.structure.StructureService;
import tg.parcauto.api.security.Utilisateur;
import tg.parcauto.api.security.UtilisateurRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Copies d'un examen a corriger, avec l'avancement de chaque tour.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ListeCorrectionService {

    private final CopieRepository copies;
    private final QuestionRepository questions;
    private final CorrectionRepository corrections;
    private final EleveRepository eleves;
    private final StructureService structure;
    private final PerimetreExamen perimetre;
    private final UtilisateurRepository utilisateurs;
    private final AttributionCorrectionService attributions;

    public record TourVue(int tour, String correcteur, boolean moi, boolean terminee, BigDecimal total) {
    }

    public record LigneCopie(Long copieId, String libelle, String classe, EtatCorrection etat, BigDecimal note,
                             BigDecimal pointsAuto, boolean remiseTardive, boolean remiseAuto, List<TourVue> tours,
                             /** Tour que l'utilisateur prendrait en ouvrant la copie ; nul s'il ne peut que la lire. */
                             Integer monTour) {
    }

    public record ListeCorrection(Long examenId, String titre, TypeExamen type, BigDecimal noteSur,
                                  BigDecimal totalPoints, boolean anonyme, boolean doubleCorrection,
                                  BigDecimal ecartArbitrage, boolean notesPubliees, Instant notesPublieesLe,
                                  boolean corrigeVisible, boolean arbitre, boolean fenetreOuverte, long enCours,
                                  long aCorriger, long secondTour, long arbitrage, long corrigees,
                                  List<LigneCopie> copies) {
    }

    @Transactional(readOnly = true)
    public ListeCorrection liste(Long examenId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen x = attributions.corrigeable(examenId, pe, utilisateurId);
        boolean arbitre = perimetre.arbitre(pe, x, utilisateurId);
        boolean anonyme = anonyme(x);
        List<Copie> toutes = copies.findByExamenId(examenId);
        List<Copie> remises = rangees(x, toutes.stream().filter(c -> c.getStatut() == StatutCopie.REMISE).toList());
        Map<Long, Eleve> parEleve = eleves(remises);
        Map<Long, Classe> classes = classes(parEleve.values());
        Map<Long, List<Correction>> parCopie = remises.isEmpty() ? Map.of()
                : corrections.findByCopieIdIn(remises.stream().map(Copie::getId).toList()).stream()
                .collect(Collectors.groupingBy(Correction::getCopieId));
        Map<Long, String> noms = noms(parCopie.values().stream().flatMap(List::stream).map(Correction::getCorrecteurId).toList());
        List<LigneCopie> lignes = new ArrayList<>();
        for (Copie c : remises) {
            List<Correction> cs = parCopie.getOrDefault(c.getId(), List.of());
            Eleve e = parEleve.get(c.getEleveId());
            AttributionCorrectionService.Choix choix = AttributionCorrectionService.choisir(x, c, cs, utilisateurId, arbitre);
            List<TourVue> tours = cs.stream().sorted(Comparator.comparingInt(Correction::getTour))
                    .map(k -> new TourVue(k.getTour(), noms.get(k.getCorrecteurId()), k.getCorrecteurId().equals(utilisateurId),
                            k.isTerminee(),
                            // En double correction, chacun ignore la note de l'autre ; l'arbitre voit tout.
                            arbitre || !x.isDoubleCorrection() || k.getCorrecteurId().equals(utilisateurId) ? k.getTotal() : null))
                    .toList();
            lignes.add(new LigneCopie(c.getId(), libelle(c, e, anonyme), anonyme ? null : nomClasse(e, classes),
                    c.getEtatCorrection(), c.getNote(), c.getPointsAuto(), c.isRemiseTardive(), c.isRemiseAuto(), tours,
                    choix.lectureSeule() == null && !x.isNotesPubliees() ? choix.tour() : null));
        }
        Instant maintenant = Instant.now();
        String phase = ExamenService.phase(x, maintenant);
        return new ListeCorrection(x.getId(), x.getTitre(), x.getType(), x.getNoteSur(), totalPoints(x.getId()), anonyme,
                x.isDoubleCorrection(), x.getEcartArbitrage(), x.isNotesPubliees(), x.getNotesPublieesLe(),
                x.isCorrigeVisible(), arbitre, phase.equals("OUVERT") || phase.equals("A_VENIR"),
                toutes.stream().filter(c -> c.getStatut() != StatutCopie.REMISE).count(),
                compter(remises, EtatCorrection.A_CORRIGER), compter(remises, EtatCorrection.SECOND_TOUR),
                compter(remises, EtatCorrection.ARBITRAGE), compter(remises, EtatCorrection.CORRIGEE), lignes);
    }

    /** Anonymat en vigueur : demande par l'examen, et notes pas encore publiees. */
    public static boolean anonyme(Examen x) {
        return x.isAnonymat() && !x.isNotesPubliees();
    }

    List<Copie> rangees(Examen x, List<Copie> liste) {
        if (anonyme(x)) {
            return liste.stream().sorted(Comparator.comparing(Copie::getNumeroAnonyme)).toList();
        }
        Map<Long, Eleve> parEleve = eleves(liste);
        return liste.stream().sorted(Comparator.comparing(c -> {
            Eleve e = parEleve.get(c.getEleveId());
            return e == null ? "" : e.nomComplet().toLowerCase();
        })).toList();
    }

    private Map<Long, Eleve> eleves(List<Copie> liste) {
        return eleves.findAllById(liste.stream().map(Copie::getEleveId).distinct().toList()).stream()
                .collect(Collectors.toMap(Eleve::getId, Function.identity()));
    }

    Map<Long, Classe> classes(java.util.Collection<Eleve> liste) {
        return structure.classesParId(liste.stream().map(Eleve::getClasseId).filter(Objects::nonNull)
                .collect(Collectors.toSet()));
    }

    static String nomClasse(Eleve e, Map<Long, Classe> classes) {
        Classe cl = e == null || e.getClasseId() == null ? null : classes.get(e.getClasseId());
        return cl == null ? null : cl.getNom();
    }

    static String libelle(Copie c, Eleve e, boolean anonyme) {
        if (anonyme || e == null) {
            return "Copie " + c.getNumeroAnonyme();
        }
        return e.nomComplet() + " (" + e.getMatricule() + ")";
    }

    Map<Long, String> noms(List<Long> ids) {
        return utilisateurs.findAllById(ids.stream().distinct().toList()).stream()
                .collect(Collectors.toMap(Utilisateur::getId, Utilisateur::nomComplet));
    }

    BigDecimal totalPoints(Long examenId) {
        return questions.findByExamenIdOrderByOrdreAsc(examenId).stream().map(Question::getPoints)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static long compter(List<Copie> liste, EtatCorrection etat) {
        return liste.stream().filter(c -> c.getEtatCorrection() == etat).count();
    }
}
