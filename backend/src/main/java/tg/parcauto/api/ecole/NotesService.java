package tg.parcauto.api.ecole;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.structure.AnneeScolaire;
import tg.parcauto.api.examen.structure.AnneeScolaireRepository;
import tg.parcauto.api.examen.structure.Classe;
import tg.parcauto.api.examen.structure.ClasseRepository;
import tg.parcauto.api.examen.structure.CoefficientClasse;
import tg.parcauto.api.examen.structure.CoefficientClasseRepository;
import tg.parcauto.api.examen.structure.Etablissement;
import tg.parcauto.api.examen.structure.EtablissementRepository;
import tg.parcauto.api.examen.structure.Matiere;
import tg.parcauto.api.examen.structure.MatiereRepository;
import tg.parcauto.api.examen.structure.Periode;
import tg.parcauto.api.examen.structure.PeriodeRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Evaluations, saisie des notes, appreciations, bulletins et publication aux parents. */
@Service
@RequiredArgsConstructor
@Transactional
public class NotesService {

    private final EvaluationRepository evaluations;
    private final NoteEvaluationRepository notes;
    private final AppreciationRepository appreciations;
    private final PublicationBulletinRepository publications;
    private final UniteEnseignementRepository ues;
    private final InscriptionEcoleRepository inscriptions;
    private final AbsenceEleveRepository absences;
    private final SanctionRepository sanctions;
    private final EleveRepository eleves;
    private final ClasseRepository classes;
    private final PeriodeRepository periodes;
    private final AnneeScolaireRepository annees;
    private final MatiereRepository matieres;
    private final CoefficientClasseRepository coefficients;
    private final EtablissementRepository etablissements;
    private final ReglagesEcoleService reglages;

    // ------------------------------------------------------------- evaluations

    public record EvaluationRequete(@NotNull Long classeId, @NotNull Long matiereId, @NotNull Long periodeId,
                                    @NotNull @Pattern(regexp = "^(CLASSE|COMPOSITION)$") String type,
                                    @NotBlank @Size(max = 120) String libelle, @NotNull LocalDate dateEvaluation,
                                    @NotNull @Positive BigDecimal bareme, @NotNull @Positive BigDecimal poids) {
    }

    public record EvaluationVue(Long id, Long classeId, Long matiereId, String matiere, Long periodeId, String type,
                                String libelle, LocalDate dateEvaluation, BigDecimal bareme, BigDecimal poids, String auteur,
                                int notees, int effectif, BigDecimal moyenne) {
    }

    @Transactional(readOnly = true)
    public List<EvaluationVue> evaluations(Long classeId, Long periodeId, Set<Long> matieresVisibles) {
        List<Evaluation> liste = evaluations.findByClasseIdAndPeriodeIdOrderByDateEvaluationAscIdAsc(classeId, periodeId).stream()
                .filter(e -> matieresVisibles == null || matieresVisibles.contains(e.getMatiereId())).toList();
        Map<Long, List<NoteEvaluation>> parEval = notes.findByEvaluationIdIn(liste.stream().map(Evaluation::getId).toList()).stream()
                .collect(Collectors.groupingBy(NoteEvaluation::getEvaluationId));
        int effectif = inscrits(classeId).size();
        Map<Long, String> noms = nomsMatieres();
        return liste.stream().map(e -> {
            List<BigDecimal> v = parEval.getOrDefault(e.getId(), List.of()).stream().map(NoteEvaluation::getNote).filter(Objects::nonNull).toList();
            return new EvaluationVue(e.getId(), e.getClasseId(), e.getMatiereId(), noms.get(e.getMatiereId()), e.getPeriodeId(), e.getType(),
                    e.getLibelle(), e.getDateEvaluation(), e.getBareme(), e.getPoids(), e.getAuteur(), v.size(), effectif,
                    CalculNotes.moyenneDe(v));
        }).toList();
    }

