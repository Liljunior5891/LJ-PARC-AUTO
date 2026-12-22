package tg.parcauto.api.ecole;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Calcul des moyennes, sans base de donnees : moyenne d'une matiere (note de
 * classe et composition ponderees), moyenne generale avec coefficients, rangs
 * (ex aequo au meme rang), mentions, et pour l'universite les UE, credits et
 * compensation semestrielle. Toutes les notes sont ramenees sur 20.
 */
public final class CalculNotes {

    private CalculNotes() {
    }

    static final BigDecimal VINGT = BigDecimal.valueOf(20);
    static final BigDecimal DIX = BigDecimal.TEN;

    public record Eval(Long id, Long matiereId, boolean composition, BigDecimal bareme, BigDecimal poids) {
    }

    /** Note d'un eleve ; {@code note} nulle si absent ou pas saisie (non comptee). */
    public record Note(Long evaluationId, Long eleveId, BigDecimal note) {
    }

    public record MoyenneMatiere(Long matiereId, BigDecimal coefficient, BigDecimal noteClasse, BigDecimal composition,
                                 BigDecimal moyenne) {
    }

    public record Resultat(Long eleveId, Map<Long, MoyenneMatiere> matieres, BigDecimal totalCoefficients, BigDecimal totalPoints,
                           BigDecimal moyenne, Integer rang) {
    }

