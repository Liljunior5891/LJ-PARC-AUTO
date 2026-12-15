package tg.parcauto.api.examen.epreuve;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.passation.CopieRepository;
import tg.parcauto.api.examen.passation.StatutCopie;
import tg.parcauto.api.examen.structure.Classe;
import tg.parcauto.api.examen.structure.Matiere;
import tg.parcauto.api.examen.structure.Periode;
import tg.parcauto.api.examen.structure.PeriodeRepository;
import tg.parcauto.api.examen.structure.StructureService;
import tg.parcauto.api.parc.document.StockageFichierService;
import tg.parcauto.api.security.Utilisateur;
import tg.parcauto.api.security.UtilisateurRepository;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Examens cote prof et administrateur : reglages, questions et medias,
 * publication. Les questions se figent des que la premiere copie existe.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ExamenService {

    private static final String ALPHABET_CODE = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final ExamenRepository examens;
    private final QuestionRepository questions;
    private final CopieRepository copies;
    private final PeriodeRepository periodes;
    private final StructureService structure;
    private final PerimetreExamen perimetre;
    private final UtilisateurRepository utilisateurs;
    private final StockageFichierService stockage;
    private final tg.parcauto.api.examen.passation.PreparationRepository preparations;
    private final SecureRandom hasard = new SecureRandom();

    // ================================================================ vues et requetes

    public record ExamenRequete(@NotNull Long etablissementId, @NotNull Long matiereId, Long periodeId,
                                @NotNull Set<@NotNull Long> classes,
                                @NotBlank @Size(max = 150) String titre,
                                @Size(max = 20_000) String consignes,
                                @NotNull TypeExamen type,
                                @NotNull Instant debut, @NotNull Instant fin,
                                @Min(1) @Max(1440) int dureeMinutes,
                                @NotNull @DecimalMin(value = "0.5") BigDecimal noteSur,
                                @NotNull @DecimalMin(value = "0.01") BigDecimal coefficient,
                                @Size(max = 8) String codeAcces,
                                boolean melangerQuestions, boolean melangerReponses, boolean retourArriere,
                                boolean pleinEcran, boolean bloquerCopier, boolean filigrane,
                                @NotNull ReactionSortie reactionSortie,
                                @Min(0) @Max(100) int sortiesTolerees,
                                boolean camera,
                                @Min(15) @Max(600) int cameraIntervalleSecondes,
                                @Min(0) @Max(200) int tiersTempsPourcent,
                                boolean entreeQr, boolean anonymat, boolean doubleCorrection,
                                @DecimalMin("0") BigDecimal ecartArbitrage,
                                boolean certificat, @DecimalMin("0") BigDecimal seuilCertificat,
                                @Size(max = 150) String intituleCertificat,
                                boolean inscriptionPublique, @DecimalMin("0") BigDecimal fraisInscription,
                                @Min(1) Integer placesMax) {
    }

    public record Libelle(Long id, String nom) {
    }

    public record ExamenResume(Long id, Long etablissementId, String titre, TypeExamen type, StatutExamen statut,
                               String phase, Long matiereId, String matiere, Long periodeId, List<Libelle> classes,
                               Instant debut, Instant fin, int dureeMinutes, BigDecimal noteSur, long questions,
                               BigDecimal totalPoints, long copies, long remises, Long auteurId, String auteur,
                               boolean peutModifier, boolean notesPubliees,
                               /** Copies remises qui attendent une correction ou un arbitrage. */
                               long aCorriger, boolean entreeQr) {
    }

    public record QuestionVue(Long id, int ordre, TypeQuestion type, String enonce, BigDecimal points,
                              Integer dureeSecondes, JsonNode donnees, String explication, String mediaNom,
                              String mediaNature) {
    }

    public record ExamenDetail(ExamenResume resume, String consignes, BigDecimal coefficient, String codeAcces,
                               boolean melangerQuestions, boolean melangerReponses, boolean retourArriere,
                               boolean pleinEcran, boolean bloquerCopier, boolean filigrane,
                               ReactionSortie reactionSortie, int sortiesTolerees, boolean camera,
                               int cameraIntervalleSecondes, int tiersTempsPourcent, boolean corrigeVisible,
                               boolean entreeQr, boolean anonymat, boolean doubleCorrection, BigDecimal ecartArbitrage,
                               boolean certificat, BigDecimal seuilCertificat, String intituleCertificat,
                               boolean inscriptionPublique, BigDecimal fraisInscription, Integer placesMax,
                               /** Des copies existent : les questions ne changent plus. */
                               boolean questionsFigees, List<QuestionVue> questions) {
    }

    public record QuestionRequete(@NotNull TypeQuestion type,
                                  @NotBlank @Size(max = 20_000) String enonce,
                                  @NotNull @DecimalMin("0") BigDecimal points,
                                  @Min(5) @Max(7200) Integer dureeSecondes,
                                  JsonNode donnees,
                                  @Size(max = 10_000) String explication) {
    }

    // ================================================================ lecture

    @Transactional(readOnly = true)
    public List<ExamenResume> lister(Long etablissementId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        List<Examen> liste = examens.findByEtablissementIdOrderByDebutDesc(etablissementId).stream()
                .filter(e -> perimetre.voit(pe, e, utilisateurId))
                // Surveillant et correcteur n'ont rien a faire des brouillons des profs.
                .filter(e -> pe.admin() || pe.profId() != null || e.getStatut() != StatutExamen.BROUILLON)
                .toList();
        return resumes(liste, pe, utilisateurId);
    }

    @Transactional(readOnly = true)
    public ExamenDetail detail(Long id, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen e = examen(id);
        if (!perimetre.voit(pe, e, utilisateurId)) {
            throw new AccessDeniedException("Cet examen ne fait pas partie de vos cours");
        }
        boolean auteur = peutModifier(pe, e, utilisateurId);
        List<QuestionVue> qs = questions.findByExamenIdOrderByOrdreAsc(id).stream()
                // Surveillant et correcteur voient les enonces ; les bonnes reponses restent a l'auteur.
                .map(q -> vue(q, auteur || pe.admin() || pe.correcteur()))
                .toList();
        return new ExamenDetail(resumes(List.of(e), pe, utilisateurId).get(0), e.getConsignes(), e.getCoefficient(),
                auteur ? e.getCodeAcces() : (e.getCodeAcces() == null ? null : "••••"),
                e.isMelangerQuestions(), e.isMelangerReponses(), e.isRetourArriere(), e.isPleinEcran(),
                e.isBloquerCopier(), e.isFiligrane(), e.getReactionSortie(), e.getSortiesTolerees(), e.isCamera(),
                e.getCameraIntervalleSecondes(), e.getTiersTempsPourcent(), e.isCorrigeVisible(),
                e.isEntreeQr(), e.isAnonymat(), e.isDoubleCorrection(), e.getEcartArbitrage(),
                e.isCertificat(), e.getSeuilCertificat(), e.getIntituleCertificat(),
                e.isInscriptionPublique(), e.getFraisInscription(), e.getPlacesMax(),
                copies.countByExamenId(id) > 0 || sujetTelecharge(e), qs);
    }

    private boolean peutModifier(PerimetreExamen.Perimetre pe, Examen e, Long utilisateurId) {
        try {
            perimetre.exigerEcriture(pe, e, utilisateurId);
            return true;
        } catch (AccessDeniedException refus) {
            return false;
        }
    }

    private List<ExamenResume> resumes(List<Examen> liste, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Set<Long> idsClasses = liste.stream().flatMap(e -> e.getClasses().stream()).collect(Collectors.toSet());
        Map<Long, Classe> classes = structure.classesParId(idsClasses);
        Map<Long, Matiere> matieres = structure.matieresParId(liste.stream().map(Examen::getMatiereId).collect(Collectors.toSet()));
        Map<Long, String> auteurs = utilisateurs.findAllById(liste.stream().map(Examen::getAuteurId).distinct().toList())
                .stream().collect(Collectors.toMap(Utilisateur::getId, Utilisateur::nomComplet));
        Instant maintenant = Instant.now();
        List<ExamenResume> vues = new ArrayList<>();
        for (Examen e : liste) {
            List<Question> qs = questions.findByExamenIdOrderByOrdreAsc(e.getId());
            var lesCopies = copies.findByExamenId(e.getId());
            Matiere m = matieres.get(e.getMatiereId());
            vues.add(new ExamenResume(e.getId(), e.getEtablissementId(), e.getTitre(), e.getType(), e.getStatut(),
                    phase(e, maintenant), e.getMatiereId(), m == null ? "?" : m.getNom(), e.getPeriodeId(),
                    e.getClasses().stream().map(c -> new Libelle(c, classes.containsKey(c) ? classes.get(c).getNom() : "?"))
                            .sorted(java.util.Comparator.comparing(Libelle::nom)).toList(),
                    e.getDebut(), e.getFin(), e.getDureeMinutes(), e.getNoteSur(), qs.size(),
                    qs.stream().map(Question::getPoints).reduce(BigDecimal.ZERO, BigDecimal::add),
                    lesCopies.size(), lesCopies.stream().filter(c -> c.getStatut() == StatutCopie.REMISE).count(),
                    e.getAuteurId(), auteurs.get(e.getAuteurId()), peutModifier(pe, e, utilisateurId), e.isNotesPubliees(),
                    lesCopies.stream().filter(c -> c.getEtatCorrection() != null
                            && c.getEtatCorrection() != tg.parcauto.api.examen.passation.EtatCorrection.CORRIGEE).count(),
                    e.isEntreeQr()));
        }
        return vues;
    }

    /** Phase affichee : brouillon, a venir, ouvert, termine ou clos. */
    public static String phase(Examen e, Instant maintenant) {
        if (e.getStatut() == StatutExamen.BROUILLON) {
            return "BROUILLON";
        }
        if (e.getStatut() == StatutExamen.CLOS) {
            return "CLOS";
        }
        if (maintenant.isBefore(e.getDebut())) {
            return "A_VENIR";
        }
        return maintenant.isAfter(e.getFin()) ? "TERMINE" : "OUVERT";
    }

    private static QuestionVue vue(Question q, boolean avecReponses) {
        JsonNode d = ContenuQuestion.lire(q.getDonnees());
        if (!avecReponses) {
            d = ContenuQuestion.pourEleve(q.getType(), d, null);
        }
        return new QuestionVue(q.getId(), q.getOrdre(), q.getType(), q.getEnonce(), q.getPoints(), q.getDureeSecondes(),
                d, avecReponses ? q.getExplication() : null, q.getMediaNom(), MediaExamen.nature(q.getMediaNom()));
    }

    // ================================================================ ecriture de l'examen

    public ExamenDetail creer(ExamenRequete r, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen e = new Examen();
        e.setEtablissementId(r.etablissementId());
        e.setAuteurId(utilisateurId);
        remplir(e, r, pe);
        e = examens.save(e);
        return detail(e.getId(), pe, utilisateurId);
    }

    public ExamenDetail modifier(Long id, ExamenRequete r, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen e = examen(id);
        perimetre.exigerEcriture(pe, e, utilisateurId);
        if (!e.getEtablissementId().equals(r.etablissementId())) {
            throw new BusinessException("Un examen ne change pas d'etablissement");
        }
        if (e.getStatut() == StatutExamen.CLOS) {
            throw new BusinessException("Cet examen est clos : rouvrez-le avant de le modifier");
        }
        if (copies.countByExamenId(id) > 0 && !e.getMatiereId().equals(r.matiereId())) {
            throw new BusinessException("Des eleves ont deja compose : la matiere ne change plus");
        }
        remplir(e, r, pe);
        return detail(id, pe, utilisateurId);
    }

    private void remplir(Examen e, ExamenRequete r, PerimetreExamen.Perimetre pe) {
        Matiere m = structure.matiere(r.matiereId());
        if (!m.getEtablissementId().equals(r.etablissementId())) {
            throw new BusinessException("Cette matiere appartient a un autre etablissement");
        }
        if (r.classes().isEmpty() && !r.inscriptionPublique()) {
            throw new BusinessException("Choisissez au moins une classe (ou ouvrez l'inscription au public)");
        }
        if (r.inscriptionPublique() && r.type() != TypeExamen.CONCOURS) {
            throw new BusinessException("L'inscription en ligne est reservee aux concours");
        }
        if (r.seuilCertificat() != null && r.seuilCertificat().compareTo(r.noteSur()) > 0) {
            throw new BusinessException("La note minimale du certificat depasse la note maximale");
        }
        Map<Long, Classe> classes = structure.classesParId(r.classes());
        if (classes.size() != r.classes().size()
                || classes.values().stream().anyMatch(c -> !c.getEtablissementId().equals(r.etablissementId()))) {
            throw new BusinessException("Choisissez des classes de cet etablissement");
        }
        perimetre.exigerCours(pe, r.matiereId(), r.classes());
        if (r.periodeId() != null) {
            Periode p = periodes.findById(r.periodeId())
                    .orElseThrow(() -> ResourceNotFoundException.of("Periode", r.periodeId()));
            if (!structure.annee(p.getAnneeId()).getEtablissementId().equals(r.etablissementId())) {
                throw new BusinessException("Cette periode appartient a un autre etablissement");
            }
        }
        if (!r.fin().isAfter(r.debut())) {
            throw new BusinessException("La fin de la fenetre doit suivre son debut");
        }
        e.setMatiereId(r.matiereId());
        e.setPeriodeId(r.periodeId());
        e.setClasses(new HashSet<>(r.classes()));
        e.setTitre(r.titre().trim());
        e.setConsignes(r.consignes() == null || r.consignes().isBlank() ? null : r.consignes().trim());
        e.setType(r.type());
        e.setDebut(r.debut());
        e.setFin(r.fin());
        e.setDureeMinutes(r.dureeMinutes());
        e.setNoteSur(r.noteSur());
        e.setCoefficient(r.coefficient());
        e.setCodeAcces(code(r.codeAcces()));
        e.setMelangerQuestions(r.melangerQuestions());
        e.setMelangerReponses(r.melangerReponses());
        e.setRetourArriere(r.retourArriere());
        e.setPleinEcran(r.pleinEcran());
        e.setBloquerCopier(r.bloquerCopier());
        e.setFiligrane(r.filigrane());
        e.setReactionSortie(r.reactionSortie());
        e.setSortiesTolerees(r.sortiesTolerees());
        e.setCamera(r.camera());
        e.setCameraIntervalleSecondes(r.cameraIntervalleSecondes());
        e.setTiersTempsPourcent(r.tiersTempsPourcent());
        if (e.getId() != null && e.isDoubleCorrection() != r.doubleCorrection()
                && copies.existsByExamenIdAndStatut(e.getId(), StatutCopie.REMISE)) {
            throw new BusinessException("Des copies sont remises : la double correction ne change plus");
        }
        e.setEntreeQr(r.entreeQr());
        e.setAnonymat(r.anonymat());
        e.setDoubleCorrection(r.doubleCorrection());
        e.setEcartArbitrage(r.ecartArbitrage() == null ? BigDecimal.valueOf(2) : r.ecartArbitrage());
        e.setCertificat(r.certificat());
        e.setSeuilCertificat(r.certificat() ? r.seuilCertificat() : null);
        e.setIntituleCertificat(r.intituleCertificat() == null || r.intituleCertificat().isBlank() ? null
                : r.intituleCertificat().trim());
        e.setInscriptionPublique(r.inscriptionPublique());
        e.setFraisInscription(r.inscriptionPublique() && r.fraisInscription() != null
                ? r.fraisInscription().setScale(0, java.math.RoundingMode.HALF_UP) : BigDecimal.ZERO);
        e.setPlacesMax(r.inscriptionPublique() ? r.placesMax() : null);
    }

    private static String code(String saisi) {
        if (saisi == null || saisi.isBlank()) {
            return null;
        }
        String c = saisi.trim().toUpperCase();
        if (!c.matches("[A-Z0-9]{4,8}")) {
            throw new BusinessException("Le code d'acces compte de 4 a 8 lettres ou chiffres");
        }
        return c;
    }

    /** Code d'acces tire au hasard, a proposer dans le formulaire. */
    public String nouveauCode() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            s.append(ALPHABET_CODE.charAt(hasard.nextInt(ALPHABET_CODE.length())));
        }
        return s.toString();
    }

    public void supprimer(Long id, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen e = examen(id);
        perimetre.exigerEcriture(pe, e, utilisateurId);
        if (copies.countByExamenId(id) > 0) {
            throw new BusinessException("Des eleves ont deja compose : cloturez l'examen au lieu de le supprimer");
        }
        questions.findByExamenIdOrderByOrdreAsc(id).forEach(q -> stockage.supprimer(q.getMediaChemin()));
        examens.delete(e);
    }

    public ExamenDetail changerStatut(Long id, StatutExamen statut, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen e = examen(id);
        perimetre.exigerEcriture(pe, e, utilisateurId);
        if (statut == StatutExamen.PUBLIE) {
            List<Question> qs = questions.findByExamenIdOrderByOrdreAsc(id);
            if (qs.isEmpty()) {
                throw new BusinessException("Ajoutez au moins une question avant de publier");
            }
            if (e.getType() != TypeExamen.ENTRAINEMENT
                    && qs.stream().map(Question::getPoints).reduce(BigDecimal.ZERO, BigDecimal::add).signum() == 0) {
                throw new BusinessException("Le bareme est vide : donnez des points aux questions");
            }
            if (e.getStatut() == StatutExamen.BROUILLON && !e.getFin().isAfter(Instant.now())) {
                throw new BusinessException("La fenetre de passation est deja passee : changez ses dates");
            }
            // Chaque question est revalidee : un reglage devenu incoherent ne part pas chez les eleves.
            qs.forEach(q -> ContenuQuestion.valider(q.getType(), ContenuQuestion.lire(q.getDonnees())));
        }
        if (statut == StatutExamen.BROUILLON && copies.countByExamenId(id) > 0) {
            throw new BusinessException("Des eleves ont deja compose : l'examen ne redevient pas brouillon");
        }
        e.setStatut(statut);
        return detail(id, pe, utilisateurId);
    }

    // ================================================================ questions

    public QuestionVue ajouterQuestion(Long examenId, QuestionRequete r, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen e = modifiable(examenId, pe, utilisateurId);
        Question q = new Question();
        q.setExamenId(e.getId());
        q.setOrdre((int) questions.countByExamenId(examenId) + 1);
        remplir(q, r);
        return vue(questions.save(q), true);
    }

    public QuestionVue modifierQuestion(Long examenId, Long id, QuestionRequete r, PerimetreExamen.Perimetre pe,
                                        Long utilisateurId) {
        modifiable(examenId, pe, utilisateurId);
        Question q = question(examenId, id);
        remplir(q, r);
        return vue(q, true);
    }

    public void supprimerQuestion(Long examenId, Long id, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        modifiable(examenId, pe, utilisateurId);
        Question q = question(examenId, id);
        stockage.supprimer(q.getMediaChemin());
        questions.delete(q);
        questions.flush();
        renumeroter(questions.findByExamenIdOrderByOrdreAsc(examenId));
    }

    /** Nouvel ordre : la liste complete des identifiants. */
    public List<QuestionVue> reordonner(Long examenId, List<Long> ordre, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        modifiable(examenId, pe, utilisateurId);
        Map<Long, Question> parId = questions.findByExamenIdOrderByOrdreAsc(examenId).stream()
                .collect(Collectors.toMap(Question::getId, Function.identity()));
        if (ordre == null || ordre.size() != parId.size() || !parId.keySet().containsAll(ordre)) {
            throw new BusinessException("Envoyez toutes les questions de l'examen, dans le nouvel ordre");
        }
        List<Question> rangees = ordre.stream().map(parId::get).toList();
        renumeroter(rangees);
        return rangees.stream().map(q -> vue(q, true)).toList();
    }

    private static void renumeroter(List<Question> liste) {
        for (int i = 0; i < liste.size(); i++) {
            liste.get(i).setOrdre(i + 1);
        }
    }

    public QuestionVue joindreMedia(Long examenId, Long id, MultipartFile fichier, PerimetreExamen.Perimetre pe,
                                    Long utilisateurId) {
        modifiable(examenId, pe, utilisateurId);
        Question q = question(examenId, id);
        String chemin = stockage.enregistrer(fichier, "examens/" + examenId, MediaExamen.EXTENSIONS_MEDIA);
        stockage.supprimer(q.getMediaChemin());
        q.setMediaChemin(chemin);
        q.setMediaNom(java.nio.file.Path.of(fichier.getOriginalFilename() == null ? "media"
                : fichier.getOriginalFilename()).getFileName().toString());
        return vue(q, true);
    }

    public QuestionVue retirerMedia(Long examenId, Long id, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        modifiable(examenId, pe, utilisateurId);
        Question q = question(examenId, id);
        stockage.supprimer(q.getMediaChemin());
        q.setMediaChemin(null);
        q.setMediaNom(null);
        return vue(q, true);
    }

    @Transactional(readOnly = true)
    public Media media(Long examenId, Long id, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen e = examen(examenId);
        if (!perimetre.voit(pe, e, utilisateurId)) {
            throw new AccessDeniedException("Cet examen ne fait pas partie de vos cours");
        }
        Question q = question(examenId, id);
        if (q.getMediaChemin() == null) {
            throw new ResourceNotFoundException("Cette question n'a pas de media");
        }
        return new Media(stockage.charger(q.getMediaChemin()), q.getMediaNom());
    }

    public record Media(Resource contenu, String nom) {
    }

    private void remplir(Question q, QuestionRequete r) {
        q.setType(r.type());
        q.setEnonce(r.enonce().trim());
        q.setPoints(r.points());
        q.setDureeSecondes(r.dureeSecondes());
        q.setDonnees(ContenuQuestion.valider(r.type(), r.donnees()));
        q.setExplication(r.explication() == null || r.explication().isBlank() ? null : r.explication().trim());
    }

    private Examen modifiable(Long examenId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen e = examen(examenId);
        perimetre.exigerEcriture(pe, e, utilisateurId);
        if (copies.countByExamenId(examenId) > 0) {
            throw new BusinessException("Des eleves ont deja compose : les questions ne changent plus");
        }
        if (e.getOrigineId() != null) {
            throw new BusinessException("Examen importe depuis le serveur Nova : modifiez-le sur le serveur, "
                    + "puis importez a nouveau le paquet sur le kit");
        }
        if (sujetTelecharge(e)) {
            throw new BusinessException("Le sujet a deja ete telecharge pour composer sans internet (eleves ou kit de salle) : "
                    + "les questions ne changent plus. Pour les modifier, annulez d'abord les sujets telecharges "
                    + "(suivi des copies, bouton « Sans internet »).");
        }
        if (e.getStatut() == StatutExamen.CLOS) {
            throw new BusinessException("Cet examen est clos");
        }
        return e;
    }

    /** Sujet deja parti sur des appareils (hors ligne) ou dans un paquet de kit de salle, ou examen importe sur le kit. */
    private boolean sujetTelecharge(Examen e) {
        return preparations.countByExamenId(e.getId()) > 0 || e.getJetonSalle() != null || e.getOrigineId() != null;
    }

    private Question question(Long examenId, Long id) {
        return questions.findById(id).filter(q -> q.getExamenId().equals(examenId))
                .orElseThrow(() -> ResourceNotFoundException.of("Question", id));
    }

    public Examen examen(Long id) {
        return examens.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Examen", id));
    }

    /** Pour les autres services du module. */
    @Transactional(readOnly = true)
    public Map<Long, Examen> examensParId(Collection<Long> ids) {
        return examens.findAllById(ids).stream().collect(Collectors.toMap(Examen::getId, Function.identity()));
    }
}
