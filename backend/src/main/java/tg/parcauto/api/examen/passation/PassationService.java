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
import tg.parcauto.api.examen.structure.Matiere;
import tg.parcauto.api.examen.structure.StructureService;
import tg.parcauto.api.parc.document.StockageFichierService;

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
    private final SecureRandom hasard = new SecureRandom();

    // ================================================================ vues et requetes

    public record ExamenEleve(Long id, String titre, TypeExamen type, String matiere, Instant debut, Instant fin,
                              int dureeMinutes, int dureeEffectiveMinutes, boolean codeRequis, String etat,
                              Long copieId, BigDecimal note, BigDecimal noteSur, long questions) {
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
                            List<QuestionEleve> questions, List<ReponseEnregistree> reponses) {
    }

    public record Commencer(@Size(max = 8) String code) {
    }

    public record ReponseEnvoi(@NotNull Long questionId, JsonNode valeur, Instant reponduLe) {
    }

    public record IncidentEnvoi(@NotBlank @Size(max = 40) String cle, @NotBlank @Size(max = 25) String type,
                                @NotNull Instant survenuLe, @Size(max = 255) String detail) {
    }

    public record Lot(@Size(max = 500) List<@Valid ReponseEnvoi> reponses,
                      @Size(max = 500) List<@Valid IncidentEnvoi> incidents,
                      boolean remettre, boolean auto, @Size(max = 120) String motif) {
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
        if (e.getClasseId() == null) {
            return List.of();
        }
        List<Examen> liste = examens.visiblesPourClasse(e.getClasseId());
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
            BigDecimal note = c != null && x.isNotesPubliees() ? c.getNote() : null;
            Matiere m = matieres.get(x.getMatiereId());
            vues.add(new ExamenEleve(x.getId(), x.getTitre(), x.getType(), m == null ? "" : m.getNom(), x.getDebut(),
                    x.getFin(), x.getDureeMinutes(), dureeEffective(x, e), x.getCodeAcces() != null, etat,
                    c == null ? null : c.getId(), note, x.getNoteSur(), questions.countByExamenId(x.getId())));
        }
        return vues;
    }

    // ================================================================ commencer, reprendre

    public Passation commencer(Long eleveId, Long examenId, Commencer demande) {
        Eleve e = eleve(eleveId);
        Examen x = examens.findById(examenId).orElseThrow(() -> new ResourceNotFoundException("Examen introuvable"));
        if (e.getClasseId() == null || !x.getClasses().contains(e.getClasseId()) || x.getStatut() == StatutExamen.BROUILLON) {
            throw new ResourceNotFoundException("Examen introuvable");
        }
        Copie existante = copies.findByExamenIdAndEleveId(examenId, eleveId).orElse(null);
        if (existante != null) {
            if (existante.getStatut() == StatutCopie.REMISE) {
                throw new BusinessException("Vous avez deja remis votre copie pour cet examen");
            }
            return passation(existante, x, e);
        }
        Instant maintenant = Instant.now();
        if (x.getStatut() == StatutExamen.CLOS || maintenant.isAfter(x.getFin())) {
            throw new BusinessException("Cet examen est termine");
        }
        if (maintenant.isBefore(x.getDebut())) {
            throw new BusinessException("Cet examen n'a pas encore commence");
        }
        if (x.getCodeAcces() != null) {
            String cle = "examen-code:" + eleveId;
            limiteur.verifier(cle, 10, Duration.ofMinutes(10), "Trop de codes faux : patientez quelques minutes");
            String saisi = demande == null || demande.code() == null ? "" : demande.code().trim().toUpperCase(Locale.ROOT);
            if (!java.security.MessageDigest.isEqual(saisi.getBytes(), x.getCodeAcces().getBytes())) {
                limiteur.noter(cle);
                throw new BusinessException("Code d'acces incorrect : demandez-le a votre surveillant");
            }
        }
        List<Question> qs = questions.findByExamenIdOrderByOrdreAsc(examenId);
        if (qs.isEmpty()) {
            throw new BusinessException("Cet examen n'a pas encore de questions");
        }
        // Tirage de l'ordre des questions et de l'ordre des choix, garde dans la copie.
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
        int duree = dureeEffective(x, e);
        int extra = duree - x.getDureeMinutes();
        Instant fin = maintenant.plus(Duration.ofMinutes(duree));
        Instant finFenetre = x.getFin().plus(Duration.ofMinutes(extra));
        Copie c = new Copie();
        c.setExamenId(examenId);
        c.setEleveId(eleveId);
        c.setCommenceeLe(maintenant);
        c.setFinPrevue(fin.isAfter(finFenetre) ? finFenetre : fin);
        c.setOrdreQuestions(ContenuQuestion.ecrire(ordre));
        c.setOrdreChoix(ContenuQuestion.ecrire(ordreChoix));
        try {
            c = copies.saveAndFlush(c);
        } catch (DataIntegrityViolationException doublon) {
            // Double appui sur « Commencer » : la copie creee par le premier appel est reprise.
            throw new BusinessException("Votre copie vient d'etre ouverte : rechargez la page");
        }
        return passation(c, x, e);
    }

    @Transactional(readOnly = true)
    public Passation reprendre(Long eleveId, Long copieId) {
        Copie c = copie(eleveId, copieId);
        if (c.getStatut() == StatutCopie.REMISE) {
            throw new BusinessException("Cette copie est deja remise");
        }
        return passation(c, examens.findById(c.getExamenId()).orElseThrow(), eleve(eleveId));
    }

    private Passation passation(Copie c, Examen x, Eleve e) {
        Map<Long, Question> parId = questions.findByExamenIdOrderByOrdreAsc(x.getId()).stream()
                .collect(Collectors.toMap(Question::getId, Function.identity()));
        JsonNode ordreChoix = ContenuQuestion.lire(c.getOrdreChoix());
        List<QuestionEleve> qs = new ArrayList<>();
        int numero = 1;
        for (String id : ContenuQuestion.listeDe(ContenuQuestion.lire(c.getOrdreQuestions()))) {
            Question q = parId.get(Long.valueOf(id));
            if (q == null) {
                continue;
            }
            ObjectNode contenu = ContenuQuestion.pourEleve(q.getType(), ContenuQuestion.lire(q.getDonnees()),
                    ContenuQuestion.listeDe(ordreChoix.get(id)));
            qs.add(new QuestionEleve(q.getId(), numero++, q.getType(), q.getEnonce(), q.getPoints(), q.getDureeSecondes(),
                    contenu, MediaExamen.nature(q.getMediaNom())));
        }
        List<ReponseEnregistree> deja = reponses.findByCopieId(c.getId()).stream()
                .map(r -> new ReponseEnregistree(r.getQuestionId(), r.getValeur() == null ? null : ContenuQuestion.lire(r.getValeur()),
                        r.getFichierNom(), r.getReponduLe()))
                .toList();
        Matiere m = structure.matiere(x.getMatiereId());
        return new Passation(c.getId(), x.getId(), x.getTitre(), m.getNom(), x.getConsignes(), x.getType(), c.getStatut(),
                c.getCommenceeLe(), c.getFinPrevue(), Instant.now(), c.getSorties(), x.getSortiesTolerees(),
                x.getReactionSortie(), x.isRetourArriere(), x.isPleinEcran(), x.isBloquerCopier(), x.isFiligrane(),
                x.isCamera(), x.getCameraIntervalleSecondes(), e.nomComplet(), e.getMatricule(), qs, deja);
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
        return etat(c, x, acceptees, refusees, message);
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
            remettre(c, examens.findById(c.getExamenId()).orElseThrow(), true, "Temps ecoule (remise par le serveur)");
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
        // Sans question a corriger a la main, la note est connue tout de suite (publiee plus tard par le prof).
        c.setNote(aCorriger || total.signum() == 0 ? null
                : obtenus.multiply(x.getNoteSur()).divide(total, 2, RoundingMode.HALF_UP));
        c.setStatut(StatutCopie.REMISE);
        c.setRemiseLe(Instant.now());
        c.setRemiseAuto(auto);
        c.setMotifRemise(motif);
        noter(c, "srv-remise", "REMISE", Instant.now(), auto ? motif : "Remise par l'eleve");
    }

    private void noter(Copie c, String cle, String type, Instant le, String detail) {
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

    public Etat deposerFichier(Long eleveId, Long copieId, Long questionId, MultipartFile fichier) {
        Copie c = copie(eleveId, copieId);
        Examen x = examens.findById(c.getExamenId()).orElseThrow();
        if (c.getStatut() != StatutCopie.EN_COURS
                || Instant.now().isAfter(c.getFinPrevue().plusSeconds(TOLERANCE_SECONDES))) {
            throw new BusinessException("La copie n'accepte plus de fichier");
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
        r.setReponduLe(Instant.now());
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

    // ================================================================ outils

    private Copie copie(Long eleveId, Long copieId) {
        return copies.findById(copieId).filter(c -> c.getEleveId().equals(eleveId))
                .orElseThrow(() -> new ResourceNotFoundException("Copie introuvable"));
    }

    private Eleve eleve(Long id) {
        return eleves.findById(id).orElseThrow(ContexteEleveInterceptor.SessionEleveExpireeException::new);
    }

    static ObjectMapper json() {
        return JSON;
    }
}