    public Evaluation evaluation(Long id) {
        return evaluations.findById(id).orElseThrow(() -> new ResourceNotFoundException("Evaluation introuvable"));
    }

    public Long creerEvaluation(EvaluationRequete r, Long auteurId, String auteur) {
        Classe c = classe(r.classeId());
        Periode p = periodes.findById(r.periodeId()).orElseThrow(() -> new ResourceNotFoundException("Periode introuvable"));
        if (!Objects.equals(p.getAnneeId(), c.getAnneeId())) {
            throw new BusinessException("Cette periode n'appartient pas a l'annee de la classe");
        }
        Evaluation e = new Evaluation();
        remplir(e, r);
        e.setAuteurId(auteurId);
        e.setAuteur(auteur);
        return evaluations.save(e).getId();
    }

    public void modifierEvaluation(Long id, EvaluationRequete r) {
        Evaluation e = evaluation(id);
        if (!e.getClasseId().equals(r.classeId()) || !e.getMatiereId().equals(r.matiereId())) {
            throw new BusinessException("La classe et la matiere d'une evaluation ne changent pas : creez-en une autre");
        }
        if (r.bareme().compareTo(e.getBareme()) < 0 && notes.findByEvaluationId(id).stream()
                .anyMatch(n -> n.getNote() != null && n.getNote().compareTo(r.bareme()) > 0)) {
            throw new BusinessException("Des notes depassent ce nouveau bareme");
        }
        remplir(e, r);
    }

    public void supprimerEvaluation(Long id) {
        evaluations.delete(evaluation(id));
    }

    private void remplir(Evaluation e, EvaluationRequete r) {
        e.setClasseId(r.classeId());
        e.setMatiereId(r.matiereId());
        e.setPeriodeId(r.periodeId());
        e.setType(r.type());
        e.setLibelle(r.libelle().trim());
        e.setDateEvaluation(r.dateEvaluation());
        e.setBareme(r.bareme());
        e.setPoids(r.poids());
    }

    // ------------------------------------------------------------- saisie

    public record LigneNote(@NotNull Long eleveId, @DecimalMin("0") BigDecimal note, boolean absent) {
    }

    public record LigneSaisie(Long eleveId, String matricule, String eleve, BigDecimal note, boolean absent) {
    }

    public record Saisie(EvaluationVue evaluation, List<LigneSaisie> lignes) {
    }

    @Transactional(readOnly = true)
    public Saisie saisie(Long evaluationId) {
        Evaluation e = evaluation(evaluationId);
        Map<Long, NoteEvaluation> parEleve = notes.findByEvaluationId(evaluationId).stream()
                .collect(Collectors.toMap(NoteEvaluation::getEleveId, n -> n));
        List<LigneSaisie> lignes = inscrits(e.getClasseId()).stream().map(el -> {
            NoteEvaluation n = parEleve.get(el.getId());
            return new LigneSaisie(el.getId(), el.getMatricule(), el.nomComplet(), n == null ? null : n.getNote(), n != null && n.isAbsent());
        }).toList();
        EvaluationVue v = evaluations(e.getClasseId(), e.getPeriodeId(), null).stream().filter(x -> x.id().equals(evaluationId)).findFirst().orElseThrow();
        return new Saisie(v, lignes);
    }

