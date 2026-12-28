package tg.parcauto.api.examen.bilan;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.epreuve.ContenuQuestion;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenService;
import tg.parcauto.api.examen.epreuve.Question;
import tg.parcauto.api.examen.epreuve.QuestionRepository;
import tg.parcauto.api.examen.epreuve.TypeExamen;
import tg.parcauto.api.examen.epreuve.TypeQuestion;
import tg.parcauto.api.examen.passation.Copie;
import tg.parcauto.api.examen.passation.CopieRepository;
import tg.parcauto.api.examen.passation.Reponse;
import tg.parcauto.api.examen.passation.ReponseRepository;
import tg.parcauto.api.examen.passation.StatutCopie;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.structure.Classe;
import tg.parcauto.api.examen.structure.StructureService;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Statistiques d'un examen : repartition des notes, moyenne par classe et, pour
 * chaque question, taux de reussite, reponses absentes et choix les plus coches.
 * Elles portent sur les copies remises ; une question pas encore corrigee a la
 * main est laissee de cote dans sa moyenne.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StatistiquesService {

    private static final int TRANCHES = 10;

    private final ExamenService fichesExamen;
    private final QuestionRepository questions;
    private final CopieRepository copies;
    private final ReponseRepository reponses;
    private final EleveRepository eleves;
    private final StructureService structure;
    private final PerimetreExamen perimetre;

    public record Tranche(String libelle, long nombre) {
    }

    public record ChoixStat(String id, String texte, boolean bonne, long nombre) {
    }

    public record QuestionStat(Long questionId, int numero, TypeQuestion type, String enonce, BigDecimal pointsMax,
                               BigDecimal moyenne, long corrigees, int reussite, int partiel, int echec,
                               int sansReponse, List<ChoixStat> choix) {
    }

    public record ClasseStat(String classe, long attendus, long copies, BigDecimal moyenne) {
    }

    public record Statistiques(Long examenId, String titre, TypeExamen type, BigDecimal noteSur, boolean notesPubliees,
                               long attendus, long copies, long notees, BigDecimal moyenne, BigDecimal mediane,
                               BigDecimal min, BigDecimal max, BigDecimal ecartType, int tauxReussite,
                               List<Tranche> repartition, List<ClasseStat> classes, List<QuestionStat> questions) {
    }

    public Statistiques statistiques(Long examenId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen x = fichesExamen.examen(examenId);
        if (!perimetre.peutCorriger(pe, x, utilisateurId)) {
            throw new AccessDeniedException("Cet examen ne fait pas partie de vos cours");
        }
        List<Copie> remises = copies.findByExamenId(examenId).stream()
                .filter(c -> c.getStatut() == StatutCopie.REMISE).toList();
        List<BigDecimal> notes = remises.stream().map(Copie::getNote).filter(Objects::nonNull).sorted().toList();
        BigDecimal moitie = x.getNoteSur().divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);

        // Classes : eleves attendus (actifs) et copies remises de chacune.
        List<Eleve> attendus = x.getClasses().isEmpty() ? List.of() : eleves.findByClasseIdInAndActifTrue(x.getClasses());
        Map<Long, Eleve> elevesCopies = eleves.findAllById(remises.stream().map(Copie::getEleveId).toList()).stream()
                .collect(Collectors.toMap(Eleve::getId, Function.identity()));
        Map<Long, Classe> classes = structure.classesParId(x.getClasses());
        Map<String, List<BigDecimal>> notesParClasse = new LinkedHashMap<>();
        Map<String, Long> copiesParClasse = new HashMap<>();
        Map<String, Long> attendusParClasse = new HashMap<>();
        for (Long id : x.getClasses()) {
            String nom = classes.containsKey(id) ? classes.get(id).getNom() : "?";
            notesParClasse.put(nom, new ArrayList<>());
            attendusParClasse.put(nom, attendus.stream().filter(e -> id.equals(e.getClasseId())).count());
        }
        for (Copie c : remises) {
            Eleve e = elevesCopies.get(c.getEleveId());
            Classe k = e == null || e.getClasseId() == null ? null : classes.get(e.getClasseId());
            String nom = k == null ? "Candidats libres" : k.getNom();
            notesParClasse.computeIfAbsent(nom, n -> new ArrayList<>());
            copiesParClasse.merge(nom, 1L, Long::sum);
            if (c.getNote() != null) {
                notesParClasse.get(nom).add(c.getNote());
            }
        }
        List<ClasseStat> parClasse = notesParClasse.entrySet().stream()
                .map(en -> new ClasseStat(en.getKey(), attendusParClasse.getOrDefault(en.getKey(), 0L),
                        copiesParClasse.getOrDefault(en.getKey(), 0L), moyenne(en.getValue())))
                .sorted(Comparator.comparing(ClasseStat::classe)).toList();

        return new Statistiques(x.getId(), x.getTitre(), x.getType(), x.getNoteSur(), x.isNotesPubliees(),
                attendus.size(), remises.size(), notes.size(), moyenne(notes), mediane(notes),
                notes.isEmpty() ? null : notes.get(0), notes.isEmpty() ? null : notes.get(notes.size() - 1),
                ecartType(notes), notes.isEmpty() ? 0 : pourcent(notes.stream().filter(n -> n.compareTo(moitie) >= 0).count(), notes.size()),
                repartition(notes, x.getNoteSur()), parClasse, questions(x, remises));
    }

    private List<QuestionStat> questions(Examen x, List<Copie> remises) {
        Map<Long, List<Reponse>> parQuestion = new HashMap<>();
        for (Copie c : remises) {
            for (Reponse r : reponses.findByCopieId(c.getId())) {
                parQuestion.computeIfAbsent(r.getQuestionId(), k -> new ArrayList<>()).add(r);
            }
        }
        int total = remises.size();
        List<QuestionStat> vues = new ArrayList<>();
        int numero = 1;
        for (Question q : questions.findByExamenIdOrderByOrdreAsc(x.getId())) {
            List<Reponse> liste = parQuestion.getOrDefault(q.getId(), List.of());
            List<Reponse> donnees = liste.stream().filter(r -> r.getValeur() != null || r.getFichierChemin() != null).toList();
            List<BigDecimal> points = donnees.stream().filter(r -> r.getPoints() != null).map(Reponse::getPoints).toList();
            // Une copie sans reponse a cette question compte 0 point (deja corrigee) si la question est automatique.
            long sansReponse = total - donnees.size();
            long corrigees = points.size() + (q.getType().isAutomatique() ? sansReponse : 0);
            long reussite = points.stream().filter(p -> p.compareTo(q.getPoints()) >= 0 && q.getPoints().signum() > 0).count();
            long nul = points.stream().filter(p -> p.signum() == 0).count() + (q.getType().isAutomatique() ? sansReponse : 0);
            long partiel = points.size() - reussite - points.stream().filter(p -> p.signum() == 0).count();
            BigDecimal somme = points.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal moyenne = corrigees == 0 ? null : somme.divide(BigDecimal.valueOf(corrigees), 2, RoundingMode.HALF_UP);
            String enonce = q.getEnonce().replaceAll("<[^>]*>", " ").replaceAll("\\s+", " ").trim();
            vues.add(new QuestionStat(q.getId(), numero++, q.getType(),
                    enonce.length() > 160 ? enonce.substring(0, 157) + "..." : enonce, q.getPoints(), moyenne, corrigees,
                    pourcent(reussite, corrigees), pourcent(Math.max(0, partiel), corrigees), pourcent(nul, corrigees),
                    pourcent(sansReponse, total), choix(q, donnees)));
        }
        return vues;
    }

    /** Nombre d'eleves ayant coche chaque choix (QCM, vrai ou faux). */
    private static List<ChoixStat> choix(Question q, List<Reponse> donnees) {
        JsonNode d = ContenuQuestion.lire(q.getDonnees());
        Map<String, Long> comptes = new HashMap<>();
        for (Reponse r : donnees) {
            if (r.getValeur() == null) {
                continue;
            }
            JsonNode v = ContenuQuestion.lire(r.getValeur());
            if (v.isArray()) {
                v.forEach(i -> comptes.merge(i.asText(), 1L, Long::sum));
            } else if (!v.isNull()) {
                comptes.merge(v.asText(), 1L, Long::sum);
            }
        }
        List<ChoixStat> liste = new ArrayList<>();
        switch (q.getType()) {
            case QCM_UNIQUE, QCM_MULTIPLE -> {
                List<String> bonnes = ContenuQuestion.listeDe(d.get("bonnes"));
                for (JsonNode c : d.path("choix")) {
                    String id = c.path("id").asText();
                    liste.add(new ChoixStat(id, c.path("texte").asText(), bonnes.contains(id), comptes.getOrDefault(id, 0L)));
                }
            }
            case VRAI_FAUX -> {
                boolean bonne = d.path("bonne").asBoolean();
                liste.add(new ChoixStat("true", "Vrai", bonne, comptes.getOrDefault("true", 0L)));
                liste.add(new ChoixStat("false", "Faux", !bonne, comptes.getOrDefault("false", 0L)));
            }
            default -> {
            }
        }
        return liste;
    }

    private static List<Tranche> repartition(List<BigDecimal> notes, BigDecimal noteSur) {
        BigDecimal pas = noteSur.divide(BigDecimal.valueOf(TRANCHES), 4, RoundingMode.HALF_UP);
        long[] comptes = new long[TRANCHES];
        for (BigDecimal n : notes) {
            int i = pas.signum() == 0 ? 0 : n.divide(pas, 0, RoundingMode.FLOOR).intValue();
            comptes[Math.max(0, Math.min(TRANCHES - 1, i))]++;
        }
        List<Tranche> liste = new ArrayList<>();
        for (int i = 0; i < TRANCHES; i++) {
            liste.add(new Tranche(texte(pas.multiply(BigDecimal.valueOf(i))) + "–" + texte(pas.multiply(BigDecimal.valueOf(i + 1L))),
                    comptes[i]));
        }
        return liste;
    }

    private static String texte(BigDecimal v) {
        return v.setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    static BigDecimal moyenne(List<BigDecimal> notes) {
        return notes.isEmpty() ? null : notes.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(notes.size()), 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal mediane(List<BigDecimal> tries) {
        if (tries.isEmpty()) {
            return null;
        }
        int m = tries.size() / 2;
        return tries.size() % 2 == 1 ? tries.get(m)
                : tries.get(m - 1).add(tries.get(m)).divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal ecartType(List<BigDecimal> notes) {
        if (notes.size() < 2) {
            return null;
        }
        BigDecimal moy = notes.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(notes.size()), 6, RoundingMode.HALF_UP);
        BigDecimal variance = notes.stream().map(n -> n.subtract(moy).pow(2)).reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(notes.size()), 6, RoundingMode.HALF_UP);
        return variance.sqrt(MathContext.DECIMAL64).setScale(2, RoundingMode.HALF_UP);
    }

    private static int pourcent(long part, long total) {
        return total == 0 ? 0 : (int) Math.round(part * 100.0 / total);
    }
}
