package tg.parcauto.api.examen.correction;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.epreuve.ContenuQuestion;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.Question;
import tg.parcauto.api.examen.epreuve.QuestionRepository;
import tg.parcauto.api.examen.epreuve.RenduReponse;
import tg.parcauto.api.examen.epreuve.TypeQuestion;
import tg.parcauto.api.examen.passation.Copie;
import tg.parcauto.api.examen.passation.CopieRepository;
import tg.parcauto.api.examen.passation.EtatCorrection;
import tg.parcauto.api.examen.passation.Reponse;
import tg.parcauto.api.examen.passation.ReponseRepository;
import tg.parcauto.api.examen.passation.StatutCopie;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.parc.document.StockageFichierService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Copie ouverte pour etre corrigee : questions, reponses et points deja donnes.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class FicheCorrectionService {

    private static final JsonNodeFactory F = JsonNodeFactory.instance;

    private final CopieRepository copies;
    private final ReponseRepository reponses;
    private final QuestionRepository questions;
    private final CorrectionRepository corrections;
    private final EleveRepository eleves;
    private final PerimetreExamen perimetre;
    private final StockageFichierService stockage;
    private final AttributionCorrectionService attributions;
    private final ListeCorrectionService listesCorrection;

    public record PointsTour(int tour, String correcteur, BigDecimal points, String commentaire) {
    }

    public record QuestionCorrection(Long questionId, int numero, TypeQuestion type, String enonce,
                                     BigDecimal pointsMax, boolean automatique, boolean repondu, String reponse,
                                     String fichierNom, String attendue, String explication, BigDecimal pointsAuto,
                                     BigDecimal points, String commentaire, List<PointsTour> autresTours) {
    }

    public record FicheCorrection(Long copieId, Long examenId, String titre, String libelle, String classe,
                                  EtatCorrection etat, int tour, boolean doubleCorrection, boolean terminee,
                                  boolean lectureSeule, String motifLectureSeule, BigDecimal noteSur,
                                  BigDecimal totalPoints, BigDecimal note, boolean remiseTardive, String motifRemise,
                                  List<QuestionCorrection> questions, Long precedente, Long suivante) {
    }

    @Transactional(readOnly = true)
    public FicheCorrection ouvrir(Long copieId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Copie c = attributions.copieRemise(copieId);
        Examen x = attributions.corrigeable(c.getExamenId(), pe, utilisateurId);
        boolean arbitre = perimetre.arbitre(pe, x, utilisateurId);
        List<Correction> cs = corrections.findByCopieIdOrderByTourAsc(c.getId());
        AttributionCorrectionService.Choix choix = AttributionCorrectionService.choisir(x, c, cs, utilisateurId, arbitre);
        String lecture = x.isNotesPubliees() ? "Les notes sont publiees : retirez la publication pour corriger"
                : choix.lectureSeule();
        Correction mienne = AttributionCorrectionService.tour(cs, choix.tour());
        JsonNode saisis = mienne == null ? F.objectNode() : ContenuQuestion.lire(mienne.getPoints());
        Map<Long, String> noms = listesCorrection.noms(cs.stream().map(Correction::getCorrecteurId).toList());
        // L'arbitre voit les deux corrections ; en double correction, chaque correcteur ne voit que la sienne.
        List<Correction> visibles = choix.tour() == 3 || (lecture != null && arbitre)
                ? cs.stream().filter(k -> k.getTour() != choix.tour()).toList() : List.of();

        Map<Long, Reponse> parQuestion = reponses.findByCopieId(c.getId()).stream()
                .collect(Collectors.toMap(Reponse::getQuestionId, Function.identity()));
        List<QuestionCorrection> lignes = new ArrayList<>();
        int numero = 1;
        for (Question q : questions.findByExamenIdOrderByOrdreAsc(x.getId())) {
            JsonNode d = ContenuQuestion.lire(q.getDonnees());
            Reponse r = parQuestion.get(q.getId());
            boolean repondu = repondu(r);
            JsonNode saisi = saisis.path(String.valueOf(q.getId()));
            BigDecimal points;
            String commentaire;
            if (mienne != null) {
                points = saisi.hasNonNull("points") ? saisi.get("points").decimalValue() : null;
                commentaire = saisi.path("commentaire").asText(null);
            } else {
                points = prerempli(q, r, choix.tour(), cs);
                commentaire = r == null ? null : r.getCommentaire();
            }
            if (!repondu) {
                points = BigDecimal.ZERO;
            }
            List<PointsTour> autres = visibles.stream().map(k -> {
                JsonNode p = ContenuQuestion.lire(k.getPoints()).path(String.valueOf(q.getId()));
                return new PointsTour(k.getTour(), noms.get(k.getCorrecteurId()),
                        p.hasNonNull("points") ? p.get("points").decimalValue() : null, p.path("commentaire").asText(null));
            }).toList();
            BigDecimal auto = q.getType().isAutomatique()
                    ? ContenuQuestion.corriger(q.getType(), d, r == null || r.getValeur() == null ? null
                    : ContenuQuestion.lire(r.getValeur()), q.getPoints()) : null;
            lignes.add(new QuestionCorrection(q.getId(), numero++, q.getType(), q.getEnonce(), q.getPoints(),
                    q.getType().isAutomatique(), repondu,
                    r == null ? null : RenduReponse.eleve(q.getType(), d,
                            r.getValeur() == null ? null : ContenuQuestion.lire(r.getValeur()), r.getFichierNom()),
                    r == null ? null : r.getFichierNom(), RenduReponse.attendue(q.getType(), d), q.getExplication(),
                    auto, points, commentaire, autres));
        }
        boolean anonyme = ListeCorrectionService.anonyme(x);
        Eleve e = eleves.findById(c.getEleveId()).orElse(null);
        List<Long> ordre = listesCorrection.rangees(x, copies.findByExamenId(x.getId()).stream()
                .filter(k -> k.getStatut() == StatutCopie.REMISE).toList()).stream().map(Copie::getId).toList();
        int i = ordre.indexOf(c.getId());
        return new FicheCorrection(c.getId(), x.getId(), x.getTitre(), ListeCorrectionService.libelle(c, e, anonyme),
                anonyme || e == null ? null : ListeCorrectionService.nomClasse(e, listesCorrection.classes(List.of(e))), c.getEtatCorrection(), choix.tour(),
                x.isDoubleCorrection(), mienne != null && mienne.isTerminee(), lecture != null, lecture,
                x.getNoteSur(), listesCorrection.totalPoints(x.getId()),
                // La note finale reste cachee au correcteur d'une double correction tant que tout n'est pas tranche.
                arbitre || !x.isDoubleCorrection() ? c.getNote() : null,
                c.isRemiseTardive(), c.getMotifRemise(), lignes,
                i > 0 ? ordre.get(i - 1) : null, i >= 0 && i < ordre.size() - 1 ? ordre.get(i + 1) : null);
    }

    /** Points proposes avant toute saisie : correction automatique, ou moyenne des deux tours pour l'arbitre. */
    private static BigDecimal prerempli(Question q, Reponse r, int tour, List<Correction> cs) {
        if (tour == 3) {
            Correction t1 = AttributionCorrectionService.tour(cs, 1);
            Correction t2 = AttributionCorrectionService.tour(cs, 2);
            if (t1 != null && t2 != null) {
                BigDecimal p1 = points(t1, q.getId());
                BigDecimal p2 = points(t2, q.getId());
                if (p1 != null && p2 != null) {
                    return p1.add(p2).divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
                }
            }
            return r == null ? null : r.getPoints();
        }
        if (q.getType().isAutomatique() || tour == 1) {
            return r == null ? null : r.getPoints();
        }
        return null;
    }

    public record Fichier(Resource contenu, String nom) {
    }

    @Transactional(readOnly = true)
    public Fichier fichier(Long copieId, Long questionId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Copie c = attributions.copieRemise(copieId);
        attributions.corrigeable(c.getExamenId(), pe, utilisateurId);
        Reponse r = reponses.findByCopieIdAndQuestionId(c.getId(), questionId)
                .filter(x -> x.getFichierChemin() != null)
                .orElseThrow(() -> new ResourceNotFoundException("Aucun fichier remis pour cette question"));
        return new Fichier(stockage.charger(r.getFichierChemin()), r.getFichierNom());
    }

    static boolean repondu(Reponse r) {
        return r != null && (r.getValeur() != null || r.getFichierChemin() != null);
    }

    private static BigDecimal points(Correction k, Long questionId) {
        return valeur(ContenuQuestion.lire(k.getPoints()).path(String.valueOf(questionId)));
    }

    static BigDecimal valeur(JsonNode n) {
        return n.hasNonNull("points") ? n.get("points").decimalValue() : null;
    }
}