    public Saisie enregistrerNotes(Long evaluationId, List<@Valid LigneNote> lignes) {
        Evaluation e = evaluation(evaluationId);
        Set<Long> inscrits = inscrits(e.getClasseId()).stream().map(Eleve::getId).collect(Collectors.toSet());
        Map<Long, NoteEvaluation> existantes = notes.findByEvaluationId(evaluationId).stream()
                .collect(Collectors.toMap(NoteEvaluation::getEleveId, n -> n));
        for (LigneNote l : lignes) {
            if (!inscrits.contains(l.eleveId())) {
                throw new BusinessException("Un eleve de la liste n'est pas inscrit dans cette classe");
            }
            if (l.note() != null && l.note().compareTo(e.getBareme()) > 0) {
                throw new BusinessException("Une note depasse le bareme (" + e.getBareme().stripTrailingZeros().toPlainString() + ")");
            }
            NoteEvaluation n = existantes.get(l.eleveId());
            if (l.note() == null && !l.absent()) {
                if (n != null) {
                    notes.delete(n);
                }
                continue;
            }
            if (n == null) {
                n = new NoteEvaluation();
                n.setEvaluationId(evaluationId);
                n.setEleveId(l.eleveId());
            }
            n.setAbsent(l.absent());
            n.setNote(l.absent() ? null : l.note());
            notes.save(n);
        }
        return saisie(evaluationId);
    }

    // ------------------------------------------------------------- appreciations

    public record AppreciationRequete(@NotNull Long eleveId, @NotNull Long periodeId, Long matiereId, @Size(max = 300) String texte) {
    }

    public void apprecier(AppreciationRequete r) {
        Appreciation a = appreciations.findByPeriodeIdAndEleveIdIn(r.periodeId(), List.of(r.eleveId())).stream()
                .filter(x -> Objects.equals(x.getMatiereId(), r.matiereId())).findFirst().orElse(null);
        if (r.texte() == null || r.texte().isBlank()) {
            if (a != null) {
                appreciations.delete(a);
            }
            return;
        }
        if (a == null) {
            a = new Appreciation();
            a.setEleveId(r.eleveId());
            a.setPeriodeId(r.periodeId());
            a.setMatiereId(r.matiereId());
        }
        a.setTexte(r.texte().trim());
        appreciations.save(a);
    }

    // ------------------------------------------------------------- bulletins

    public record LigneBulletin(Long matiereId, String matiere, BigDecimal coefficient, BigDecimal noteClasse,
                                BigDecimal composition, BigDecimal moyenne, BigDecimal points, Integer rang,
                                BigDecimal moyenneClasse, String appreciation) {
    }

    public record Bulletin(Long eleveId, String matricule, String eleve, String sexe, LocalDate dateNaissance, String classe,
                           String periode, String annee, String etablissement, String adresseEtablissement, String telephoneEtablissement,
                           String logo, List<LigneBulletin> lignes, BigDecimal totalCoefficients, BigDecimal totalPoints,
                           BigDecimal moyenne, Integer rang, int effectif, BigDecimal moyenneClasse, BigDecimal plusForte,
                           BigDecimal plusFaible, String mention, BigDecimal moyenneAnnuelle, Integer rangAnnuel,
                           int heuresAbsence, int heuresJustifiees, int retards, int sanctions, String appreciationConseil,
                           String decision, CalculNotes.ResultatSemestre semestre, boolean publie, boolean redoublant) {
    }

    public record Synthese(Long classeId, String classe, Long periodeId, String periode, boolean publie, boolean universite,
                           int effectif, BigDecimal moyenneClasse, int admis, List<Bulletin> bulletins) {
    }

