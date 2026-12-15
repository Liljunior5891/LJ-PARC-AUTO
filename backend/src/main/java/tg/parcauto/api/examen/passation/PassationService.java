package tg.parcauto.api.examen.passation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.LimiteurRequetes;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.epreuve.ContenuQuestion;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenRepository;
import tg.parcauto.api.examen.epreuve.MediaExamen;
import tg.parcauto.api.examen.epreuve.Question;
import tg.parcauto.api.examen.epreuve.QuestionRepository;
import tg.parcauto.api.examen.epreuve.ReactionSortie;
import tg.parcauto.api.examen.epreuve.StatutExamen;
import tg.parcauto.api.examen.epreuve.TypeExamen;
import tg.parcauto.api.examen.epreuve.TypeQuestion;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.structure.Etablissement;
import tg.parcauto.api.examen.structure.Matiere;
import tg.parcauto.api.examen.structure.StructureService;
import tg.parcauto.api.parc.document.StockageFichierService;
import tg.parcauto.api.presence.SecuritePresence;
import tg.parcauto.api.examen.epreuve.RenduReponse;
import tg.parcauto.api.examen.certificat.Certificat;
import tg.parcauto.api.examen.certificat.CertificatRepository;
import tg.parcauto.api.examen.concours.Inscription;
import tg.parcauto.api.examen.concours.InscriptionRepository;
import tg.parcauto.api.examen.concours.StatutInscription;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Passation cote eleve.
 * <p>
 * L'appareil garde chaque reponse et chaque incident des qu'ils se produisent,
 * puis les envoie par lots ({@link #synchroniser}) : une coupure de reseau ne fait
 * rien perdre. Une reponse est retenue si l'heure ou l'eleve l'a donnee precede
 * la fin prevue de sa copie (a {@value #TOLERANCE_SECONDES} s pres, pour l'ecart
 * des horloges) ; si elle arrive apres cette fin, la copie est marquee « remise
 * tardive » pour que le prof juge. Le serveur remet d'office les copies dont la
 * fin est depassee depuis {@link #DELAI_SYNCHRONISATION} (eleve parti sans remettre).
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PassationService {

    static final int TOLERANCE_SECONDES = 30;
    /** Temps que les codes de prolongation peuvent rendre a une copie, en tout. */
    static final int MINUTES_PROLONGATION_MAX = 60;
    /** Laisse a un appareil hors ligne pour revenir avant la remise d'office. */
    static final Duration DELAI_SYNCHRONISATION = Duration.ofMinutes(30);
    private static final int TAILLE_MAX_REPONSE = 60_000;
    private static final ObjectMapper JSON = new ObjectMapper();

    private final ExamenRepository examens;
    private final QuestionRepository questions;
    private final CopieRepository copies;
    private final ReponseRepository reponses;
    private final IncidentCopieRepository incidents;
    private final EleveRepository eleves;
    private final StructureService structure;
    private final StockageFichierService stockage;
    private final LimiteurRequetes limiteur;
    private final SecuritePresence codesQr;
    private final PhotoCopieRepository photos;
    private final InscriptionRepository inscriptions;
    private final CertificatRepository certificats;
    private final tg.parcauto.api.examen.correction.CorrectionRepository corrections;
    private final PreparationRepository preparations;
    private final SecureRandom hasard = new SecureRandom();

    // ================================================================ vues et requetes

    public record ExamenEleve(Long id, String titre, TypeExamen type, String matiere, Instant debut, Instant fin,
                              int dureeMinutes, int dureeEffectiveMinutes, boolean codeRequis, String etat,
                              Long copieId, BigDecimal note, BigDecimal noteSur, long questions,
                              /** Code de la salle a saisir (ou QR a scanner) pour commencer. */
                              boolean entreeSalle, boolean resultatDisponible,
                              /** Entrainement : numero de l'essai, nouvel essai possible, meilleure note. */
                              int tentative, boolean peutRecommencer, BigDecimal meilleureNote,
                              /** Certificat de reussite a telecharger. */
                              boolean certificat,
                              /** Copie remise, pas encore corrigee, examen ouvert : l'eleve peut la reprendre. */
                              boolean peutModifier) {
    }

    public record QuestionEleve(Long id, int numero, TypeQuestion type, String enonce, BigDecimal points,
                                Integer dureeSecondes, JsonNode contenu, String mediaNature) {
    }

    public record ReponseEnregistree(Long questionId, JsonNode valeur, String fichierNom, Instant reponduLe) {
    }

    public record Passation(Long copieId, Long examenId, String titre, String matiere, String consignes,
                            TypeExamen type, StatutCopie statut, Instant commenceeLe, Instant finPrevue,
                            Instant maintenant, int sorties, int sortiesTolerees, ReactionSortie reactionSortie,
                            boolean retourArriere, boolean pleinEcran, boolean bloquerCopier, boolean filigrane,
                            boolean camera, int cameraIntervalleSecondes, String eleve, String matricule,
                            List<QuestionEleve> questions, List<ReponseEnregistree> reponses,
                            /** Codes de prolongation du surveillant acceptes : copie hors ligne ou kit de salle. */
                            boolean codesProlongation) {
    }

    /** reprendre : demande explicite de l'eleve (« Modifier ma copie ») pour rouvrir une copie remise. */
    public record Commencer(@Size(max = 8) String code, @Size(max = 6) String codeSalle, boolean reprendre) {
    }

    public record ReponseEnvoi(@NotNull Long questionId, JsonNode valeur, Instant reponduLe) {
    }

    public record IncidentEnvoi(@NotBlank @Size(max = 40) String cle, @NotBlank @Size(max = 25) String type,
                                @NotNull Instant survenuLe, @Size(max = 255) String detail) {
    }

    public record Lot(@Size(max = 500) List<@Valid ReponseEnvoi> reponses,
                      @Size(max = 500) List<@Valid IncidentEnvoi> incidents,
                      boolean remettre, boolean auto, @Size(max = 120) String motif,
                      /** Codes de prolongation saisis sur l'appareil (temps rendu par le surveillant). */
                      @Size(max = 20) List<@Size(max = 20) String> prolongations,
                      /** Recu de remise affiche a l'eleve, garde au journal de la copie. */
                      @Size(max = 16) String recu) {
    }

    public record Etat(Long copieId, StatutCopie statut, int sorties, int sortiesTolerees, Instant finPrevue,
                       Instant maintenant, int acceptees, int refusees, boolean remiseTardive, String message) {
    }

    /** Types d'incident que l'appareil peut signaler ; les autres viennent du serveur. */
    private static final Set<String> TYPES_APPAREIL = Set.of("SORTIE_ECRAN", "SORTIE_PLEIN_ECRAN", "RETOUR",
            "COPIER", "COLLER", "CLIC_DROIT", "RACCOURCI", "PERTE_RESEAU", "RETOUR_RESEAU", "IMPRESSION",
            "CAMERA_REFUSEE", "TEMPS_QUESTION_ECOULE", "OUTILS_DEVELOPPEUR", "ECRAN_REDIMENSIONNE");

    // ================================================================ liste

    @Transactional(readOnly = true)
    public List<ExamenEleve> mesExamens(Long eleveId) {
        Eleve e = eleve(eleveId);
        List<Examen> liste = new ArrayList<>(e.getClasseId() == null ? List.of() : examens.visiblesPourClasse(e.getClasseId()));
        // Candidat a un concours : les concours ou son inscription est reglee.
        Set<Long> dejaVus = liste.stream().map(Examen::getId).collect(Collectors.toSet());
        for (Inscription i : inscriptions.findByEleveIdAndStatut(eleveId, StatutInscription.PAYEE)) {
            if (dejaVus.add(i.getExamenId())) {
                examens.findById(i.getExamenId()).filter(x -> x.getStatut() != StatutExamen.BROUILLON).ifPresent(liste::add);
            }
        }
        Set<Long> avecCertificat = certificats.findByEleveIdAndRevoqueFalse(eleveId).stream()
                .map(Certificat::getCopieId).collect(Collectors.toSet());
        Map<Long, Copie> parExamen = copies.findByEleveId(eleveId).stream()
                .collect(Collectors.toMap(Copie::getExamenId, Function.identity()));
        Map<Long, Matiere> matieres = structure.matieresParId(liste.stream().map(Examen::getMatiereId).collect(Collectors.toSet()));
        Instant maintenant = Instant.now();
        List<ExamenEleve> vues = new ArrayList<>();
        for (Examen x : liste) {
            Copie c = parExamen.get(x.getId());
            String etat;
            if (c != null) {
                etat = c.getStatut().name();
            } else if (x.getStatut() == StatutExamen.CLOS || maintenant.isAfter(x.getFin())) {
                etat = "MANQUE";
            } else if (maintenant.isBefore(x.getDebut())) {
                etat = "A_VENIR";
            } else {
                etat = "DISPONIBLE";
            }
            boolean entrainement = x.getType() == TypeExamen.ENTRAINEMENT;
            boolean remise = c != null && c.getStatut() == StatutCopie.REMISE;
            // L'entrainement donne sa note des que la copie est corrigee, sans publication.
            boolean resultat = remise && (x.isNotesPubliees()
                    || (entrainement && c.getEtatCorrection() == EtatCorrection.CORRIGEE));
            BigDecimal note = resultat ? c.getNote() : null;
            boolean recommencer = entrainement && remise && x.getStatut() == StatutExamen.PUBLIE
                    && !x.isNotesPubliees() && !maintenant.isBefore(x.getDebut()) && maintenant.isBefore(x.getFin());
            Matiere m = matieres.get(x.getMatiereId());
            vues.add(new ExamenEleve(x.getId(), x.getTitre(), x.getType(), m == null ? "" : m.getNom(), x.getDebut(),
                    x.getFin(), x.getDureeMinutes(), dureeEffective(x, e), x.getCodeAcces() != null, etat,
                    c == null ? null : c.getId(), note, x.getNoteSur(), questions.countByExamenId(x.getId()),
                    x.isEntreeQr(), resultat, c == null ? 0 : c.getTentative(), recommencer,
                    c == null ? null : meilleure(c), c != null && avecCertificat.contains(c.getId()),
                    c != null && modifiable(c, x, maintenant)));
        }
        return vues;
    }

    // ================================================================ commencer, reprendre

    /** Code d'acces et code de la salle (QR), exiges pour commencer comme pour reprendre une copie remise. */
    private void verifierEntree(Examen x, Long eleveId, Commencer demande) {
        if (x.getCodeAcces() != null) {
            String cle = "examen-code:" + eleveId;
            limiteur.verifier(cle, 10, Duration.ofMinutes(10), "Trop de codes faux : patientez quelques minutes");
            String saisi = demande == null || demande.code() == null ? "" : demande.code().trim().toUpperCase(Locale.ROOT);
            if (!java.security.MessageDigest.isEqual(saisi.getBytes(), x.getCodeAcces().getBytes())) {
                limiteur.noter(cle);
                throw new BusinessException("Code d'acces incorrect : demandez-le a votre surveillant");
            }
        }
        if (x.isEntreeQr()) {
            // En salle : le code change toutes les 30 s sur l'ecran du surveillant ; il ne se transmet pas a distance.
            String cle = "examen-salle:" + eleveId;
            limiteur.verifier(cle, 10, Duration.ofMinutes(10), "Trop de codes faux : patientez quelques minutes");
            String saisi = demande == null || demande.codeSalle() == null ? "" : demande.codeSalle().trim();
            if (x.getSecretQr() == null || !codesQr.codeValide(x.getSecretQr(), saisi)) {
                limiteur.noter(cle);
                throw new BusinessException("Code de la salle incorrect ou expire : scannez le code affiche par le surveillant");
            }
        }
    }


    public Passation commencer(Long eleveId, Long examenId, Commencer demande) {
        Eleve e = eleve(eleveId);
        Examen x = examens.findById(examenId).orElseThrow(() -> new ResourceNotFoundException("Examen introuvable"));
        boolean parClasse = e.getClasseId() != null && x.getClasses().contains(e.getClasseId());
        if (x.getStatut() == StatutExamen.BROUILLON || (!parClasse
                && !inscriptions.existsByExamenIdAndEleveIdAndStatut(examenId, eleveId, StatutInscription.PAYEE))) {
            throw new ResourceNotFoundException("Examen introuvable");
        }
        Copie existante = copies.findByExamenIdAndEleveId(examenId, eleveId).orElse(null);
        int tentative = 1;
        BigDecimal meilleure = null;
        if (existante != null) {
            if (existante.getStatut() != StatutCopie.REMISE) {
                return passation(existante, x, e);
            }
            if (demande != null && demande.reprendre() && modifiable(existante, x, Instant.now())) {
                // Reprendre une copie remise demande les memes codes qu'au depart : sinon on la modifierait hors de la salle.
                verifierEntree(x, eleveId, demande);
                rouvrir(existante);
                return passation(existante, x, e);
            }
            if (x.getType() != TypeExamen.ENTRAINEMENT) {
                throw new BusinessException("Vous avez deja remis votre copie pour cet examen");
            }
            if (x.getStatut() == StatutExamen.CLOS || Instant.now().isAfter(x.getFin())) {
                throw new BusinessException("Cet entrainement est termine");
            }
            // Entrainement : nouvel essai. L'ancienne copie s'efface, sa note compte pour la meilleure.
            tentative = existante.getTentative() + 1;
            meilleure = meilleure(existante);
            effacer(existante);
        }
        Instant maintenant = Instant.now();
        if (x.getStatut() == StatutExamen.CLOS || maintenant.isAfter(x.getFin()) || x.isNotesPubliees()) {
            throw new BusinessException("Cet examen est termine");
        }
        if (maintenant.isBefore(x.getDebut())) {
            throw new BusinessException("Cet examen n'a pas encore commence");
        }
        verifierEntree(x, eleveId, demande);
        List<Question> qs = questions.findByExamenIdOrderByOrdreAsc(examenId);
        if (qs.isEmpty()) {
            throw new BusinessException("Cet examen n'a pas encore de questions");
        }
        // Sujet deja telecharge pour le hors ligne : meme ordre que sur l'appareil.
        String[] ordres = preparations.findByExamenIdAndEleveId(examenId, eleveId)
                .map(p -> new String[]{p.getOrdreQuestions(), p.getOrdreChoix()})
                .orElseGet(() -> tirer(x, qs));
        Copie c = nouvelleCopie(x, e, maintenant, ordres);
        c.setTentative(tentative);
        c.setMeilleureNote(meilleure);
        if (x.isEntreeQr()) {
            c.setEntreeSalleLe(maintenant);
        }
        try {
            c = copies.saveAndFlush(c);
        } catch (DataIntegrityViolationException doublon) {
            // Double appui sur « Commencer » : la copie creee par le premier appel est reprise.
            throw new BusinessException("Votre copie vient d'etre ouverte : rechargez la page");
        }
        return passation(c, x, e);
    }

    /** Tirage de l'ordre des questions et de l'ordre des choix (JSON), garde dans la copie. */
    String[] tirer(Examen x, List<Question> qs) {
        List<Long> ordre = new ArrayList<>(qs.stream().map(Question::getId).toList());
        if (x.isMelangerQuestions()) {
            Collections.shuffle(ordre, hasard);
        }
        Map<String, List<String>> ordreChoix = new LinkedHashMap<>();
        for (Question q : qs) {
            List<String> o = ContenuQuestion.ordre(q.getType(), ContenuQuestion.lire(q.getDonnees()),
                    x.isMelangerReponses(), hasard);
            if (!o.isEmpty()) {
                ordreChoix.put(String.valueOf(q.getId()), o);
            }
        }
        return new String[]{ContenuQuestion.ecrire(ordre), ContenuQuestion.ecrire(ordreChoix)};
    }

    /** Copie commencee a l'instant donne : fin prevue d'apres la duree de l'eleve, bornee par la fenetre. */
    Copie nouvelleCopie(Examen x, Eleve e, Instant commencee, String[] ordres) {
        int duree = dureeEffective(x, e);
        Instant fin = commencee.plus(Duration.ofMinutes(duree));
        Instant finFenetre = finFenetre(x, e);
        Copie c = new Copie();
        c.setExamenId(x.getId());
        c.setEleveId(e.getId());
        c.setCommenceeLe(commencee);
        c.setFinPrevue(fin.isAfter(finFenetre) ? finFenetre : fin);
        c.setOrdreQuestions(ordres[0]);
        c.setOrdreChoix(ordres[1]);
        c.setNumeroAnonyme(numeroAnonyme(x.getId()));
        return c;
    }

    /** Fin de la fenetre de l'examen, allongee du tiers-temps de l'eleve. */
    static Instant finFenetre(Examen x, Eleve e) {
        return x.getFin().plus(Duration.ofMinutes(dureeEffective(x, e) - x.getDureeMinutes()));
    }

    /**
     * Une copie remise peut etre reprise tant qu'elle n'est pas corrigee : examen ouvert, temps de l'eleve
     * non ecoule, remise faite par l'eleve (pas d'office), aucune correction commencee par un correcteur.
     * La note calculee a la remise (questions automatiques) ne verrouille pas : elle est recalculee a la
     * nouvelle remise. La reprise se demande explicitement (Commencer.reprendre).
     */
    boolean modifiable(Copie c, Examen x, Instant maintenant) {
        return c.getStatut() == StatutCopie.REMISE && x.getType() != TypeExamen.ENTRAINEMENT
                && x.getStatut() == StatutExamen.PUBLIE && !x.isNotesPubliees()
                && maintenant.isBefore(x.getFin()) && maintenant.isBefore(c.getFinPrevue())
                // Verrouillee des qu'un correcteur a commence ; la note automatique (QCM...) n'est pas une correction.
                && !c.isRemiseAuto() && corrections.findByCopieIdOrderByTourAsc(c.getId()).isEmpty();
    }

    private void rouvrir(Copie c) {
        c.setStatut(StatutCopie.EN_COURS);
        c.setRemiseLe(null);
        c.setMotifRemise(null);
        c.setEtatCorrection(null);
        c.setNote(null);
        c.setPointsAuto(null);
        c.setACorriger(false);
        noter(c, "srv-reprise-" + System.nanoTime(), "REPRISE", Instant.now(), "Copie reprise par l'eleve avant correction");
        copies.saveAndFlush(c);
    }

    /** Meilleure note de l'eleve sur ses essais (entrainement), copie courante comprise. */
    private static BigDecimal meilleure(Copie c) {
        if (c.getNote() == null || c.getStatut() != StatutCopie.REMISE) {
            return c.getMeilleureNote();
        }
        return c.getMeilleureNote() == null || c.getNote().compareTo(c.getMeilleureNote()) > 0 ? c.getNote() : c.getMeilleureNote();
    }

    /**
     * Efface une copie d'entrainement avant un nouvel essai : fichiers remis et photos compris.
     * Les fichiers ne quittent le disque qu'une fois le nouvel essai enregistre : si un controle
     * le refuse ensuite (code faux, fenetre fermee), l'ancienne copie revient intacte.
     */
    private void effacer(Copie c) {
        List<String> fichiers = new ArrayList<>();
        reponses.findByCopieId(c.getId()).forEach(r -> fichiers.add(r.getFichierChemin()));
        photos.findByCopieIdOrderByPriseLeAsc(c.getId()).forEach(p -> fichiers.add(p.getChemin()));
        copies.delete(c);
        copies.flush();
        Runnable supprimer = () -> fichiers.stream().filter(Objects::nonNull).forEach(stockage::supprimer);
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            supprimer.run();
                        }
                    });
        } else {
            supprimer.run();
        }
    }

    private static final String ALPHABET_ANONYME = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    /** Numero de copie tire au hasard (lettres et chiffres sans ambiguite), unique dans l'examen. */
    private String numeroAnonyme(Long examenId) {
        for (int essai = 0; essai < 20; essai++) {
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < 6; i++) {
                s.append(ALPHABET_ANONYME.charAt(hasard.nextInt(ALPHABET_ANONYME.length())));
            }
            if (!copies.existsByExamenIdAndNumeroAnonyme(examenId, s.toString())) {
                return s.toString();
            }
        }
        throw new IllegalStateException("Numero anonyme introuvable");
    }

    @Transactional(readOnly = true)
    public Passation reprendre(Long eleveId, Long copieId) {
        Copie c = copie(eleveId, copieId);
        if (c.getStatut() == StatutCopie.REMISE) {
            throw new BusinessException("Cette copie est deja remise");
        }
        return passation(c, examens.findById(c.getExamenId()).orElseThrow(), eleve(eleveId));
    }

    Passation passation(Copie c, Examen x, Eleve e) {
        List<QuestionEleve> qs = questionsEleve(x, c.getOrdreQuestions(), c.getOrdreChoix());
        List<ReponseEnregistree> deja = reponses.findByCopieId(c.getId()).stream()
                .map(r -> new ReponseEnregistree(r.getQuestionId(), r.getValeur() == null ? null : ContenuQuestion.lire(r.getValeur()),
                        r.getFichierNom(), r.getReponduLe()))
                .toList();
        Matiere m = structure.matiere(x.getMatiereId());
        return new Passation(c.getId(), x.getId(), x.getTitre(), m.getNom(), x.getConsignes(), x.getType(), c.getStatut(),
                c.getCommenceeLe(), c.getFinPrevue(), Instant.now(), c.getSorties(), x.getSortiesTolerees(),
                x.getReactionSortie(), x.isRetourArriere(), x.isPleinEcran(), x.isBloquerCopier(), x.isFiligrane(),
                x.isCamera(), x.getCameraIntervalleSecondes(), e.nomComplet(), e.getMatricule(), qs, deja,
                prolongeable(c, x));
    }

    /** Questions telles que l'eleve les voit, dans l'ordre tire pour lui (sans les bonnes reponses). */
    List<QuestionEleve> questionsEleve(Examen x, String ordreQuestions, String ordreChoixJson) {
        Map<Long, Question> parId = questions.findByExamenIdOrderByOrdreAsc(x.getId()).stream()
                .collect(Collectors.toMap(Question::getId, Function.identity()));
        JsonNode ordreChoix = ContenuQuestion.lire(ordreChoixJson);
        List<QuestionEleve> qs = new ArrayList<>();
        int numero = 1;
        for (String id : ContenuQuestion.listeDe(ContenuQuestion.lire(ordreQuestions))) {
            Question q = parId.get(Long.valueOf(id));
            if (q == null) {
                continue;
            }
            ObjectNode contenu = ContenuQuestion.pourEleve(q.getType(), ContenuQuestion.lire(q.getDonnees()),
                    ContenuQuestion.listeDe(ordreChoix.get(id)));
            qs.add(new QuestionEleve(q.getId(), numero++, q.getType(), q.getEnonce(), q.getPoints(), q.getDureeSecondes(),
                    contenu, MediaExamen.nature(q.getMediaNom())));
        }
        return qs;
    }

    /** Duree en minutes, tiers-temps compris pour un eleve qui en beneficie. */
    static int dureeEffective(Examen x, Eleve e) {
        if (!e.isTiersTemps() || x.getTiersTempsPourcent() == 0) {
            return x.getDureeMinutes();
        }
        return x.getDureeMinutes() + (int) Math.ceil(x.getDureeMinutes() * x.getTiersTempsPourcent() / 100.0);
    }

    // ================================================================ synchronisation

    public Etat synchroniser(Long eleveId, Long copieId, Lot lot) {
        Copie c = copie(eleveId, copieId);
        Examen x = examens.findById(c.getExamenId()).orElseThrow();
        Instant maintenant = Instant.now();
        String message = null;

        // 1. Incidents : un incident deja recu (meme cle) n'est pas compte deux fois.
        int nouvellesSorties = 0;
        if (lot.incidents() != null) {
            for (IncidentEnvoi i : lot.incidents()) {
                String type = i.type().trim().toUpperCase(Locale.ROOT);
                if (!TYPES_APPAREIL.contains(type) || incidents.existsByCopieIdAndCle(c.getId(), i.cle())) {
                    continue;
                }
                noter(c, i.cle(), type, i.survenuLe().isAfter(maintenant) ? maintenant : i.survenuLe(), i.detail());
                if (IncidentCopie.SORTIES.contains(type) && c.getStatut() == StatutCopie.EN_COURS
                        && x.getType() != TypeExamen.ENTRAINEMENT) {
                    c.setSorties(c.getSorties() + 1);
                    nouvellesSorties++;
                }
            }
        }

        // 1 bis. Temps rendu par le surveillant (code de prolongation), avant de juger l'heure des reponses.
        if (lot.prolongations() != null && c.getStatut() != StatutCopie.REMISE) {
            for (String code : lot.prolongations()) {
                prolonger(c, x, code);
            }
        }

        // 2. Reponses : retenues si donnees avant la fin prevue (horloge de l'appareil, bornee par celle du serveur).
        int acceptees = 0;
        int refusees = 0;
        if (lot.reponses() != null && !lot.reponses().isEmpty()) {
            if (c.getStatut() != StatutCopie.EN_COURS) {
                refusees = lot.reponses().size();
                message = c.getStatut() == StatutCopie.VERROUILLEE
                        ? "Copie bloquee : attendez que le surveillant la debloque" : "Copie deja remise";
            } else {
                Set<Long> permises = new HashSet<>(ContenuQuestion.listeDe(ContenuQuestion.lire(c.getOrdreQuestions()))
                        .stream().map(Long::valueOf).toList());
                Map<Long, Reponse> existantes = reponses.findByCopieId(c.getId()).stream()
                        .collect(Collectors.toMap(Reponse::getQuestionId, Function.identity()));
                Instant limite = c.getFinPrevue().plusSeconds(TOLERANCE_SECONDES);
                for (ReponseEnvoi r : lot.reponses()) {
                    Instant le = r.reponduLe() == null || r.reponduLe().isAfter(maintenant) ? maintenant : r.reponduLe();
                    String valeur = r.valeur() == null || r.valeur().isNull() ? null : r.valeur().toString();
                    if (!permises.contains(r.questionId()) || le.isAfter(limite)
                            || (valeur != null && valeur.length() > TAILLE_MAX_REPONSE)) {
                        refusees++;
                        continue;
                    }
                    Reponse rep = existantes.get(r.questionId());
                    if (rep != null && rep.getReponduLe() != null && rep.getReponduLe().isAfter(le)) {
                        // Lot arrive dans le desordre : la reponse deja connue est plus recente.
                        acceptees++;
                        continue;
                    }
                    if (rep == null) {
                        rep = new Reponse();
                        rep.setCopieId(c.getId());
                        rep.setQuestionId(r.questionId());
                        existantes.put(r.questionId(), rep);
                    }
                    rep.setValeur(valeur);
                    rep.setReponduLe(le);
                    reponses.save(rep);
                    acceptees++;
                    if (maintenant.isAfter(limite)) {
                        c.setRemiseTardive(true);
                    }
                }
            }
        }

        // 3. Nouvelle sortie au-dela de la limite : avertir, bloquer ou remettre, selon l'examen. Seule une
        //    nouvelle sortie declenche la regle : une copie debloquee par le surveillant reste ouverte.
        if (nouvellesSorties > 0 && c.getStatut() == StatutCopie.EN_COURS && c.getSorties() > x.getSortiesTolerees()) {
            if (x.getReactionSortie() == ReactionSortie.VERROUILLER) {
                c.setStatut(StatutCopie.VERROUILLEE);
                noter(c, "srv-verrou-" + c.getSorties(), "VERROUILLAGE", maintenant,
                        c.getSorties() + " sorties pour " + x.getSortiesTolerees() + " tolerees");
                message = "Trop de sorties : votre copie est bloquee. Appelez le surveillant.";
            } else if (x.getReactionSortie() == ReactionSortie.SOUMETTRE) {
                remettre(c, x, true, "Sorties de l'examen au-dela de la limite");
                message = "Trop de sorties : votre copie a ete remise automatiquement.";
            }
        }

        // 4. Remise demandee par l'eleve, ou par l'appareil a la fin du temps.
        if (lot.remettre() && c.getStatut() != StatutCopie.REMISE) {
            if (c.getStatut() == StatutCopie.VERROUILLEE && !lot.auto()) {
                message = "Copie bloquee : attendez que le surveillant la debloque";
            } else {
                remettre(c, x, lot.auto(), lot.auto() ? (lot.motif() == null ? "Temps ecoule" : lot.motif()) : null);
            }
        }
        if (lot.recu() != null && !lot.recu().isBlank() && c.getStatut() == StatutCopie.REMISE) {
            String recu = ChiffrementHorsLigne.normaliser(lot.recu());
            noter(c, "recu-" + recu, "RECU", maintenant, "Recu de remise affiche a l'eleve : " + recu);
        }
        return etat(c, x, acceptees, refusees, message);
    }

    /**
     * Code de prolongation donne par le surveillant (imprime ou affiche) : il rend du temps a la copie,
     * une seule fois par code. Un code inconnu est note au journal, sans effet.
     */
    void prolonger(Copie c, Examen x, String saisi) {
        String code = ChiffrementHorsLigne.normaliser(saisi);
        if (code.isEmpty() || x.getCodesProlongation() == null) {
            return;
        }
        if (!prolongeable(c, x) || c.getStatut() != StatutCopie.EN_COURS) {
            noter(c, "code-refuse-" + code, "CODE_INVALIDE", Instant.now(),
                    "Code de prolongation refuse : reserve aux copies hors ligne et au kit de salle, copie en cours");
            return;
        }
        for (JsonNode p : ContenuQuestion.lire(x.getCodesProlongation())) {
            if (code.equals(p.path("code").asText())) {
                String cle = "prolongation-" + code;
                if (!incidents.existsByCopieIdAndCle(c.getId(), cle)) {
                    int minutes = p.path("minutes").asInt();
                    // shortcut: le plafond compte aussi le temps ajoute a la main par le surveillant ; a separer si genant.
                    if (c.getMinutesAjoutees() + minutes > MINUTES_PROLONGATION_MAX) {
                        noter(c, "plafond-" + code, "CODE_INVALIDE", Instant.now(), "Code de prolongation refuse : "
                                + MINUTES_PROLONGATION_MAX + " minutes rendues au plus par copie");
                        return;
                    }
                    c.setFinPrevue(c.getFinPrevue().plus(Duration.ofMinutes(minutes)));
                    c.setMinutesAjoutees(c.getMinutesAjoutees() + minutes);
                    noter(c, cle, "PROLONGATION", Instant.now(), minutes + " min rendues par code du surveillant (n° "
                            + p.path("numero").asInt() + ")");
                }
                return;
            }
        }
        noter(c, "code-faux-" + code, "CODE_INVALIDE", Instant.now(), "Code de prolongation inconnu : " + code);
    }

    /** Les codes ne valent que pour une copie commencee sans reseau ou passee sur un kit de salle. */
    boolean prolongeable(Copie c, Examen x) {
        return x.getOrigineId() != null || demarreeHorsLigne(c);
    }

    boolean demarreeHorsLigne(Copie c) {
        return c.getId() != null && incidents.existsByCopieIdAndCle(c.getId(), "demarrage-hors-ligne");
    }

    @Transactional(readOnly = true)
    public Etat etat(Long eleveId, Long copieId) {
        Copie c = copie(eleveId, copieId);
        return etat(c, examens.findById(c.getExamenId()).orElseThrow(), 0, 0, null);
    }

    private static Etat etat(Copie c, Examen x, int acceptees, int refusees, String message) {
        return new Etat(c.getId(), c.getStatut(), c.getSorties(), x.getSortiesTolerees(), c.getFinPrevue(), Instant.now(),
                acceptees, refusees, c.isRemiseTardive(), message);
    }

    // ================================================================ remise et correction automatique

    /** Remise d'office par le serveur (temps depasse depuis longtemps, eleve parti). */
    public void remettreDOffice(Long copieId) {
        Copie c = copies.findById(copieId).orElseThrow();
        if (c.getStatut() != StatutCopie.REMISE) {
            Examen x = examens.findById(c.getExamenId()).orElseThrow();
            // Copie deja remise par l'eleve puis reprise sans etre renvoyee : elle reste une remise volontaire.
            if (incidents.existsByCopieIdAndType(c.getId(), "REPRISE")) {
                remettre(c, x, false, "Copie reprise, renvoyee telle quelle a la fin du temps");
            } else {
                remettre(c, x, true, "Temps ecoule (remise par le serveur)");
            }
        }
    }

    void remettre(Copie c, Examen x, boolean auto, String motif) {
        Map<Long, Question> parId = questions.findByExamenIdOrderByOrdreAsc(x.getId()).stream()
                .collect(Collectors.toMap(Question::getId, Function.identity()));
        Map<Long, Reponse> parQuestion = reponses.findByCopieId(c.getId()).stream()
                .collect(Collectors.toMap(Reponse::getQuestionId, Function.identity()));
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal obtenus = BigDecimal.ZERO;
        boolean aCorriger = false;
        for (Question q : parId.values()) {
            total = total.add(q.getPoints());
            Reponse r = parQuestion.get(q.getId());
            if (!q.getType().isAutomatique()) {
                aCorriger |= r != null && (r.getValeur() != null || r.getFichierChemin() != null);
                continue;
            }
            BigDecimal points = ContenuQuestion.corriger(q.getType(), ContenuQuestion.lire(q.getDonnees()),
                    r == null || r.getValeur() == null ? null : ContenuQuestion.lire(r.getValeur()), q.getPoints());
            if (r != null) {
                r.setPoints(points);
                r.setCorrigee(true);
            }
            obtenus = obtenus.add(Objects.requireNonNullElse(points, BigDecimal.ZERO));
        }
        c.setPointsAuto(obtenus);
        c.setACorriger(aCorriger);
        c.setEtatCorrection(aCorriger ? EtatCorrection.A_CORRIGER : EtatCorrection.CORRIGEE);
        // Sans question a corriger a la main, la note est connue tout de suite (publiee plus tard par le prof).
        c.setNote(aCorriger || total.signum() == 0 ? null
                : obtenus.multiply(x.getNoteSur()).divide(total, 2, RoundingMode.HALF_UP));
        c.setStatut(StatutCopie.REMISE);
        c.setRemiseLe(Instant.now());
        c.setRemiseAuto(auto);
        c.setMotifRemise(motif);
        noter(c, "srv-remise-" + c.getRemiseLe().toEpochMilli(), "REMISE", c.getRemiseLe(), auto ? motif : "Remise par l'eleve");
    }

    void noter(Copie c, String cle, String type, Instant le, String detail) {
        if (incidents.existsByCopieIdAndCle(c.getId(), cle)) {
            return;
        }
        IncidentCopie i = new IncidentCopie();
        i.setCopieId(c.getId());
        i.setCle(cle);
        i.setType(type);
        i.setSurvenuLe(le);
        i.setDetail(detail == null ? null : detail.substring(0, Math.min(255, detail.length())));
        incidents.save(i);
    }

    /** Pour la surveillance : journal d'une copie par le serveur (deblocage, temps ajoute). */
    void noterServeur(Copie c, String type, String detail) {
        noter(c, "srv-" + type.toLowerCase(Locale.ROOT) + "-" + System.nanoTime(), type, Instant.now(), detail);
    }

    // ================================================================ fichiers et medias

    /** reponduLe : heure du depot sur l'appareil, pour un fichier choisi hors ligne et envoye au retour du reseau. */
    public Etat deposerFichier(Long eleveId, Long copieId, Long questionId, MultipartFile fichier, Instant reponduLe) {
        Copie c = copie(eleveId, copieId);
        Examen x = examens.findById(c.getExamenId()).orElseThrow();
        Instant maintenant = Instant.now();
        Instant le = reponduLe == null || reponduLe.isAfter(maintenant) ? maintenant : reponduLe;
        if (le.isBefore(c.getCommenceeLe())) {
            le = c.getCommenceeLe();
        }
        Instant limite = c.getFinPrevue().plusSeconds(TOLERANCE_SECONDES);
        // Copie en ligne : un fichier garde pendant une coupure arrive au plus tard avec la remise d'office.
        boolean tropTard = !demarreeHorsLigne(c) && maintenant.isAfter(limite.plus(DELAI_SYNCHRONISATION));
        if (c.getStatut() != StatutCopie.EN_COURS || le.isAfter(limite) || tropTard) {
            throw new BusinessException("La copie n'accepte plus de fichier");
        }
        if (maintenant.isAfter(limite)) {
            c.setRemiseTardive(true);
        }
        Question q = questionDeLaCopie(c, questionId);
        if (q.getType() != TypeQuestion.FICHIER) {
            throw new BusinessException("Cette question n'attend pas de fichier");
        }
        List<String> voulues = ContenuQuestion.listeDe(ContenuQuestion.lire(q.getDonnees()).get("extensions"));
        Set<String> permises = voulues.isEmpty() ? MediaExamen.EXTENSIONS_REMISE
                : voulues.stream().filter(MediaExamen.EXTENSIONS_REMISE::contains).collect(Collectors.toSet());
        String chemin = stockage.enregistrer(fichier, "examens-copies/" + c.getId(), permises);
        Reponse r = reponses.findByCopieIdAndQuestionId(c.getId(), questionId).orElseGet(() -> {
            Reponse n = new Reponse();
            n.setCopieId(c.getId());
            n.setQuestionId(questionId);
            return n;
        });
        stockage.supprimer(r.getFichierChemin());
        r.setFichierChemin(chemin);
        r.setFichierNom(java.nio.file.Path.of(fichier.getOriginalFilename() == null ? "fichier"
                : fichier.getOriginalFilename()).getFileName().toString());
        r.setReponduLe(le);
        reponses.save(r);
        return etat(c, x, 1, 0, null);
    }

    public record Media(Resource contenu, String nom) {
    }

    @Transactional(readOnly = true)
    public Media media(Long eleveId, Long copieId, Long questionId) {
        Copie c = copie(eleveId, copieId);
        if (c.getStatut() == StatutCopie.REMISE) {
            throw new BusinessException("Copie remise");
        }
        Question q = questionDeLaCopie(c, questionId);
        if (q.getMediaChemin() == null) {
            throw new ResourceNotFoundException("Pas de media");
        }
        return new Media(stockage.charger(q.getMediaChemin()), q.getMediaNom());
    }

    private Question questionDeLaCopie(Copie c, Long questionId) {
        if (!ContenuQuestion.listeDe(ContenuQuestion.lire(c.getOrdreQuestions())).contains(String.valueOf(questionId))) {
            throw new ResourceNotFoundException("Question introuvable");
        }
        return questions.findById(questionId).orElseThrow(() -> new ResourceNotFoundException("Question introuvable"));
    }

    // ================================================================ camera

    /** Au plus une photo par demi-intervalle (10 s minimum) et 500 par copie : l'exces est ignore. */
    static final int PHOTOS_MAX = 500;
    private static final long TAILLE_MAX_PHOTO = 400_000;

    /**
     * priseLe : heure de la photo sur l'appareil, pour une photo prise hors ligne et envoyee au retour
     * du reseau, meme apres la remise (si elle a ete prise avant).
     */
    public void deposerPhoto(Long eleveId, Long copieId, MultipartFile fichier, Instant priseLe) {
        Copie c = copie(eleveId, copieId);
        Examen x = examens.findById(c.getExamenId()).orElseThrow();
        Instant maintenant = Instant.now();
        boolean differee = priseLe != null && priseLe.isBefore(maintenant.minusSeconds(TOLERANCE_SECONDES));
        Instant prise = !differee ? maintenant : priseLe.isBefore(c.getCommenceeLe()) ? c.getCommenceeLe() : priseLe;
        boolean apresRemise = c.getStatut() == StatutCopie.REMISE
                && (!differee || c.getRemiseLe() == null || prise.isAfter(c.getRemiseLe()));
        if (!x.isCamera() || apresRemise) {
            throw new BusinessException("Cette copie n'attend pas de photo");
        }
        if (fichier == null || fichier.isEmpty() || fichier.getSize() > TAILLE_MAX_PHOTO) {
            throw new BusinessException("Photo vide ou trop lourde");
        }
        int ecart = Math.max(10, x.getCameraIntervalleSecondes() / 2);
        // Les photos differees arrivent en rafale au retour du reseau : seul le plafond s'applique.
        boolean tropTot = !differee && photos.findFirstByCopieIdOrderByPriseLeDesc(c.getId())
                .map(p -> p.getPriseLe().isAfter(maintenant.minusSeconds(ecart))).orElse(false);
        if (tropTot || photos.countByCopieId(c.getId()) >= PHOTOS_MAX) {
            return;
        }
        PhotoCopie p = new PhotoCopie();
        p.setCopieId(c.getId());
        p.setPriseLe(prise);
        p.setChemin(stockage.enregistrer(fichier, "examens-photos/" + c.getId(), Set.of("jpg", "jpeg")));
        photos.save(p);
    }

    // ================================================================ resultat publie

    public record LigneResultat(int numero, TypeQuestion type, String enonce, BigDecimal pointsMax, BigDecimal points,
                                String commentaire, String votreReponse, String bonneReponse, String explication,
                                /** Images des choix (A, B...) pour le PDF ; absentes du JSON pour garder l'ecran leger. */
                                @com.fasterxml.jackson.annotation.JsonIgnore List<String> images) {
    }

    public record Resultat(Long copieId, String titre, String matiere, TypeExamen type, BigDecimal note,
                           BigDecimal noteSur, Instant publieesLe, boolean corrigeVisible, BigDecimal moyenne,
                           BigDecimal noteMin, BigDecimal noteMax, int notes, List<LigneResultat> questions,
                           int tentative, BigDecimal meilleureNote, boolean certificat,
                           /** Examen termine : la copie corrigee se telecharge en PDF. */
                           boolean telechargeable) {
    }

    /** Copie corrigee, visible par l'eleve une fois les notes publiees ; le corrige seulement si le prof l'a permis. */
    @Transactional(readOnly = true)
    public Resultat resultat(Long eleveId, Long copieId) {
        Copie c = copie(eleveId, copieId);
        Examen x = examens.findById(c.getExamenId()).orElseThrow();
        boolean entrainement = x.getType() == TypeExamen.ENTRAINEMENT;
        if (c.getStatut() != StatutCopie.REMISE || !(x.isNotesPubliees()
                || (entrainement && c.getEtatCorrection() == EtatCorrection.CORRIGEE))) {
            throw new BusinessException(entrainement ? "Votre copie attend encore la correction du prof"
                    : "Les notes de cet examen ne sont pas encore publiees");
        }
        // L'entrainement montre toujours le corrige : il sert a apprendre.
        boolean corrige = x.isCorrigeVisible() || entrainement;
        Map<Long, Reponse> parQuestion = reponses.findByCopieId(c.getId()).stream()
                .collect(Collectors.toMap(Reponse::getQuestionId, Function.identity()));
        List<LigneResultat> lignes = new ArrayList<>();
        int numero = 1;
        for (Question q : questions.findByExamenIdOrderByOrdreAsc(x.getId())) {
            JsonNode d = ContenuQuestion.lire(q.getDonnees());
            Reponse r = parQuestion.get(q.getId());
            lignes.add(new LigneResultat(numero++, q.getType(), q.getEnonce(), q.getPoints(),
                    r == null || r.getPoints() == null ? BigDecimal.ZERO : r.getPoints(),
                    r == null ? null : r.getCommentaire(),
                    r == null ? null : RenduReponse.eleve(q.getType(), d,
                            r.getValeur() == null ? null : ContenuQuestion.lire(r.getValeur()), r.getFichierNom()),
                    corrige ? RenduReponse.attendue(q.getType(), d) : null,
                    corrige ? q.getExplication() : null,
                    d.path("choix").findValuesAsText("image").isEmpty() ? List.of()
                            : java.util.stream.StreamSupport.stream(d.path("choix").spliterator(), false)
                                    .map(ch -> ch.path("image").asText(null)).toList()));
        }
        List<BigDecimal> notes = copies.findByExamenId(x.getId()).stream().map(Copie::getNote)
                .filter(Objects::nonNull).toList();
        BigDecimal moyenne = notes.isEmpty() ? null : notes.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(notes.size()), 2, RoundingMode.HALF_UP);
        return new Resultat(c.getId(), x.getTitre(), structure.matiere(x.getMatiereId()).getNom(), x.getType(),
                c.getNote(), x.getNoteSur(), x.getNotesPublieesLe(), corrige, moyenne,
                notes.stream().min(BigDecimal::compareTo).orElse(null),
                notes.stream().max(BigDecimal::compareTo).orElse(null), notes.size(), lignes,
                c.getTentative(), meilleure(c),
                certificats.findByCopieId(c.getId()).filter(z -> !z.isRevoque()).isPresent(), termine(x));
    }

    /** PDF de la copie corrigee, une fois les notes visibles et l'examen termine. */
    @Transactional(readOnly = true)
    public byte[] copiePdf(Long eleveId, Long copieId) {
        Resultat r = resultat(eleveId, copieId);
        if (!r.telechargeable()) {
            throw new BusinessException("Votre copie sera telechargeable a la fin de l'examen");
        }
        Copie c = copie(eleveId, copieId);
        Eleve e = eleve(eleveId);
        Etablissement etab = structure.etablissement(e.getEtablissementId());
        String classe = e.getClasseId() == null ? null : structure.classe(e.getClasseId()).getNom();
        return tg.parcauto.api.examen.bilan.PdfExamen.copie(new tg.parcauto.api.examen.bilan.PdfExamen.DonneesCopie(
                etab.getNom(), etab.getAdresse(),
                etab.getLogoBase64() == null ? null : java.util.Base64.getDecoder().decode(etab.getLogoBase64()),
                e.nomComplet(), e.getMatricule(), classe, r));
    }

    private static boolean termine(Examen x) {
        return x.getStatut() == StatutExamen.CLOS || Instant.now().isAfter(x.getFin());
    }

    // ================================================================ outils

    Copie copie(Long eleveId, Long copieId) {
        return copies.findById(copieId).filter(c -> c.getEleveId().equals(eleveId))
                .orElseThrow(() -> new ResourceNotFoundException("Copie introuvable"));
    }

    Eleve eleve(Long id) {
        return eleves.findById(id).orElseThrow(ContexteEleveInterceptor.SessionEleveExpireeException::new);
    }

    static ObjectMapper json() {
        return JSON;
    }
}
