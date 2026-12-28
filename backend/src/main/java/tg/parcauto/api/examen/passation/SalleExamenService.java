package tg.parcauto.api.examen.passation;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.concours.Inscription;
import tg.parcauto.api.examen.concours.InscriptionRepository;
import tg.parcauto.api.examen.concours.StatutInscription;
import tg.parcauto.api.examen.correction.CorrectionRepository;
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
import tg.parcauto.api.examen.structure.Classe;
import tg.parcauto.api.examen.structure.Etablissement;
import tg.parcauto.api.examen.structure.EtablissementRepository;
import tg.parcauto.api.examen.structure.Matiere;
import tg.parcauto.api.examen.structure.StructureService;
import tg.parcauto.api.parc.document.StockageFichierService;
import tg.parcauto.api.presence.SecuritePresence;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Kit de salle, cote serveur : le paquet que le kit importe avant l'examen (examen, questions et medias,
 * eleves attendus), et la reception des copies que le kit renvoie des qu'internet revient.
 * <p>
 * Le kit est authentifie par le jeton de salle de l'examen (HMAC de la cle hors ligne) : il n'a pas de
 * compte sur le serveur. Une copie recue du kit est marquee {@code depuisSalle} et remplacee a chaque envoi.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class SalleExamenService {

    static final int VERSION = 1;
    /** Medias du paquet (avant base64) : le fichier doit passer la limite d'envoi de 60 Mo. */
    private static final long MEDIAS_MAX = 40L * 1024 * 1024;
    private static final long FICHIER_MAX = 25L * 1024 * 1024;

    private final ExamenRepository examens;
    private final QuestionRepository questions;
    private final CopieRepository copies;
    private final ReponseRepository reponses;
    private final EleveRepository eleves;
    private final InscriptionRepository inscriptions;
    private final CorrectionRepository corrections;
    private final EtablissementRepository etablissements;
    private final StructureService structure;
    private final StockageFichierService stockage;
    private final OuvertureCopieService ouverturesCopie;
    private final IncidentCopieService incidentsCopie;
    private final RemiseCopieService remises;
    private final HorsLigneService horsLigne;
    private final PerimetreExamen perimetre;

    static final com.fasterxml.jackson.databind.ObjectMapper JSON = new com.fasterxml.jackson.databind.ObjectMapper()
            .findAndRegisterModules().disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    // ================================================================ format echange

    public record PaquetSalle(int version, Instant genereLe, String origineUrl, String jeton,
                              EtablissementSalle etablissement, MatiereSalle matiere, ExamenSalle examen,
                              List<ClasseSalle> classes, List<EleveSalle> eleves, List<QuestionSalle> questions) {
    }

    public record EtablissementSalle(String code, String nom, String logoBase64) {
    }

    public record MatiereSalle(String nom, String code, BigDecimal coefficient) {
    }

    public record ExamenSalle(Long id, String titre, String consignes, TypeExamen type, Instant debut, Instant fin,
                              int dureeMinutes, BigDecimal noteSur, BigDecimal coefficient, String codeAcces,
                              boolean melangerQuestions, boolean melangerReponses, boolean retourArriere,
                              boolean pleinEcran, boolean bloquerCopier, boolean filigrane, ReactionSortie reactionSortie,
                              int sortiesTolerees, boolean camera, int cameraIntervalleSecondes, int tiersTempsPourcent,
                              boolean entreeQr, boolean anonymat, String codeDepart, String selHorsLigne,
                              String cleHorsLigne, String codesProlongation) {
    }

    /** Classe de l'examen ; id nul : candidats d'un concours inscrits sans classe. */
    public record ClasseSalle(Long id, String nom, String niveau) {
    }

    /** Sans mot de passe : sur le kit, l'eleve se connecte avec un PIN de salle (voir KitSalleService.pin). */
    public record EleveSalle(Long id, String matricule, String nom, String prenom, Long classeId, boolean tiersTemps) {
    }

    public record QuestionSalle(Long id, int ordre, TypeQuestion type, String enonce, BigDecimal points,
                                Integer dureeSecondes, String donnees, String explication, String mediaNom, String media) {
    }

    /** Envoi du kit : les copies de l'examen, avec les identifiants du serveur. */
    public record EnvoiSalle(@NotNull Long examenId, @Size(max = 64) String jeton,
                             @NotNull @Size(max = 500) List<@Valid CopieSalle> copies) {
    }

    public record CopieSalle(@NotNull Long eleveId, @NotBlank @Size(max = 30) String matricule,
                             @NotNull Instant commenceeLe, @NotNull Instant finPrevue, @NotNull StatutCopie statut,
                             Instant remiseLe, boolean remiseAuto, @Size(max = 120) String motifRemise,
                             boolean remiseTardive, int sorties, int minutesAjoutees, Instant entreeSalleLe,
                             @NotNull @Size(max = 500) List<Long> ordreQuestions, JsonNode ordreChoix,
                             @Size(max = 500) List<@Valid ReponseSalle> reponses,
                             @Size(max = 2000) List<@Valid IncidentSalle> incidents) {
    }

    public record ReponseSalle(@NotNull Long questionId, JsonNode valeur, Instant reponduLe,
                               @Size(max = 255) String fichierNom, String fichier) {
    }

    public record IncidentSalle(@NotBlank @Size(max = 60) String cle, @NotBlank @Size(max = 25) String type,
                                @NotNull Instant survenuLe, @Size(max = 255) String detail) {
    }

    // ================================================================ paquet

    /** Paquet a importer sur le kit : reserve a l'administrateur et au prof de l'examen (il contient le corrige). */
    public PaquetSalle paquet(Long examenId, String origine, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen x = examens.findById(examenId).orElseThrow(() -> ResourceNotFoundException.of("Examen", examenId));
        perimetre.exigerEcriture(pe, x, utilisateurId);
        if (x.getType() == TypeExamen.ENTRAINEMENT) {
            throw new BusinessException("Les entrainements se font en ligne : pas de kit de salle");
        }
        if (x.getStatut() != StatutExamen.PUBLIE) {
            throw new BusinessException(x.getStatut() == StatutExamen.BROUILLON
                    ? "Publiez l'examen avant de preparer le kit de salle" : "Cet examen est clos");
        }
        if (x.isNotesPubliees() || Instant.now().isAfter(x.getFin())) {
            throw new BusinessException("Cet examen est termine");
        }
        String origineUrl = origine(origine);
        x = horsLigne.assurerCles(x);
        List<Question> qs = questions.findByExamenIdOrderByOrdreAsc(examenId);
        if (qs.isEmpty()) {
            throw new BusinessException("Cet examen n'a pas encore de questions");
        }
        Etablissement et = etablissements.findById(x.getEtablissementId()).orElseThrow();
        Matiere m = structure.matiere(x.getMatiereId());

        // Eleves attendus : les classes de l'examen, et les candidats inscrits (concours). Un eleve qui a deja
        // commence en ligne continue en ligne : il n'est pas mis dans le kit.
        Map<Long, Eleve> attendus = new java.util.LinkedHashMap<>();
        eleves.findByClasseIdInAndActifTrue(x.getClasses()).forEach(e -> attendus.put(e.getId(), e));
        for (Inscription i : inscriptions.findByExamenIdOrderByCreeLeDesc(examenId)) {
            if (i.getStatut() == StatutInscription.PAYEE && i.getEleveId() != null) {
                eleves.findById(i.getEleveId()).filter(Eleve::isActif).ifPresent(e -> attendus.putIfAbsent(e.getId(), e));
            }
        }
        copies.findByExamenId(examenId).stream().filter(c -> !c.isDepuisSalle()).forEach(c -> attendus.remove(c.getEleveId()));

        Map<Long, Classe> classes = structure.classesParId(x.getClasses());
        List<ClasseSalle> classesSalle = new ArrayList<>(classes.values().stream()
                .map(c -> new ClasseSalle(c.getId(), c.getNom(), c.getNiveau())).toList());
        List<EleveSalle> elevesSalle = new ArrayList<>();
        boolean candidats = false;
        for (Eleve e : attendus.values()) {
            boolean parClasse = e.getClasseId() != null && classes.containsKey(e.getClasseId());
            candidats |= !parClasse;
            elevesSalle.add(new EleveSalle(e.getId(), e.getMatricule(), e.getNom(), e.getPrenom(),
                    parClasse ? e.getClasseId() : null, e.isTiersTemps()));
        }
        if (candidats) {
            classesSalle.add(new ClasseSalle(null, "Candidats", null));
        }

        long poids = 0;
        List<QuestionSalle> questionsSalle = new ArrayList<>();
        for (Question q : qs) {
            String media = null;
            if (q.getMediaChemin() != null) {
                byte[] contenu = lire(q.getMediaChemin());
                poids += contenu.length;
                if (poids > MEDIAS_MAX) {
                    throw new BusinessException("Les medias de l'examen depassent 40 Mo : allegez les videos ou les PDF "
                            + "avant de preparer le kit de salle");
                }
                media = Base64.getEncoder().encodeToString(contenu);
            }
            questionsSalle.add(new QuestionSalle(q.getId(), q.getOrdre(), q.getType(), q.getEnonce(), q.getPoints(),
                    q.getDureeSecondes(), q.getDonnees(), q.getExplication(), q.getMediaNom(), media));
        }
        ExamenSalle ex = new ExamenSalle(x.getId(), x.getTitre(), x.getConsignes(), x.getType(), x.getDebut(), x.getFin(),
                x.getDureeMinutes(), x.getNoteSur(), x.getCoefficient(), x.getCodeAcces(), x.isMelangerQuestions(),
                x.isMelangerReponses(), x.isRetourArriere(), x.isPleinEcran(), x.isBloquerCopier(), x.isFiligrane(),
                x.getReactionSortie(), x.getSortiesTolerees(), x.isCamera(), x.getCameraIntervalleSecondes(),
                x.getTiersTempsPourcent(), x.isEntreeQr(), x.isAnonymat(), x.getCodeDepart(), x.getSelHorsLigne(),
                x.getCleHorsLigne(), x.getCodesProlongation());
        if (x.getJetonSalle() == null) {
            x.setJetonSalle(ChiffrementHorsLigne.b64(ChiffrementHorsLigne.aleatoire(32)));
            x = examens.save(x);
        }
        return new PaquetSalle(VERSION, Instant.now(), origineUrl, x.getJetonSalle(),
                new EtablissementSalle(et.getCodePublic(), et.getNom(), et.getLogoBase64()),
                new MatiereSalle(m.getNom(), m.getCode(), m.getCoefficient()), ex, classesSalle, elevesSalle, questionsSalle);
    }

    // ================================================================ reception

    /** Envoi du kit par internet : authentifie par le jeton de salle. */
    public List<HorsLigneService.ResultatImport> recevoir(Long examenId, String jeton, EnvoiSalle envoi) {
        Examen x = examens.findById(examenId).orElseThrow(() -> new ResourceNotFoundException("Examen introuvable"));
        if (!jetonValide(x, jeton)) {
            throw new org.springframework.security.access.AccessDeniedException("Jeton de salle invalide");
        }
        if (!examenId.equals(envoi.examenId())) {
            throw new BusinessException("Envoi d'un autre examen");
        }
        return recevoir(x, envoi.copies());
    }

    /** Fichier de copies du kit, importe par un surveillant (le kit n'a jamais retrouve internet). */
    List<HorsLigneService.ResultatImport> recevoirFichier(Examen x, EnvoiSalle envoi) {
        if (!x.getId().equals(envoi.examenId())) {
            throw new BusinessException("ces copies sont celles d'un autre examen");
        }
        if (!jetonValide(x, envoi.jeton())) {
            throw new BusinessException("ce fichier ne vient pas d'un kit de salle prepare pour cet examen");
        }
        return recevoir(x, envoi.copies());
    }

    private List<HorsLigneService.ResultatImport> recevoir(Examen x, List<CopieSalle> liste) {
        Map<Long, Question> parId = new HashMap<>();
        questions.findByExamenIdOrderByOrdreAsc(x.getId()).forEach(q -> parId.put(q.getId(), q));
        List<HorsLigneService.ResultatImport> resultats = new ArrayList<>();
        for (CopieSalle cs : liste) {
            try {
                resultats.add(recevoir(x, parId, cs));
            } catch (IllegalArgumentException ex) {
                resultats.add(new HorsLigneService.ResultatImport(cs.matricule(), false, null, "fichier remis illisible"));
            } catch (BusinessException ex) {
                resultats.add(new HorsLigneService.ResultatImport(cs.matricule(), false, null, ex.getMessage()));
            }
        }
        return resultats;
    }

    private HorsLigneService.ResultatImport recevoir(Examen x, Map<Long, Question> parId, CopieSalle cs) {
        Eleve e = eleves.findById(cs.eleveId()).filter(v -> v.getMatricule().equalsIgnoreCase(cs.matricule()))
                .orElseThrow(() -> new BusinessException("eleve inconnu"));
        boolean parClasse = e.getClasseId() != null && x.getClasses().contains(e.getClasseId());
        if (!parClasse && !inscriptions.existsByExamenIdAndEleveIdAndStatut(x.getId(), e.getId(), StatutInscription.PAYEE)) {
            throw new BusinessException("cet eleve n'est pas attendu a cet examen");
        }
        if (x.isNotesPubliees()) {
            throw new BusinessException("les notes de l'examen sont publiees : la copie n'est plus acceptee");
        }
        // Fichiers controles avant toute ecriture : une copie refusee reste intacte.
        Map<Long, byte[]> fichiers = new HashMap<>();
        for (ReponseSalle r : Objects.requireNonNullElse(cs.reponses(), List.<ReponseSalle>of())) {
            if (r.fichier() != null && r.fichierNom() != null) {
                byte[] contenu = Base64.getDecoder().decode(r.fichier());
                String nom = java.nio.file.Path.of(r.fichierNom()).getFileName().toString();
                if (contenu.length == 0 || contenu.length > FICHIER_MAX) {
                    throw new BusinessException("fichier remis vide ou trop lourd (25 Mo au plus)");
                }
                if (!MediaExamen.EXTENSIONS_REMISE.contains(MediaExamen.extension(nom))) {
                    throw new BusinessException("type de fichier remis non accepte : " + nom);
                }
                fichiers.put(r.questionId(), contenu);
            }
        }
        Copie c = copies.findByExamenIdAndEleveId(x.getId(), e.getId()).orElse(null);
        if (c != null && !c.isDepuisSalle()) {
            throw new BusinessException("l'eleve a commence cet examen en ligne : sa copie en ligne est gardee");
        }
        if (c != null && !corrections.findByCopieIdOrderByTourAsc(c.getId()).isEmpty()) {
            return new HorsLigneService.ResultatImport(cs.matricule(), true, e.nomComplet(),
                    "copie deja en correction : non modifiee");
        }
        if (c == null) {
            List<Long> ordre = cs.ordreQuestions().stream().filter(parId::containsKey).toList();
            if (ordre.isEmpty()) {
                throw new BusinessException("copie sans question de cet examen");
            }
            String ordreChoix = cs.ordreChoix() == null || !cs.ordreChoix().isObject() ? "{}" : cs.ordreChoix().toString();
            c = ouverturesCopie.nouvelleCopie(x, e, cs.commenceeLe(), new String[]{ContenuQuestion.ecrire(ordre), ordreChoix});
            c.setDepuisSalle(true);
            c = copies.saveAndFlush(c);
            incidentsCopie.noter(c, "salle-reception", "DEPUIS_SALLE", Instant.now(), "Copie passee sur le kit de salle");
        }
        c.setFinPrevue(cs.finPrevue());
        c.setSorties(Math.max(0, cs.sorties()));
        c.setMinutesAjoutees(Math.max(0, cs.minutesAjoutees()));
        c.setEntreeSalleLe(cs.entreeSalleLe());

        // Reponses : celles du kit remplacent celles du serveur (le kit fait foi).
        Set<Long> permises = new HashSet<>(ContenuQuestion.listeDe(ContenuQuestion.lire(c.getOrdreQuestions()))
                .stream().map(Long::valueOf).toList());
        Map<Long, Reponse> existantes = new HashMap<>();
        reponses.findByCopieId(c.getId()).forEach(r -> existantes.put(r.getQuestionId(), r));
        int retenues = 0;
        for (ReponseSalle r : Objects.requireNonNullElse(cs.reponses(), List.<ReponseSalle>of())) {
            if (!permises.contains(r.questionId())) {
                continue;
            }
            Reponse rep = existantes.get(r.questionId());
            if (rep == null) {
                rep = new Reponse();
                rep.setCopieId(c.getId());
                rep.setQuestionId(r.questionId());
            }
            rep.setValeur(r.valeur() == null || r.valeur().isNull() ? null : r.valeur().toString());
            rep.setReponduLe(r.reponduLe());
            byte[] contenu = fichiers.get(r.questionId());
            if (contenu != null) {
                String ancien = rep.getFichierChemin();
                rep.setFichierChemin(stockage.enregistrer(contenu, r.fichierNom(), "examens-copies/" + c.getId(),
                        MediaExamen.EXTENSIONS_REMISE));
                rep.setFichierNom(java.nio.file.Path.of(r.fichierNom()).getFileName().toString());
                stockage.supprimer(ancien);
            }
            reponses.save(rep);
            retenues++;
        }

        for (IncidentSalle i : Objects.requireNonNullElse(cs.incidents(), List.<IncidentSalle>of())) {
            incidentsCopie.noter(c, cleIncident(i.cle()), i.type().trim().toUpperCase(java.util.Locale.ROOT), i.survenuLe(),
                    i.detail());
        }

        if (cs.statut() == StatutCopie.REMISE) {
            Instant remise = cs.remiseLe() == null ? Instant.now() : cs.remiseLe();
            if (c.getStatut() != StatutCopie.REMISE || !remise.equals(c.getRemiseLe())) {
                remises.remettre(c, x, cs.remiseAuto(), cs.motifRemise());
                c.setRemiseLe(remise);
            }
        } else {
            c.setStatut(cs.statut());
            c.setRemiseLe(null);
            c.setNote(null);
            c.setPointsAuto(null);
            c.setEtatCorrection(null);
            c.setACorriger(false);
        }
        // L'heure du kit fait foi : arriver tard au serveur n'est pas une remise tardive.
        c.setRemiseTardive(cs.remiseTardive());
        copies.save(c);
        return new HorsLigneService.ResultatImport(cs.matricule(), true, e.nomComplet() + " (" + e.getMatricule() + ")",
                retenues + " reponse(s), " + (cs.statut() == StatutCopie.REMISE ? "copie remise" : "copie en cours"));
    }

    /**
     * Fichiers deposes par un surveillant : copie d'un appareil sans internet (une par fichier) ou
     * fichier de copies d'un kit de salle (toutes les copies de la salle).
     */
    public List<HorsLigneService.ResultatImport> importerFichiers(Long examenId, List<org.springframework.web.multipart.MultipartFile> fichiers,
                                                                 PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen x = horsLigne.examenSurveille(examenId, pe, utilisateurId);
        List<HorsLigneService.ResultatImport> resultats = new ArrayList<>();
        for (org.springframework.web.multipart.MultipartFile f : fichiers) {
            String nom = f.getOriginalFilename() == null ? "fichier" : f.getOriginalFilename();
            JsonNode racine;
            try {
                racine = JSON.readTree(f.getBytes());
            } catch (IOException ex) {
                racine = null;
            }
            if (racine == null || !racine.has("copies")) {
                resultats.addAll(horsLigne.importer(examenId, List.of(f), pe, utilisateurId));
                continue;
            }
            try {
                EnvoiSalle envoi = JSON.treeToValue(racine, EnvoiSalle.class);
                resultats.addAll(recevoirFichier(x, envoi).stream()
                        .map(r -> new HorsLigneService.ResultatImport(nom + " : " + r.fichier(), r.accepte(), r.eleve(), r.message()))
                        .toList());
            } catch (IOException | IllegalArgumentException ex) {
                resultats.add(new HorsLigneService.ResultatImport(nom, false, null, "fichier du kit de salle illisible"));
            } catch (BusinessException ex) {
                resultats.add(new HorsLigneService.ResultatImport(nom, false, null, ex.getMessage()));
            }
        }
        return resultats;
    }

    // ================================================================ outils

    /** Jeton du kit : tire au hasard au premier paquet, sans lien avec ce que recoivent les eleves. */
    private static boolean jetonValide(Examen x, String jeton) {
        return x.getJetonSalle() != null && jeton != null
                && MessageDigest.isEqual(x.getJetonSalle().getBytes(StandardCharsets.UTF_8), jeton.getBytes(StandardCharsets.UTF_8));
    }

    /** Cle d'incident du kit, prefixee et tenue dans les 40 caracteres de la colonne. */
    private static String cleIncident(String cle) {
        String c = "s-" + cle;
        return c.length() <= 40 ? c : "s-" + SecuritePresence.sha256(cle).substring(0, 38);
    }

    private static String origine(String origine) {
        try {
            URI u = URI.create(origine == null ? "" : origine.trim());
            if (!("https".equals(u.getScheme()) || "http".equals(u.getScheme())) || u.getHost() == null) {
                throw new IllegalArgumentException();
            }
            return u.getScheme() + "://" + u.getAuthority();
        } catch (IllegalArgumentException ex) {
            throw new BusinessException("Adresse du serveur invalide");
        }
    }

    private byte[] lire(String chemin) {
        try (InputStream in = stockage.charger(chemin).getInputStream()) {
            return in.readAllBytes();
        } catch (IOException ex) {
            throw new BusinessException("Un media de l'examen est illisible : remplacez-le avant de preparer le kit");
        }
    }
}
