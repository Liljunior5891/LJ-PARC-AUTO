package tg.parcauto.api.examen.passation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.epreuve.ContenuQuestion;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenRepository;
import tg.parcauto.api.examen.epreuve.Question;
import tg.parcauto.api.examen.epreuve.QuestionRepository;
import tg.parcauto.api.examen.epreuve.StatutExamen;
import tg.parcauto.api.examen.epreuve.TypeExamen;
import tg.parcauto.api.examen.concours.InscriptionRepository;
import tg.parcauto.api.examen.concours.StatutInscription;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.parc.document.StockageFichierService;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Examen sans internet.
 * <ol>
 *   <li>Avant l'examen, l'appareil telecharge le sujet de l'eleve (questions dans l'ordre tire pour lui,
 *       medias), chiffre par une cle derivee du code de depart.</li>
 *   <li>En salle, le surveillant donne le code de depart : l'appareil ouvre le sujet sans serveur.</li>
 *   <li>Au retour du reseau, l'appareil annonce son demarrage ({@link #demarrer}) : la copie est creee avec
 *       l'heure reelle de depart, puis la synchronisation ordinaire envoie reponses, incidents et remise.</li>
 *   <li>Si l'appareil ne retrouve jamais internet, la copie exportee en fichier est importee par un
 *       surveillant ({@link #importer}).</li>
 * </ol>
 * Les codes de prolongation (imprimables) rendent du temps a toute la salle apres une coupure.
 */
@Service("examenHorsLigneService")
@RequiredArgsConstructor
@Transactional
public class HorsLigneService {

    /** Le sujet se telecharge a partir de 48 h avant le debut. */
    static final Duration AVANCE_MAX = Duration.ofHours(48);
    /** Depart hors ligne : au plus tard 30 min apres le debut de l'examen (ou apres le telechargement). */
    static final Duration RETARD_MAX = Duration.ofMinutes(30);
    /** Prolongations imprimables : minutes et nombre de codes de chaque duree. */
    private static final int[] MINUTES_PROLONGATION = {5, 10, 15, 30};
    private static final int CODES_PAR_DUREE = 3;
    private static final long TAILLE_MAX_MEDIA = 30L * 1024 * 1024;
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules()
            .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private final ExamenRepository examens;
    private final QuestionRepository questions;
    private final CopieRepository copies;
    private final PreparationRepository preparations;
    private final EleveRepository eleves;
    private final InscriptionRepository inscriptions;
    private final PassationService passation;
    private final OuvertureCopieService ouverturesCopie;
    private final IncidentCopieService incidentsCopie;
    private final SynchronisationCopieService synchronisations;
    private final StockageFichierService stockage;
    private final PerimetreExamen perimetre;
    private final Validator validateur;
    private final jakarta.persistence.EntityManager em;
    private final tg.parcauto.api.examen.structure.StructureService structure;

    // ================================================================ vues

    /** Ce que l'appareil garde en clair : de quoi lister l'examen et demander le code de depart. */
    public record Paquet(Long examenId, String titre, Instant debut, Instant fin, int dureeMinutes,
                         String sel, int iterations, String sujet, List<Long> medias, Instant prepareeLe,
                         Instant maintenant,
                         /** Code d'acces de l'examen a saisir en plus du code de depart. */
                         boolean codeRequis) {
    }

    /** code : code d'acces de l'examen, s'il en a un (verifie sur l'appareil puis ici). */
    public record Demarrage(@NotNull Instant commenceeLe, @NotBlank @Size(max = 64) String preuve,
                            @Size(max = 8) String code) {
    }

    public record CodeProlongation(int minutes, int numero, String code) {
    }

    public record CodesSurveillant(Long examenId, String titre, String codeDepart, List<CodeProlongation> prolongations,
                                   long sujetsTelecharges) {
    }

    /** Copie exportee en fichier par un appareil reste sans internet. */
    public record CopieExportee(@NotNull Long examenId, @NotNull Long eleveId, @NotNull @Valid Demarrage demarrage,
                                @NotNull @Valid SynchronisationCopieService.Lot lot) {
    }

    public record ResultatImport(String fichier, boolean accepte, String eleve, String message) {
    }

    // ================================================================ eleve : preparer

    public Paquet preparer(Long eleveId, Long examenId) {
        Eleve e = passation.eleve(eleveId);
        Examen x = examenDeLEleve(e, examenId);
        Instant maintenant = Instant.now();
        if (x.getType() == TypeExamen.ENTRAINEMENT) {
            throw new BusinessException("Les entrainements se font en ligne");
        }
        if (x.getStatut() == StatutExamen.CLOS || x.isNotesPubliees() || maintenant.isAfter(x.getFin())) {
            throw new BusinessException("Cet examen est termine");
        }
        if (maintenant.isBefore(x.getDebut().minus(AVANCE_MAX))) {
            throw new BusinessException("Le sujet se telecharge au plus tot 48 h avant le debut de l'examen");
        }
        if (copies.findByExamenIdAndEleveId(examenId, eleveId).isPresent()) {
            throw new BusinessException("Votre copie est deja commencee : continuez-la depuis la liste de vos examens");
        }
        x = assurerCles(x);
        List<Question> qs = questions.findByExamenIdOrderByOrdreAsc(examenId);
        if (qs.isEmpty()) {
            throw new BusinessException("Cet examen n'a pas encore de questions");
        }
        Preparation p = preparations.findByExamenIdAndEleveId(examenId, eleveId).orElse(null);
        if (p == null) {
            String[] ordres = ouverturesCopie.tirer(x, qs);
            p = new Preparation();
            p.setExamenId(examenId);
            p.setEleveId(eleveId);
            p.setOrdreQuestions(ordres[0]);
            p.setOrdreChoix(ordres[1]);
            p.setSecret(ChiffrementHorsLigne.b64(ChiffrementHorsLigne.aleatoire(32)));
            p.setPrepareeLe(maintenant);
            try {
                p = preparations.saveAndFlush(p);
            } catch (org.springframework.dao.DataIntegrityViolationException doublon) {
                throw new BusinessException("Telechargement deja en cours : reessayez dans un instant");
            }
        }
        List<PassationService.QuestionEleve> vues = passation.questionsEleve(x, p.getOrdreQuestions(), p.getOrdreChoix());
        ObjectNode sujet = JSON.createObjectNode();
        sujet.put("examenId", x.getId());
        sujet.put("titre", x.getTitre());
        sujet.put("matiere", structure.matiere(x.getMatiereId()).getNom());
        sujet.put("consignes", x.getConsignes());
        sujet.put("type", x.getType().name());
        sujet.put("debut", x.getDebut().toString());
        sujet.put("finFenetre", OuvertureCopieService.finFenetre(x, e).toString());
        sujet.put("dureeMinutes", OuvertureCopieService.dureeEffective(x, e));
        sujet.put("sortiesTolerees", x.getSortiesTolerees());
        sujet.put("reactionSortie", x.getReactionSortie().name());
        sujet.put("retourArriere", x.isRetourArriere());
        sujet.put("pleinEcran", x.isPleinEcran());
        sujet.put("bloquerCopier", x.isBloquerCopier());
        sujet.put("filigrane", x.isFiligrane());
        sujet.put("camera", x.isCamera());
        sujet.put("cameraIntervalleSecondes", x.getCameraIntervalleSecondes());
        sujet.put("eleve", e.nomComplet());
        sujet.put("matricule", e.getMatricule());
        sujet.put("secret", p.getSecret());
        sujet.set("questions", JSON.valueToTree(vues));
        if (x.getCodeAcces() != null) {
            // Empreinte seule : l'appareil verifie le code d'acces sans pouvoir le lire.
            sujet.put("codeAccesEmpreinte", ChiffrementHorsLigne.b64(ChiffrementHorsLigne.deriver(x.getCodeAcces(),
                    ChiffrementHorsLigne.deB64(x.getSelHorsLigne()))));
        }
        ArrayNode empreintes = sujet.putArray("prolongations");
        for (JsonNode c : ContenuQuestion.lire(x.getCodesProlongation())) {
            empreintes.addObject().put("minutes", c.path("minutes").asInt()).put("empreinte", c.path("empreinte").asText());
        }
        byte[] cle = ChiffrementHorsLigne.deB64(x.getCleHorsLigne());
        String chiffre;
        try {
            chiffre = ChiffrementHorsLigne.b64(ChiffrementHorsLigne.chiffrer(cle, JSON.writeValueAsBytes(sujet)));
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
        List<Long> medias = vues.stream().filter(q -> q.mediaNature() != null).map(PassationService.QuestionEleve::id).toList();
        return new Paquet(x.getId(), x.getTitre(), x.getDebut(), x.getFin(), OuvertureCopieService.dureeEffective(x, e),
                x.getSelHorsLigne(), ChiffrementHorsLigne.ITERATIONS, chiffre, medias, p.getPrepareeLe(), maintenant,
                x.getCodeAcces() != null);
    }

    /** Media d'une question du sujet prepare, chiffre comme le sujet. */
    @Transactional(readOnly = true)
    public byte[] media(Long eleveId, Long examenId, Long questionId) {
        Preparation p = preparations.findByExamenIdAndEleveId(examenId, eleveId)
                .orElseThrow(() -> new ResourceNotFoundException("Sujet non telecharge"));
        if (!ContenuQuestion.listeDe(ContenuQuestion.lire(p.getOrdreQuestions())).contains(String.valueOf(questionId))) {
            throw new ResourceNotFoundException("Question introuvable");
        }
        Examen x = examens.findById(examenId).orElseThrow();
        Question q = questions.findById(questionId).orElseThrow(() -> new ResourceNotFoundException("Question introuvable"));
        if (q.getMediaChemin() == null || x.getCleHorsLigne() == null) {
            throw new ResourceNotFoundException("Pas de media");
        }
        try (InputStream flux = stockage.charger(q.getMediaChemin()).getInputStream()) {
            byte[] contenu = flux.readNBytes((int) TAILLE_MAX_MEDIA + 1);
            if (contenu.length > TAILLE_MAX_MEDIA) {
                throw new BusinessException("Media trop lourd pour le hors ligne : il se chargera en ligne");
            }
            return ChiffrementHorsLigne.chiffrer(ChiffrementHorsLigne.deB64(x.getCleHorsLigne()), contenu);
        } catch (IOException ex) {
            throw new ResourceNotFoundException("Media illisible");
        }
    }

    // ================================================================ eleve : demarrage annonce au retour du reseau

    /**
     * L'appareil a ouvert le sujet avec le code de depart, peut-etre sans reseau : la copie est creee
     * avec l'heure de depart donnee par l'appareil, bornee par le debut de l'examen, l'heure du
     * telechargement et l'heure du serveur. Sans effet si la copie existe deja.
     */
    public PassationService.Passation demarrer(Long eleveId, Long examenId, Demarrage d) {
        Eleve e = passation.eleve(eleveId);
        Examen x = examenDeLEleve(e, examenId);
        Copie c = demarrerCopie(e, x, d);
        return passation.passation(c, x, e);
    }

    private Copie demarrerCopie(Eleve e, Examen x, Demarrage d) {
        // La preuve d'abord : sans elle, ni creation ni mise a jour d'une copie existante.
        Preparation p = preparations.findByExamenIdAndEleveId(x.getId(), e.getId())
                .orElseThrow(() -> new BusinessException("Aucun sujet telecharge pour cet examen"));
        if (!ChiffrementHorsLigne.signatureValide(ChiffrementHorsLigne.deB64(p.getSecret()),
                messageDepart(x.getId(), e.getId()), d.preuve())) {
            throw new BusinessException("Copie hors ligne non reconnue : elle ne vient pas du sujet telecharge par cet eleve");
        }
        Copie existante = copies.findByExamenIdAndEleveId(x.getId(), e.getId()).orElse(null);
        if (existante != null) {
            if (!passation.demarreeHorsLigne(existante)) {
                throw new BusinessException("L'eleve a commence cet examen en ligne : sa copie en ligne est gardee");
            }
            return existante;
        }
        if (x.isNotesPubliees()) {
            throw new BusinessException("Les notes de cet examen sont publiees : une copie hors ligne n'est plus acceptee. "
                    + "Voyez votre surveillant.");
        }
        if (x.getCodeAcces() != null && (d.code() == null || !x.getCodeAcces().equalsIgnoreCase(d.code().trim()))) {
            throw new BusinessException("Code d'acces de l'examen manquant ou faux : copie hors ligne refusee");
        }
        Instant maintenant = Instant.now();
        Instant debut = d.commenceeLe();
        Instant plancher = x.getDebut().isAfter(p.getPrepareeLe()) ? x.getDebut() : p.getPrepareeLe();
        // L'heure de depart vient de l'appareil : un depart annonce trop tard est ramene a la fin du retard toléré.
        Instant plafond = x.getDebut().plus(RETARD_MAX);
        if (plafond.isBefore(plancher)) {
            plafond = plancher;
        }
        String detail = "Sujet ouvert avec le code de depart ; copie annoncee au serveur le " + maintenant;
        if (debut.isBefore(plancher)) {
            debut = plancher;
        }
        if (debut.isAfter(plafond)) {
            detail = "Depart annonce a " + debut + ", ramene a " + plafond + " (" + RETARD_MAX.toMinutes()
                    + " min de retard au plus apres le debut) ; copie annoncee le " + maintenant;
            debut = plafond;
        }
        if (debut.isAfter(maintenant)) {
            debut = maintenant;
        }
        Copie c = ouverturesCopie.nouvelleCopie(x, e, debut, new String[]{p.getOrdreQuestions(), p.getOrdreChoix()});
        c = copies.saveAndFlush(c);
        incidentsCopie.noter(c, "demarrage-hors-ligne", "DEMARRAGE_HORS_LIGNE", debut, detail);
        if (x.isEntreeQr()) {
            incidentsCopie.noter(c, "entree-non-verifiee", "ENTREE_NON_VERIFIEE", debut,
                    "Copie hors ligne : l'entree en salle par QR n'a pas pu etre verifiee");
        }
        return c;
    }

    static String messageDepart(Long examenId, Long eleveId) {
        return "copie:" + examenId + ":" + eleveId;
    }

    // ================================================================ surveillant

    /** Code de depart et codes de prolongation de l'examen, a donner en salle ou a imprimer. */
    public CodesSurveillant codes(Long examenId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen x = examenSurveille(examenId, pe, utilisateurId);
        if (x.getType() == TypeExamen.ENTRAINEMENT) {
            throw new BusinessException("Les entrainements se font en ligne : pas de code hors ligne");
        }
        x = assurerCles(x);
        List<CodeProlongation> liste = new ArrayList<>();
        for (JsonNode c : ContenuQuestion.lire(x.getCodesProlongation())) {
            liste.add(new CodeProlongation(c.path("minutes").asInt(), c.path("numero").asInt(), c.path("code").asText()));
        }
        return new CodesSurveillant(x.getId(), x.getTitre(), x.getCodeDepart(), liste, preparations.countByExamenId(x.getId()));
    }

    /**
     * Annule les sujets telecharges (appareils et kit de salle) pour pouvoir modifier les questions.
     * Les appareils retelechargent le sujet a leur prochaine connexion ; un kit doit importer un nouveau paquet.
     */
    public void annulerTelechargements(Long examenId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen x = examens.findById(examenId).orElseThrow(() -> ResourceNotFoundException.of("Examen", examenId));
        perimetre.exigerEcriture(pe, x, utilisateurId);
        if (copies.countByExamenId(examenId) > 0) {
            throw new BusinessException("Des eleves ont deja compose : les sujets telecharges ne peuvent plus etre annules");
        }
        preparations.deleteByExamenId(examenId);
        x.setJetonSalle(null);
        examens.save(x);
    }

    /** Copies exportees en fichier par des appareils restes sans internet, deposees par le surveillant. */
    public List<ResultatImport> importer(Long examenId, List<MultipartFile> fichiers, PerimetreExamen.Perimetre pe,
                                         Long utilisateurId) {
        Examen x = examenSurveille(examenId, pe, utilisateurId);
        List<ResultatImport> resultats = new ArrayList<>();
        for (MultipartFile f : fichiers) {
            String nom = f.getOriginalFilename() == null ? "fichier" : f.getOriginalFilename();
            try {
                if (f.getSize() > 5L * 1024 * 1024) {
                    throw new BusinessException("fichier trop lourd (5 Mo au plus)");
                }
                CopieExportee copie = JSON.readValue(new String(f.getBytes(), StandardCharsets.UTF_8), CopieExportee.class);
                if (!validateur.validate(copie).isEmpty()) {
                    throw new BusinessException("fichier incomplet");
                }
                if (!x.getId().equals(copie.examenId())) {
                    throw new BusinessException("cette copie est celle d'un autre examen");
                }
                Eleve e = eleves.findById(copie.eleveId()).orElseThrow(() -> new BusinessException("eleve inconnu"));
                Copie c = demarrerCopie(e, x, copie.demarrage());
                PassationService.Etat etat = synchronisations.synchroniser(e.getId(), c.getId(), copie.lot());
                incidentsCopie.noter(c, "import-" + System.nanoTime(), "IMPORT_FICHIER", Instant.now(),
                        "Copie importee depuis un fichier par un surveillant");
                resultats.add(new ResultatImport(nom, true, e.nomComplet() + " (" + e.getMatricule() + ")",
                        etat.acceptees() + " reponse(s) retenue(s)" + (etat.refusees() > 0 ? ", " + etat.refusees()
                                + " refusee(s) (donnees apres la fin)" : "") + (etat.remiseTardive() ? ", remise tardive" : "")));
            } catch (BusinessException ex) {
                resultats.add(new ResultatImport(nom, false, null, ex.getMessage()));
            } catch (IOException ex) {
                resultats.add(new ResultatImport(nom, false, null, "fichier illisible : ce n'est pas une copie exportee par Nova"));
            }
        }
        return resultats;
    }

    // ================================================================ outils

    /** Cles de l'examen, creees au premier besoin sous verrou (110 eleves peuvent telecharger en meme temps). */
    Examen assurerCles(Examen x) {
        if (x.getCleHorsLigne() != null) {
            return x;
        }
        // Relue sous verrou : un autre eleve a pu creer les cles entre-temps (l'entite en memoire serait perimee).
        Examen v = x;
        em.refresh(v, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (v.getCleHorsLigne() != null) {
            return v;
        }
        byte[] sel = ChiffrementHorsLigne.aleatoire(16);
        String code = ChiffrementHorsLigne.code();
        v.setCodeDepart(code);
        v.setSelHorsLigne(ChiffrementHorsLigne.b64(sel));
        v.setCleHorsLigne(ChiffrementHorsLigne.b64(ChiffrementHorsLigne.deriver(code, sel)));
        ArrayNode codes = JSON.createArrayNode();
        for (int minutes : MINUTES_PROLONGATION) {
            for (int n = 1; n <= CODES_PAR_DUREE; n++) {
                String c = ChiffrementHorsLigne.code();
                // L'appareil ne recoit que l'empreinte : il reconnait le code sans pouvoir le deviner.
                codes.addObject().put("minutes", minutes).put("numero", n).put("code", c)
                        .put("empreinte", ChiffrementHorsLigne.b64(ChiffrementHorsLigne.deriver(c, sel)));
            }
        }
        v.setCodesProlongation(codes.toString());
        return examens.saveAndFlush(v);
    }

    /** Examen que l'eleve peut passer : sa classe, ou un concours ou son inscription est reglee. */
    private Examen examenDeLEleve(Eleve e, Long examenId) {
        Examen x = examens.findById(examenId).orElseThrow(() -> new ResourceNotFoundException("Examen introuvable"));
        boolean parClasse = e.getClasseId() != null && x.getClasses().contains(e.getClasseId());
        if (x.getStatut() == StatutExamen.BROUILLON || (!parClasse
                && !inscriptions.existsByExamenIdAndEleveIdAndStatut(examenId, e.getId(), StatutInscription.PAYEE))) {
            throw new ResourceNotFoundException("Examen introuvable");
        }
        return x;
    }

    Examen examenSurveille(Long examenId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen x = examens.findById(examenId).orElseThrow(() -> ResourceNotFoundException.of("Examen", examenId));
        if (!perimetre.voit(pe, x, utilisateurId) || (!pe.admin() && pe.profId() == null && !pe.lecteur())) {
            throw new AccessDeniedException("Reserve aux surveillants de cet examen");
        }
        return x;
    }
}
