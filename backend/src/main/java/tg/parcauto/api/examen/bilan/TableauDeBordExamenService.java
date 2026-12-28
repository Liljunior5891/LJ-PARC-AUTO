package tg.parcauto.api.examen.bilan;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenRepository;
import tg.parcauto.api.examen.epreuve.ExamenService;
import tg.parcauto.api.examen.epreuve.TypeExamen;
import tg.parcauto.api.examen.passation.Copie;
import tg.parcauto.api.examen.passation.CopieRepository;
import tg.parcauto.api.examen.passation.EtatCorrection;
import tg.parcauto.api.examen.passation.ExamensEleveService;
import tg.parcauto.api.examen.passation.StatutCopie;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.structure.Classe;
import tg.parcauto.api.examen.structure.Matiere;
import tg.parcauto.api.examen.structure.StructureService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Tableaux de bord de Nova Examen. Le prof ne voit que les examens de ses cours
 * (l'administrateur, tout l'etablissement) ; l'eleve, uniquement ses propres
 * notes, comparees aux moyennes de sa classe.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TableauDeBordExamenService {

    private static final BigDecimal VINGT = BigDecimal.valueOf(20);
    private static final BigDecimal DIX = BigDecimal.TEN;
    private static final Set<EtatCorrection> A_CORRIGER =
            Set.of(EtatCorrection.A_CORRIGER, EtatCorrection.SECOND_TOUR, EtatCorrection.ARBITRAGE);

    private final ExamenRepository examens;
    private final CopieRepository copies;
    private final EleveRepository eleves;
    private final StructureService structure;
    private final PerimetreExamen perimetre;
    private final BulletinService bulletins;
    private final ExamensEleveService examensEleve;

    // ================================================================ prof et administrateur

    public record ExamenProche(Long id, String titre, String matiere, Instant debut, Instant fin, String phase,
                               long copies) {
    }

    public record ACorriger(Long examenId, String titre, String matiere, long copies) {
    }

    public record ClasseMatiere(String classe, String matiere, BigDecimal moyenne, int reussite, int notes) {
    }

    public record EleveEnDifficulte(Long id, String nom, String matricule, String classe, BigDecimal moyenne,
                                    int notes) {
    }

    public record TableauProf(long examensAVenir, long examensEnCours, long copiesACorriger, BigDecimal moyenne,
                              int reussite, List<ExamenProche> prochains, List<ACorriger> aCorriger,
                              List<ClasseMatiere> resultats, List<EleveEnDifficulte> enDifficulte,
                              /** Ce que le profil a le droit de voir : notes (admin, prof) et copies a corriger. */
                              boolean voitNotes, boolean corrige) {
    }

    public TableauProf prof(Long etablissementId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Instant maintenant = Instant.now();
        List<Examen> miens = examens.findByEtablissementIdOrderByDebutDesc(etablissementId).stream()
                .filter(x -> perimetre.voit(pe, x, utilisateurId)).toList();
        Map<Long, Matiere> matieres = structure.matieresParId(miens.stream().map(Examen::getMatiereId).collect(Collectors.toSet()));
        java.util.function.Function<Examen, String> nomMatiere = x -> {
            Matiere m = matieres.get(x.getMatiereId());
            return m == null ? "" : m.getNom();
        };

        List<ExamenProche> prochains = miens.stream()
                .filter(x -> Set.of("A_VENIR", "OUVERT").contains(ExamenService.phase(x, maintenant)))
                .sorted(Comparator.comparing(Examen::getDebut)).limit(8)
                .map(x -> new ExamenProche(x.getId(), x.getTitre(), nomMatiere.apply(x), x.getDebut(), x.getFin(),
                        ExamenService.phase(x, maintenant), copies.countByExamenId(x.getId())))
                .toList();
        // Habilitations : le surveillant ne voit ni notes ni copies ; le correcteur, les copies mais pas les notes ;
        // le prof, les notes de ses seules classes (meme s'il est aussi correcteur) ; l'administrateur, tout.
        boolean voitNotes = pe.admin() || pe.profId() != null;
        boolean corrige = pe.admin() || pe.correcteur() || pe.profId() != null;
        List<ACorriger> aCorriger = new ArrayList<>();
        for (Examen x : miens) {
            if (!perimetre.peutCorriger(pe, x, utilisateurId)) {
                continue;
            }
            long n = x.isNotesPubliees() ? 0 : copies.countByExamenIdAndEtatCorrectionIn(x.getId(), A_CORRIGER);
            if (n > 0) {
                aCorriger.add(new ACorriger(x.getId(), x.getTitre(), nomMatiere.apply(x), n));
            }
        }

        // Notes publiees des devoirs et examens, ramenees sur 20.
        Map<List<String>, List<BigDecimal>> parClasseMatiere = new HashMap<>();
        Map<Long, List<BigDecimal>> parEleve = new HashMap<>();
        List<BigDecimal> toutes = new ArrayList<>();
        Set<Long> idsEleves = new HashSet<>();
        Map<Long, Long> classeDeCopie = new HashMap<>();
        List<Object[]> notes = new ArrayList<>();
        for (Examen x : miens) {
            // Notes : l'admin voit tout ; le prof, seulement les examens de ses cours (meme s'il est aussi
            // surveillant ou correcteur, ce qui lui donne la liste de tous les examens).
            if (!voitNotes || (!pe.admin() && !perimetre.enseigne(pe, x, utilisateurId))
                    || !x.isNotesPubliees() || (x.getType() != TypeExamen.DEVOIR && x.getType() != TypeExamen.EXAMEN)) {
                continue;
            }
            for (Copie c : copies.findByExamenId(x.getId())) {
                if (c.getStatut() == StatutCopie.REMISE && c.getNote() != null) {
                    notes.add(new Object[]{x, c, c.getNote().multiply(VINGT).divide(x.getNoteSur(), 2, RoundingMode.HALF_UP)});
                    idsEleves.add(c.getEleveId());
                }
            }
        }
        Map<Long, Eleve> parId = eleves.findAllById(idsEleves).stream().collect(Collectors.toMap(Eleve::getId, e -> e));
        Map<Long, Classe> classes = structure.classesParId(parId.values().stream().map(Eleve::getClasseId)
                .filter(Objects::nonNull).collect(Collectors.toSet()));
        for (Object[] n : notes) {
            Examen x = (Examen) n[0];
            Copie c = (Copie) n[1];
            BigDecimal sur20 = (BigDecimal) n[2];
            Eleve e = parId.get(c.getEleveId());
            Classe cl = e == null || e.getClasseId() == null ? null : classes.get(e.getClasseId());
            // Le prof ne voit que les classes ou il enseigne.
            if (cl == null || (!pe.admin() && !pe.classes().contains(cl.getId()))) {
                continue;
            }
            classeDeCopie.put(c.getEleveId(), cl.getId());
            parClasseMatiere.computeIfAbsent(List.of(cl.getNom(), nomMatiere.apply(x)), k -> new ArrayList<>()).add(sur20);
            parEleve.computeIfAbsent(c.getEleveId(), k -> new ArrayList<>()).add(sur20);
            toutes.add(sur20);
        }
        List<ClasseMatiere> resultats = parClasseMatiere.entrySet().stream().map(en -> {
            List<String> k = en.getKey();
            return new ClasseMatiere(k.get(0), k.get(1), StatistiquesService.moyenne(en.getValue()), reussite(en.getValue()),
                    en.getValue().size());
        }).sorted(Comparator.comparing(ClasseMatiere::classe).thenComparing(ClasseMatiere::matiere)).toList();
        List<EleveEnDifficulte> enDifficulte = parEleve.entrySet().stream()
                .map(en -> {
                    Eleve e = parId.get(en.getKey());
                    Classe cl = classes.get(classeDeCopie.get(en.getKey()));
                    return new EleveEnDifficulte(e.getId(), e.nomComplet(), e.getMatricule(), cl == null ? null : cl.getNom(),
                            StatistiquesService.moyenne(en.getValue()), en.getValue().size());
                })
                .filter(v -> v.moyenne() != null && v.moyenne().compareTo(DIX) < 0)
                .sorted(Comparator.comparing(EleveEnDifficulte::moyenne)).limit(10).toList();

        long aVenir = miens.stream().filter(x -> ExamenService.phase(x, maintenant).equals("A_VENIR")).count();
        long enCours = miens.stream().filter(x -> ExamenService.phase(x, maintenant).equals("OUVERT")).count();
        return new TableauProf(aVenir, enCours, aCorriger.stream().mapToLong(ACorriger::copies).sum(),
                StatistiquesService.moyenne(toutes), reussite(toutes), prochains, aCorriger, resultats, enDifficulte,
                voitNotes, corrige);
    }

    /** Part des notes a 10/20 ou plus, en pourcentage. */
    static int reussite(List<BigDecimal> notes) {
        if (notes.isEmpty()) {
            return 0;
        }
        long ok = notes.stream().filter(n -> n.compareTo(DIX) >= 0).count();
        return (int) Math.round(ok * 100.0 / notes.size());
    }

    // ================================================================ eleve

    public record MatiereEleve(String matiere, BigDecimal coefficient, BigDecimal moyenne, BigDecimal moyenneClasse) {
    }

    public record NoteEleve(Long copieId, String titre, String matiere, Instant date, BigDecimal note,
                            BigDecimal noteSur, BigDecimal sur20) {
    }

    public record TableauEleve(BigDecimal moyenne, Integer rang, int effectif, BigDecimal moyenneClasse,
                               long examensAVenir, List<ExamensEleveService.ExamenEleve> prochains,
                               List<NoteEleve> notes, List<MatiereEleve> matieres) {
    }

    public TableauEleve eleve(Long eleveId) {
        List<ExamensEleveService.ExamenEleve> liste = examensEleve.mesExamens(eleveId);
        List<ExamensEleveService.ExamenEleve> prochains = liste.stream()
                .filter(x -> Set.of("DISPONIBLE", "A_VENIR", "EN_COURS", "VERROUILLEE").contains(x.etat()) || x.peutModifier())
                .sorted(Comparator.comparing(ExamensEleveService.ExamenEleve::debut)).limit(6).toList();
        List<NoteEleve> notes = liste.stream()
                .filter(x -> x.resultatDisponible() && x.note() != null && x.type() != TypeExamen.ENTRAINEMENT)
                .sorted(Comparator.comparing(ExamensEleveService.ExamenEleve::debut))
                .map(x -> new NoteEleve(x.copieId(), x.titre(), x.matiere(), x.debut(), x.note(), x.noteSur(),
                        x.note().multiply(VINGT).divide(x.noteSur(), 2, RoundingMode.HALF_UP)))
                .toList();

        BigDecimal moyenne = null;
        Integer rang = null;
        int effectif = 0;
        BigDecimal moyenneClasse = null;
        List<MatiereEleve> matieres = List.of();
        Eleve e = eleves.findById(eleveId).orElseThrow();
        if (e.getClasseId() != null) {
            BulletinService.Bulletin b = bulletins.bulletin(e.getClasseId(), null);
            BulletinService.LigneBulletin moi = b.eleves().stream().filter(l -> l.eleveId().equals(eleveId)).findFirst().orElse(null);
            effectif = (int) b.eleves().stream().filter(l -> l.moyenne() != null).count();
            moyenneClasse = b.moyenneClasse();
            if (moi != null) {
                moyenne = moi.moyenne();
                rang = moi.rang();
                List<MatiereEleve> l = new ArrayList<>();
                for (int i = 0; i < b.matieres().size(); i++) {
                    l.add(new MatiereEleve(b.matieres().get(i).nom(), b.matieres().get(i).coefficient(),
                            moi.notes().get(i).moyenne(), b.stats().get(i).moyenne()));
                }
                matieres = l;
            }
        }
        long aVenir = liste.stream().filter(x -> Set.of("DISPONIBLE", "A_VENIR").contains(x.etat())).count();
        return new TableauEleve(moyenne, rang, effectif, moyenneClasse, aVenir, prochains, notes, matieres);
    }
}