    /**
     * Resultats d'une classe sur une periode. {@code coefficients} : coefficient de
     * chaque matiere (celles absentes comptent pour 1).
     */
    public static List<Resultat> resultats(Collection<Long> eleves, List<Eval> evals, List<Note> notes,
                                           Map<Long, BigDecimal> coefficients, BigDecimal poidsClasse, BigDecimal poidsComposition) {
        Map<Long, Eval> parId = new HashMap<>();
        evals.forEach(e -> parId.put(e.id(), e));
        // eleve -> matiere -> [somme classe, poids classe, somme compo, poids compo]
        Map<Long, Map<Long, BigDecimal[]>> cumul = new HashMap<>();
        for (Note n : notes) {
            Eval e = parId.get(n.evaluationId());
            if (e == null || n.note() == null) {
                continue;
            }
            BigDecimal sur20 = n.note().multiply(VINGT).divide(e.bareme(), 6, RoundingMode.HALF_UP);
            BigDecimal[] c = cumul.computeIfAbsent(n.eleveId(), k -> new HashMap<>())
                    .computeIfAbsent(e.matiereId(), k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
            int k = e.composition() ? 2 : 0;
            c[k] = c[k].add(sur20.multiply(e.poids()));
            c[k + 1] = c[k + 1].add(e.poids());
        }
        List<Resultat> res = new ArrayList<>();
        for (Long eleve : eleves) {
            Map<Long, MoyenneMatiere> mm = new LinkedHashMap<>();
            BigDecimal tc = BigDecimal.ZERO;
            BigDecimal tp = BigDecimal.ZERO;
            for (Map.Entry<Long, BigDecimal[]> x : cumul.getOrDefault(eleve, Map.of()).entrySet()) {
                BigDecimal[] c = x.getValue();
                BigDecimal classe = c[1].signum() > 0 ? c[0].divide(c[1], 6, RoundingMode.HALF_UP) : null;
                BigDecimal compo = c[3].signum() > 0 ? c[2].divide(c[3], 6, RoundingMode.HALF_UP) : null;
                BigDecimal moyenne = combiner(classe, compo, poidsClasse, poidsComposition);
                BigDecimal coef = coefficients.getOrDefault(x.getKey(), BigDecimal.ONE);
                mm.put(x.getKey(), new MoyenneMatiere(x.getKey(), coef, arrondi(classe), arrondi(compo), arrondi(moyenne)));
                if (moyenne != null && coef.signum() > 0) {
                    tc = tc.add(coef);
                    tp = tp.add(moyenne.multiply(coef));
                }
            }
            BigDecimal moyenne = tc.signum() > 0 ? tp.divide(tc, 2, RoundingMode.HALF_UP) : null;
            res.add(new Resultat(eleve, mm, tc, tp.setScale(2, RoundingMode.HALF_UP), moyenne, null));
        }
        Map<Long, Integer> rangs = rangs(res.stream().filter(r -> r.moyenne() != null)
                .collect(LinkedHashMap::new, (m, r) -> m.put(r.eleveId(), r.moyenne()), Map::putAll));
        return res.stream().map(r -> new Resultat(r.eleveId(), r.matieres(), r.totalCoefficients(), r.totalPoints(), r.moyenne(),
                rangs.get(r.eleveId()))).toList();
    }

    /** Moyenne d'une matiere : les deux parts ponderees, ou celle qui existe. */
    static BigDecimal combiner(BigDecimal classe, BigDecimal compo, BigDecimal poidsClasse, BigDecimal poidsComposition) {
        if (classe != null && compo != null && poidsClasse.add(poidsComposition).signum() > 0) {
            return classe.multiply(poidsClasse).add(compo.multiply(poidsComposition))
                    .divide(poidsClasse.add(poidsComposition), 6, RoundingMode.HALF_UP);
        }
        return classe != null ? classe : compo;
    }

    /** Rang de chaque cle d'apres sa valeur, du plus haut au plus bas ; egalite = meme rang (1, 2, 2, 4). */
    public static <K> Map<K, Integer> rangs(Map<K, BigDecimal> valeurs) {
        List<Map.Entry<K, BigDecimal>> tri = new ArrayList<>(valeurs.entrySet());
        tri.sort(Map.Entry.<K, BigDecimal>comparingByValue().reversed());
        Map<K, Integer> r = new HashMap<>();
        for (int i = 0; i < tri.size(); i++) {
            boolean egal = i > 0 && tri.get(i).getValue().compareTo(tri.get(i - 1).getValue()) == 0;
            r.put(tri.get(i).getKey(), egal ? r.get(tri.get(i - 1).getKey()) : i + 1);
        }
        return r;
    }

    public static String mention(BigDecimal moyenne) {
        if (moyenne == null) {
            return null;
        }
        double m = moyenne.doubleValue();
        return m >= 18 ? "Excellent" : m >= 16 ? "Tres bien" : m >= 14 ? "Bien" : m >= 12 ? "Assez bien"
                : m >= 10 ? "Passable" : m >= 8 ? "Insuffisant" : "Faible";
    }

    /** Moyenne simple des moyennes connues (moyenne annuelle des periodes). */
    public static BigDecimal moyenneDe(Collection<BigDecimal> valeurs) {
        List<BigDecimal> l = valeurs.stream().filter(Objects::nonNull).toList();
        if (l.isEmpty()) {
            return null;
        }
        return l.stream().reduce(BigDecimal.ZERO, BigDecimal::add).divide(BigDecimal.valueOf(l.size()), 2, RoundingMode.HALF_UP);
    }

    // ------------------------------------------------------------- universite

    public record Ue(Long id, String code, String nom, BigDecimal credits, List<Long> matieres) {
    }

    public record ResultatUe(Long ueId, String code, String nom, BigDecimal credits, BigDecimal moyenne, boolean acquise,
                             boolean parCompensation) {
    }

    public record ResultatSemestre(List<ResultatUe> ues, BigDecimal moyenne, BigDecimal creditsAcquis, BigDecimal creditsTotal,
                                   boolean valide) {
    }

    /**
     * Semestre LMD : moyenne de chaque UE (matieres ponderees par leur coefficient),
     * UE acquise a 10 ; semestre valide a 10 de moyenne (UE ponderees par leurs
     * credits), et alors toutes ses UE sont acquises par compensation.
     */
    public static ResultatSemestre semestre(List<Ue> ues, Map<Long, MoyenneMatiere> matieres) {
        List<ResultatUe> brut = new ArrayList<>();
        BigDecimal somme = BigDecimal.ZERO;
        BigDecimal credits = BigDecimal.ZERO;
        BigDecimal total = BigDecimal.ZERO;
        for (Ue ue : ues) {
            BigDecimal c = BigDecimal.ZERO;
            BigDecimal p = BigDecimal.ZERO;
            for (Long m : ue.matieres()) {
                MoyenneMatiere mm = matieres.get(m);
                if (mm != null && mm.moyenne() != null) {
                    c = c.add(mm.coefficient());
                    p = p.add(mm.moyenne().multiply(mm.coefficient()));
                }
            }
            BigDecimal moy = c.signum() > 0 ? p.divide(c, 2, RoundingMode.HALF_UP) : null;
            total = total.add(ue.credits());
            if (moy != null) {
                somme = somme.add(moy.multiply(ue.credits()));
                credits = credits.add(ue.credits());
            }
            brut.add(new ResultatUe(ue.id(), ue.code(), ue.nom(), ue.credits(), moy, moy != null && moy.compareTo(DIX) >= 0, false));
        }
        BigDecimal moyenne = credits.signum() > 0 ? somme.divide(credits, 2, RoundingMode.HALF_UP) : null;
        // Compensation seulement quand toutes les UE ont une note.
        boolean complet = brut.stream().allMatch(u -> u.moyenne() != null);
        boolean valide = complet && moyenne != null && moyenne.compareTo(DIX) >= 0;
        List<ResultatUe> res = brut.stream().map(u -> valide && !u.acquise()
                ? new ResultatUe(u.ueId(), u.code(), u.nom(), u.credits(), u.moyenne(), true, true) : u).toList();
        BigDecimal acquis = res.stream().filter(ResultatUe::acquise).map(ResultatUe::credits).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new ResultatSemestre(res, moyenne, acquis, total, valide);
    }

    static BigDecimal arrondi(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP);
    }

}