    /** Bulletins de toute une classe pour une periode, rangs compris. */
    @Transactional(readOnly = true)
    public Synthese synthese(Long classeId, Long periodeId) {
        Classe c = classe(classeId);
        Periode p = periodes.findById(periodeId).orElseThrow(() -> new ResourceNotFoundException("Periode introuvable"));
        List<Eleve> liste = inscrits(classeId);
        List<Long> ids = liste.stream().map(Eleve::getId).toList();
        ReglageEcole reg = reglages.reglage();
        Map<Long, BigDecimal> coefs = coefficientsDe(c);
        Map<Long, String> noms = nomsMatieres();
        List<CalculNotes.Resultat> res = resultats(classeId, List.of(periodeId), ids, coefs, reg);

        // Rang et moyenne de classe par matiere.
        Map<Long, Map<Long, BigDecimal>> parMatiere = new HashMap<>();
        for (CalculNotes.Resultat r : res) {
            r.matieres().values().stream().filter(m -> m.moyenne() != null)
                    .forEach(m -> parMatiere.computeIfAbsent(m.matiereId(), k -> new LinkedHashMap<>()).put(r.eleveId(), m.moyenne()));
        }
        Map<Long, Map<Long, Integer>> rangsMatiere = new HashMap<>();
        parMatiere.forEach((m, v) -> rangsMatiere.put(m, CalculNotes.rangs(v)));
        Map<Long, BigDecimal> moyennesMatiere = new HashMap<>();
        parMatiere.forEach((m, v) -> moyennesMatiere.put(m, CalculNotes.moyenneDe(v.values())));

        // Moyenne annuelle : sur la derniere periode de l'annee seulement.
        List<Periode> toutes = periodes.findByAnneeIdOrderByOrdreAsc(c.getAnneeId());
        boolean derniere = !toutes.isEmpty() && toutes.get(toutes.size() - 1).getId().equals(periodeId);
        Map<Long, BigDecimal> annuelles = new HashMap<>();
        if (derniere && toutes.size() > 1) {
            Map<Long, List<BigDecimal>> cumul = new HashMap<>();
            for (Periode x : toutes) {
                for (CalculNotes.Resultat r : x.getId().equals(periodeId) ? res : resultats(classeId, List.of(x.getId()), ids, coefs, reg)) {
                    cumul.computeIfAbsent(r.eleveId(), k -> new ArrayList<>()).add(r.moyenne());
                }
            }
            cumul.forEach((e, v) -> {
                BigDecimal m = CalculNotes.moyenneDe(v);
                if (m != null) {
                    annuelles.put(e, m);
                }
            });
        }
        Map<Long, Integer> rangsAnnuels = CalculNotes.rangs(annuelles);

        Map<Long, List<Appreciation>> appr = appreciations.findByPeriodeIdAndEleveIdIn(periodeId, ids).stream()
                .collect(Collectors.groupingBy(Appreciation::getEleveId));
        LocalDate du = p.getDebut() == null ? LocalDate.of(1900, 1, 1) : p.getDebut();
        LocalDate au = p.getFin() == null ? LocalDate.of(2999, 1, 1) : p.getFin();
        Map<Long, List<AbsenceEleve>> abs = absences.findByEleveIdInAndDateAbsenceBetween(ids, du, au).stream()
                .collect(Collectors.groupingBy(AbsenceEleve::getEleveId));
        Map<Long, Long> nbSanctions = sanctions.findByEleveIdInAndDateSanctionBetween(ids, du, au).stream()
                .collect(Collectors.groupingBy(Sanction::getEleveId, Collectors.counting()));
        Map<Long, InscriptionEcole> insc = inscriptions.findByClasseIdAndStatut(classeId, "ACTIVE").stream()
                .collect(Collectors.toMap(InscriptionEcole::getEleveId, i -> i, (a, b) -> a));

        boolean universite = "UNIVERSITE".equals(reglages.variante());
        List<CalculNotes.Ue> listeUe = universite ? ues.findByClasseIdOrderByPeriodeOrdreAscCodeAsc(classeId).stream()
                .filter(u -> u.getPeriodeOrdre() == p.getOrdre())
                .map(u -> new CalculNotes.Ue(u.getId(), u.getCode(), u.getNom(), u.getCredits(), new ArrayList<>(u.getMatiereIds()))).toList()
                : List.of();

        AnneeScolaire annee = c.getAnneeId() == null ? null : annees.findById(c.getAnneeId()).orElse(null);
        Etablissement etab = etablissements.findById(c.getEtablissementId()).orElse(null);
        boolean publie = publications.existsByClasseIdAndPeriodeId(classeId, periodeId);
        List<BigDecimal> moyennes = res.stream().map(CalculNotes.Resultat::moyenne).filter(Objects::nonNull).toList();
        Map<Long, Eleve> parId = liste.stream().collect(Collectors.toMap(Eleve::getId, Function.identity()));

        List<Bulletin> bulletins = new ArrayList<>();
        for (CalculNotes.Resultat r : res) {
            Eleve e = parId.get(r.eleveId());
            Map<Long, String> apprMatiere = new HashMap<>();
            String conseil = null;
            for (Appreciation a : appr.getOrDefault(e.getId(), List.of())) {
                if (a.getMatiereId() == null) {
                    conseil = a.getTexte();
                } else {
                    apprMatiere.put(a.getMatiereId(), a.getTexte());
                }
            }
            List<LigneBulletin> lignes = r.matieres().values().stream()
                    .map(m -> new LigneBulletin(m.matiereId(), noms.get(m.matiereId()), m.coefficient(), m.noteClasse(), m.composition(),
                            m.moyenne(), m.moyenne() == null ? null : CalculNotes.arrondi(m.moyenne().multiply(m.coefficient())),
                            rangsMatiere.getOrDefault(m.matiereId(), Map.of()).get(e.getId()), moyennesMatiere.get(m.matiereId()),
                            apprMatiere.get(m.matiereId())))
                    .sorted(Comparator.comparing(LigneBulletin::matiere, Comparator.nullsLast(String::compareTo)))
                    .toList();
            List<AbsenceEleve> a = abs.getOrDefault(e.getId(), List.of());
            int minAbs = a.stream().filter(x -> "ABSENCE".equals(x.getType())).mapToInt(AbsenceEleve::getMinutes).sum();
            int minJust = a.stream().filter(x -> "ABSENCE".equals(x.getType()) && x.isJustifiee()).mapToInt(AbsenceEleve::getMinutes).sum();
            int retards = (int) a.stream().filter(x -> "RETARD".equals(x.getType())).count();
            InscriptionEcole i = insc.get(e.getId());
            bulletins.add(new Bulletin(e.getId(), e.getMatricule(), e.nomComplet(), e.getSexe(), e.getDateNaissance(), c.getNom(),
                    p.getLibelle(), annee == null ? null : annee.getLibelle(), etab == null ? null : etab.getNom(),
                    etab == null ? null : etab.getAdresse(), etab == null ? null : etab.getTelephone(), etab == null ? null : etab.getLogoBase64(),
                    lignes, r.totalCoefficients(), r.totalPoints(), r.moyenne(), r.rang(), liste.size(), CalculNotes.moyenneDe(moyennes),
                    moyennes.stream().max(Comparator.naturalOrder()).orElse(null), moyennes.stream().min(Comparator.naturalOrder()).orElse(null),
                    CalculNotes.mention(r.moyenne()), annuelles.get(e.getId()), rangsAnnuels.get(e.getId()),
                    Math.round(minAbs / 60f), Math.round(minJust / 60f), retards, nbSanctions.getOrDefault(e.getId(), 0L).intValue(), conseil,
                    i == null ? null : i.getDecision(), universite ? CalculNotes.semestre(listeUe, r.matieres()) : null, publie,
                    i != null && i.isRedoublant()));
        }
        bulletins.sort(Comparator.comparing(Bulletin::rang, Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(Bulletin::eleve));
        BigDecimal seuil = reg.getSeuilPassage();
        int admis = (int) bulletins.stream().filter(b -> universite
                ? b.semestre() != null && b.semestre().valide()
                : b.moyenne() != null && b.moyenne().compareTo(seuil) >= 0).count();
        return new Synthese(c.getId(), c.getNom(), p.getId(), p.getLibelle(), publie, universite, liste.size(),
                CalculNotes.moyenneDe(moyennes), admis, bulletins);
    }

    @Transactional(readOnly = true)
    public Bulletin bulletin(Long eleveId, Long classeId, Long periodeId) {
        return synthese(classeId, periodeId).bulletins().stream().filter(b -> b.eleveId().equals(eleveId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Cet eleve n'est pas inscrit dans cette classe"));
    }

    /** Publie les bulletins (visibles des parents) et previent chaque parent par WhatsApp. */
    public int publier(Long classeId, Long periodeId, String auteur) {
        if (publications.existsByClasseIdAndPeriodeId(classeId, periodeId)) {
            throw new BusinessException("Ces bulletins sont deja publies");
        }
        Synthese s = synthese(classeId, periodeId);
        PublicationBulletin pb = new PublicationBulletin();
        pb.setClasseId(classeId);
        pb.setPeriodeId(periodeId);
        pb.setPubliePar(auteur);
        publications.save(pb);
        int n = 0;
        if (reglages.reglage().isNotifierBulletins()) {
            Map<Long, Eleve> parId = eleves.findAllById(s.bulletins().stream().map(Bulletin::eleveId).toList()).stream()
                    .collect(Collectors.toMap(Eleve::getId, Function.identity()));
            for (Bulletin b : s.bulletins()) {
                Eleve e = parId.get(b.eleveId());
                if (e.getTelephoneParent() == null || e.getTelephoneParent().isBlank()) {
                    continue;
                }
                String texte = "Bulletin du " + s.periode() + " de " + b.eleve() + " (" + s.classe() + ") : "
                        + (b.moyenne() == null ? "pas de moyenne" : "moyenne " + b.moyenne().toPlainString() + "/20"
                        + (b.rang() == null ? "" : ", rang " + b.rang() + "/" + b.effectif()))
                        + ". Consultez-le dans l'espace parent.";
                reglages.prevenirParent(e, texte, "ECOLE_BULLETIN");
                n++;
            }
        }
        return n;
    }

    public void retirerPublication(Long classeId, Long periodeId) {
        publications.findByClasseIdAndPeriodeId(classeId, periodeId).ifPresent(publications::delete);
    }

    public record Decision(@NotNull Long eleveId, @Pattern(regexp = "^(ADMIS|REDOUBLE|EXCLU)?$") String decision) {
    }

    /** Decision du conseil de fin d'annee, portee sur l'inscription. */
    public void decider(Long classeId, List<@Valid Decision> decisions) {
        Map<Long, InscriptionEcole> insc = inscriptions.findByClasseIdAndStatut(classeId, "ACTIVE").stream()
                .collect(Collectors.toMap(InscriptionEcole::getEleveId, i -> i, (a, b) -> a));
        for (Decision d : decisions) {
            InscriptionEcole i = insc.get(d.eleveId());
            if (i == null) {
                throw new BusinessException("Un eleve de la liste n'est pas inscrit dans cette classe");
            }
            i.setDecision(d.decision() == null || d.decision().isBlank() ? null : d.decision());
        }
    }

    // ------------------------------------------------------------- UE (universite)

    public record UeRequete(@NotNull Long classeId, int periodeOrdre, @NotBlank @Size(max = 20) String code,
                            @NotBlank @Size(max = 150) String nom, @NotNull @Positive BigDecimal credits, List<Long> matiereIds) {
    }

    public record UeVue(Long id, Long classeId, int periodeOrdre, String code, String nom, BigDecimal credits, List<Long> matiereIds,
                        List<String> matieres) {
    }

    @Transactional(readOnly = true)
    public List<UeVue> ues(Long classeId) {
        Map<Long, String> noms = nomsMatieres();
        return ues.findByClasseIdOrderByPeriodeOrdreAscCodeAsc(classeId).stream()
                .map(u -> new UeVue(u.getId(), u.getClasseId(), u.getPeriodeOrdre(), u.getCode(), u.getNom(), u.getCredits(),
                        new ArrayList<>(u.getMatiereIds()), u.getMatiereIds().stream().map(noms::get).toList()))
                .toList();
    }

    public void enregistrerUe(Long id, UeRequete r) {
        classe(r.classeId());
        if (r.periodeOrdre() < 1 || r.periodeOrdre() > 2) {
            throw new BusinessException("Une UE est au semestre 1 ou 2");
        }
        UniteEnseignement u = id == null ? new UniteEnseignement() : ues.findById(id).orElseThrow(() -> new ResourceNotFoundException("UE introuvable"));
        // Une matiere n'appartient qu'a une seule UE du semestre.
        Set<Long> dejaPrises = ues.findByClasseIdOrderByPeriodeOrdreAscCodeAsc(r.classeId()).stream()
                .filter(x -> x.getPeriodeOrdre() == r.periodeOrdre() && !x.getId().equals(id))
                .flatMap(x -> x.getMatiereIds().stream()).collect(Collectors.toSet());
        List<Long> m = r.matiereIds() == null ? List.of() : r.matiereIds();
        if (m.stream().anyMatch(dejaPrises::contains)) {
            throw new BusinessException("Une matiere choisie est deja dans une autre UE de ce semestre");
        }
        u.setClasseId(r.classeId());
        u.setPeriodeOrdre(r.periodeOrdre());
        u.setCode(r.code().trim().toUpperCase());
        u.setNom(r.nom().trim());
        u.setCredits(r.credits());
        u.getMatiereIds().clear();
        u.getMatiereIds().addAll(m);
        ues.save(u);
    }

    public void supprimerUe(Long id) {
        ues.deleteById(id);
    }

    // ------------------------------------------------------------- outils

    private List<CalculNotes.Resultat> resultats(Long classeId, List<Long> periodeIds, List<Long> eleveIds, Map<Long, BigDecimal> coefs,
                                                 ReglageEcole reg) {
        List<Evaluation> evals = evaluations.findByClasseIdAndPeriodeIdIn(classeId, periodeIds);
        List<CalculNotes.Eval> e = evals.stream().map(x -> new CalculNotes.Eval(x.getId(), x.getMatiereId(),
                "COMPOSITION".equals(x.getType()), x.getBareme(), x.getPoids())).toList();
        List<CalculNotes.Note> n = notes.findByEvaluationIdIn(evals.stream().map(Evaluation::getId).toList()).stream()
                .map(x -> new CalculNotes.Note(x.getEvaluationId(), x.getEleveId(), x.getNote())).toList();
        return CalculNotes.resultats(eleveIds, e, n, coefs, reg.getPoidsClasse(), reg.getPoidsComposition());
    }

    /** Coefficient de la classe, sinon celui de la matiere. */
    private Map<Long, BigDecimal> coefficientsDe(Classe c) {
        Map<Long, BigDecimal> m = new HashMap<>();
        matieres.findAll().forEach(x -> m.put(x.getId(), x.getCoefficient()));
        for (CoefficientClasse cc : coefficients.findByClasseId(c.getId())) {
            m.put(cc.getMatiereId(), cc.getCoefficient());
        }
        return m;
    }

    /** Eleves inscrits (inscription active) dans la classe, par ordre alphabetique. */
    public List<Eleve> inscrits(Long classeId) {
        List<Long> ids = inscriptions.findByClasseIdAndStatut(classeId, "ACTIVE").stream().map(InscriptionEcole::getEleveId).toList();
        return eleves.findAllById(ids).stream()
                .sorted(Comparator.comparing(Eleve::getNom, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(e -> e.getPrenom() == null ? "" : e.getPrenom(), String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private Classe classe(Long id) {
        return classes.findById(id).orElseThrow(() -> new ResourceNotFoundException("Classe introuvable"));
    }

    Map<Long, String> nomsMatieres() {
        return matieres.findAll().stream().collect(Collectors.toMap(Matiere::getId, Matiere::getNom));
    }
}
