package tg.parcauto.api.examen.correction;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.epreuve.ContenuQuestion;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenService;
import tg.parcauto.api.examen.epreuve.Question;
import tg.parcauto.api.examen.epreuve.QuestionRepository;
import tg.parcauto.api.examen.epreuve.RenduReponse;
import tg.parcauto.api.examen.epreuve.TypeExamen;
import tg.parcauto.api.examen.epreuve.TypeQuestion;
import tg.parcauto.api.examen.passation.Copie;
import tg.parcauto.api.examen.passation.CopieRepository;
import tg.parcauto.api.examen.passation.EtatCorrection;
import tg.parcauto.api.examen.passation.Reponse;
import tg.parcauto.api.examen.passation.ReponseRepository;
import tg.parcauto.api.examen.passation.StatutCopie;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.structure.Classe;
import tg.parcauto.api.examen.structure.StructureService;
import tg.parcauto.api.parc.document.StockageFichierService;
import tg.parcauto.api.security.Utilisateur;
import tg.parcauto.api.security.UtilisateurRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Correction a la main des copies remises, puis publication des notes.
 * <ul>
 *   <li>Correction simple : un correcteur (tour 1) note chaque question ; la
 *       note tombe quand il termine.</li>
 *   <li>Double correction : deux correcteurs differents (tours 1 et 2), sans voir
 *       les points l'un de l'autre. Si leurs notes s'ecartent de plus que
 *       l'ecart permis, la copie part en arbitrage (tour 3, prof ou
 *       administrateur) ; sinon chaque question recoit la moyenne des deux.</li>
 *   <li>Anonymat : jusqu'a la publication, les ecrans de correction ne montrent
 *       que le numero tire au hasard pour la copie.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CorrectionService {

    private final org.springframework.transaction.PlatformTransactionManager transactions;

    private static final JsonNodeFactory F = JsonNodeFactory.instance;
    private static final Set<EtatCorrection> EN_ATTENTE =
            Set.of(EtatCorrection.A_CORRIGER, EtatCorrection.SECOND_TOUR, EtatCorrection.ARBITRAGE);

    private final CopieRepository copies;
    private final ReponseRepository reponses;
    private final QuestionRepository questions;
    private final CorrectionRepository corrections;
    private final EleveRepository eleves;
    private final ExamenService examens;
    private final StructureService structure;
    private final PerimetreExamen perimetre;
    private final UtilisateurRepository utilisateurs;
    private final StockageFichierService stockage;
    private final tg.parcauto.api.examen.certificat.CertificatService certificats;
    private final tg.parcauto.api.common.notification.NotificationService notifications;
    private final tg.parcauto.api.examen.ia.AssistantCorrection assistant;

    @org.springframework.beans.factory.annotation.Value("${parcauto.notifications.url-application:http://localhost:4300}")
    private String urlApplication;

    // ================================================================ vues et requetes

    public record TourVue(int tour, String correcteur, boolean moi, boolean terminee, BigDecimal total) {
    }

    public record LigneCopie(Long copieId, String libelle, String classe, EtatCorrection etat, BigDecimal note,
                             BigDecimal pointsAuto, boolean remiseTardive, boolean remiseAuto, List<TourVue> tours,
                             /** Tour que l'utilisateur prendrait en ouvrant la copie ; nul s'il ne peut que la lire. */
                             Integer monTour) {
    }

    public record ListeCorrection(Long examenId, String titre, TypeExamen type, BigDecimal noteSur,
                                  BigDecimal totalPoints, boolean anonyme, boolean doubleCorrection,
                                  BigDecimal ecartArbitrage, boolean notesPubliees, Instant notesPublieesLe,
                                  boolean corrigeVisible, boolean arbitre, boolean fenetreOuverte, long enCours,
                                  long aCorriger, long secondTour, long arbitrage, long corrigees,
                                  List<LigneCopie> copies) {
    }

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

    public record PointsSaisis(BigDecimal points, @Size(max = 5000) String commentaire) {
    }

    public record Saisie(@NotNull Integer tour, @NotNull Map<Long, @Valid PointsSaisis> points, boolean terminer) {
    }

    /** Publication des notes ; prevenir = message WhatsApp a l'eleve et a son parent. */
    public record Publication(boolean corrigeVisible, boolean prevenir) {
    }

    /** Tour attribue a l'utilisateur sur une copie, ou la raison pour laquelle il ne peut que la lire. */
    private record Choix(int tour, String lectureSeule) {
    }

    // ================================================================ liste des copies

    @Transactional(readOnly = true)
    public ListeCorrection liste(Long examenId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen x = corrigeable(examenId, pe, utilisateurId);
        boolean arbitre = perimetre.arbitre(pe, x, utilisateurId);
        boolean anonyme = anonyme(x);
        List<Copie> toutes = copies.findByExamenId(examenId);
        List<Copie> remises = rangees(x, toutes.stream().filter(c -> c.getStatut() == StatutCopie.REMISE).toList());
        Map<Long, Eleve> parEleve = eleves(remises);
        Map<Long, Classe> classes = classes(parEleve.values());
        Map<Long, List<Correction>> parCopie = remises.isEmpty() ? Map.of()
                : corrections.findByCopieIdIn(remises.stream().map(Copie::getId).toList()).stream()
                .collect(Collectors.groupingBy(Correction::getCopieId));
        Map<Long, String> noms = noms(parCopie.values().stream().flatMap(List::stream).map(Correction::getCorrecteurId).toList());
        List<LigneCopie> lignes = new ArrayList<>();
        for (Copie c : remises) {
            List<Correction> cs = parCopie.getOrDefault(c.getId(), List.of());
            Eleve e = parEleve.get(c.getEleveId());
            Choix choix = choisir(x, c, cs, utilisateurId, arbitre);
            List<TourVue> tours = cs.stream().sorted(Comparator.comparingInt(Correction::getTour))
                    .map(k -> new TourVue(k.getTour(), noms.get(k.getCorrecteurId()), k.getCorrecteurId().equals(utilisateurId),
                            k.isTerminee(),
                            // En double correction, chacun ignore la note de l'autre ; l'arbitre voit tout.
                            arbitre || !x.isDoubleCorrection() || k.getCorrecteurId().equals(utilisateurId) ? k.getTotal() : null))
                    .toList();
            lignes.add(new LigneCopie(c.getId(), libelle(c, e, anonyme), anonyme ? null : nomClasse(e, classes),
                    c.getEtatCorrection(), c.getNote(), c.getPointsAuto(), c.isRemiseTardive(), c.isRemiseAuto(), tours,
                    choix.lectureSeule() == null && !x.isNotesPubliees() ? choix.tour() : null));
        }
        Instant maintenant = Instant.now();
        String phase = ExamenService.phase(x, maintenant);
        return new ListeCorrection(x.getId(), x.getTitre(), x.getType(), x.getNoteSur(), totalPoints(x.getId()), anonyme,
                x.isDoubleCorrection(), x.getEcartArbitrage(), x.isNotesPubliees(), x.getNotesPublieesLe(),
                x.isCorrigeVisible(), arbitre, phase.equals("OUVERT") || phase.equals("A_VENIR"),
                toutes.stream().filter(c -> c.getStatut() != StatutCopie.REMISE).count(),
                compter(remises, EtatCorrection.A_CORRIGER), compter(remises, EtatCorrection.SECOND_TOUR),
                compter(remises, EtatCorrection.ARBITRAGE), compter(remises, EtatCorrection.CORRIGEE), lignes);
    }

    // ================================================================ fiche de correction

    @Transactional(readOnly = true)
    public FicheCorrection ouvrir(Long copieId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Copie c = copieRemise(copieId);
        Examen x = corrigeable(c.getExamenId(), pe, utilisateurId);
        boolean arbitre = perimetre.arbitre(pe, x, utilisateurId);
        List<Correction> cs = corrections.findByCopieIdOrderByTourAsc(c.getId());
        Choix choix = choisir(x, c, cs, utilisateurId, arbitre);
        String lecture = x.isNotesPubliees() ? "Les notes sont publiees : retirez la publication pour corriger"
                : choix.lectureSeule();
        Correction mienne = tour(cs, choix.tour());
        JsonNode saisis = mienne == null ? F.objectNode() : ContenuQuestion.lire(mienne.getPoints());
        Map<Long, String> noms = noms(cs.stream().map(Correction::getCorrecteurId).toList());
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
        boolean anonyme = anonyme(x);
        Eleve e = eleves.findById(c.getEleveId()).orElse(null);
        List<Long> ordre = rangees(x, copies.findByExamenId(x.getId()).stream()
                .filter(k -> k.getStatut() == StatutCopie.REMISE).toList()).stream().map(Copie::getId).toList();
        int i = ordre.indexOf(c.getId());
        return new FicheCorrection(c.getId(), x.getId(), x.getTitre(), libelle(c, e, anonyme),
                anonyme || e == null ? null : nomClasse(e, classes(List.of(e))), c.getEtatCorrection(), choix.tour(),
                x.isDoubleCorrection(), mienne != null && mienne.isTerminee(), lecture != null, lecture,
                x.getNoteSur(), totalPoints(x.getId()),
                // La note finale reste cachee au correcteur d'une double correction tant que tout n'est pas tranche.
                arbitre || !x.isDoubleCorrection() ? c.getNote() : null,
                c.isRemiseTardive(), c.getMotifRemise(), lignes,
                i > 0 ? ordre.get(i - 1) : null, i >= 0 && i < ordre.size() - 1 ? ordre.get(i + 1) : null);
    }

    /** Points proposes avant toute saisie : correction automatique, ou moyenne des deux tours pour l'arbitre. */
    private static BigDecimal prerempli(Question q, Reponse r, int tour, List<Correction> cs) {
        if (tour == 3) {
            Correction t1 = tour(cs, 1);
            Correction t2 = tour(cs, 2);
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

    // ================================================================ enregistrement

    public FicheCorrection enregistrer(Long copieId, Saisie s, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Copie c = copieRemise(copieId);
        Examen x = corrigeable(c.getExamenId(), pe, utilisateurId);
        if (x.isNotesPubliees()) {
            throw new BusinessException("Les notes sont publiees : retirez la publication pour corriger");
        }
        boolean arbitre = perimetre.arbitre(pe, x, utilisateurId);
        List<Correction> cs = corrections.findByCopieIdOrderByTourAsc(c.getId());
        Choix choix = choisir(x, c, cs, utilisateurId, arbitre);
        if (choix.lectureSeule() != null) {
            throw new BusinessException(choix.lectureSeule());
        }
        if (s.tour() != choix.tour()) {
            throw new BusinessException("Cette copie vient de changer : rechargez-la");
        }
        List<Question> qs = questions.findByExamenIdOrderByOrdreAsc(x.getId());
        Map<Long, Reponse> parQuestion = reponses.findByCopieId(c.getId()).stream()
                .collect(Collectors.toMap(Reponse::getQuestionId, Function.identity()));
        ObjectNode stock = F.objectNode();
        BigDecimal total = BigDecimal.ZERO;
        int numero = 0;
        for (Question q : qs) {
            numero++;
            PointsSaisis p = s.points().get(q.getId());
            Reponse r = parQuestion.get(q.getId());
            BigDecimal pts;
            if (!repondu(r)) {
                pts = BigDecimal.ZERO;
            } else if (p == null || p.points() == null) {
                pts = q.getType().isAutomatique() && r.getPoints() != null ? r.getPoints() : null;
            } else {
                pts = p.points().setScale(2, RoundingMode.HALF_UP);
                if (pts.signum() < 0 || pts.compareTo(q.getPoints()) > 0) {
                    throw new BusinessException("Question " + numero + " : de 0 a " + q.getPoints().stripTrailingZeros()
                            .toPlainString() + " points");
                }
            }
            if (s.terminer() && pts == null) {
                throw new BusinessException("Notez la question " + numero + " avant de terminer");
            }
            ObjectNode n = F.objectNode();
            if (pts != null) {
                n.put("points", pts);
                total = total.add(pts);
            }
            String commentaire = p == null || p.commentaire() == null || p.commentaire().isBlank() ? null : p.commentaire().trim();
            if (commentaire != null) {
                n.put("commentaire", commentaire);
            }
            stock.set(String.valueOf(q.getId()), n);
        }
        Correction k = tour(cs, choix.tour());
        if (k == null) {
            k = new Correction();
            k.setCopieId(c.getId());
            k.setTour(choix.tour());
        }
        k.setCorrecteurId(utilisateurId);
        k.setPoints(ContenuQuestion.ecrire(stock));
        k.setTotal(total);
        k.setTerminee(s.terminer());
        k.setTermineeLe(s.terminer() ? Instant.now() : null);
        corrections.saveAndFlush(k);
        recalculer(c, x, qs, parQuestion);
        return ouvrir(copieId, pe, utilisateurId);
    }

    /** Etat de la copie et note finale d'apres ses corrections. */
    private void recalculer(Copie c, Examen x, List<Question> qs, Map<Long, Reponse> parQuestion) {
        List<Correction> cs = corrections.findByCopieIdOrderByTourAsc(c.getId());
        Correction t1 = tour(cs, 1);
        Correction t2 = tour(cs, 2);
        Correction t3 = tour(cs, 3);
        if (t3 != null && t3.isTerminee()) {
            appliquer(c, x, qs, parQuestion, t3, null);
            return;
        }
        if (!x.isDoubleCorrection()) {
            if (t1 != null && t1.isTerminee()) {
                appliquer(c, x, qs, parQuestion, t1, null);
            } else if (t1 != null) {
                enAttente(c, EtatCorrection.A_CORRIGER);
            }
            return;
        }
        boolean fini1 = t1 != null && t1.isTerminee();
        boolean fini2 = t2 != null && t2.isTerminee();
        if (fini1 && fini2) {
            BigDecimal total = totalPoints(x.getId());
            BigDecimal ecart = total.signum() == 0 ? BigDecimal.ZERO
                    : t1.getTotal().subtract(t2.getTotal()).abs().multiply(x.getNoteSur()).divide(total, 2, RoundingMode.HALF_UP);
            if (ecart.compareTo(x.getEcartArbitrage()) > 0) {
                enAttente(c, EtatCorrection.ARBITRAGE);
            } else {
                appliquer(c, x, qs, parQuestion, t1, t2);
            }
        } else if (fini1 || fini2) {
            enAttente(c, EtatCorrection.SECOND_TOUR);
        } else if (t1 != null || t2 != null) {
            enAttente(c, EtatCorrection.A_CORRIGER);
        }
    }

    private static void enAttente(Copie c, EtatCorrection etat) {
        c.setEtatCorrection(etat);
        c.setACorriger(true);
        c.setNote(null);
    }

    /** Reporte sur les reponses les points retenus (une correction, ou la moyenne de deux) et calcule la note. */
    private void appliquer(Copie c, Examen x, List<Question> qs, Map<Long, Reponse> parQuestion, Correction a, Correction b) {
        JsonNode pa = ContenuQuestion.lire(a.getPoints());
        JsonNode pb = b == null ? null : ContenuQuestion.lire(b.getPoints());
        BigDecimal obtenus = BigDecimal.ZERO;
        BigDecimal total = BigDecimal.ZERO;
        for (Question q : qs) {
            total = total.add(q.getPoints());
            Reponse r = parQuestion.get(q.getId());
            String cle = String.valueOf(q.getId());
            BigDecimal pts = Objects.requireNonNullElse(valeur(pa.path(cle)), BigDecimal.ZERO);
            String commentaire = pa.path(cle).path("commentaire").asText(null);
            if (pb != null) {
                BigDecimal p2 = Objects.requireNonNullElse(valeur(pb.path(cle)), BigDecimal.ZERO);
                pts = pts.add(p2).divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
                String c2 = pb.path(cle).path("commentaire").asText(null);
                commentaire = Stream.of(commentaire, c2).filter(Objects::nonNull).collect(Collectors.joining(" / "));
                commentaire = commentaire.isEmpty() ? null : commentaire;
            }
            if (r != null) {
                r.setPoints(pts);
                r.setCorrigee(true);
                r.setCommentaire(commentaire);
            }
            obtenus = obtenus.add(pts);
        }
        c.setEtatCorrection(EtatCorrection.CORRIGEE);
        c.setACorriger(false);
        c.setNote(total.signum() == 0 ? null : obtenus.multiply(x.getNoteSur()).divide(total, 2, RoundingMode.HALF_UP));
    }

    // ================================================================ publication des notes

    public ListeCorrection publier(Long examenId, Publication p, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen x = examens.examen(examenId);
        exigerArbitre(pe, x, utilisateurId);
        if (!x.isNotesPubliees()) {
            String phase = ExamenService.phase(x, Instant.now());
            if (phase.equals("OUVERT") || phase.equals("A_VENIR") || phase.equals("BROUILLON")) {
                throw new BusinessException("L'examen est encore ouvert : cloturez-le ou attendez la fin de la fenetre");
            }
            List<Copie> toutes = copies.findByExamenId(examenId);
            long enCours = toutes.stream().filter(c -> c.getStatut() != StatutCopie.REMISE).count();
            if (enCours > 0) {
                throw new BusinessException(enCours + " copie(s) pas encore remise(s) : remettez-les depuis le suivi");
            }
            long restantes = toutes.stream().filter(c -> c.getEtatCorrection() != EtatCorrection.CORRIGEE).count();
            if (restantes > 0) {
                throw new BusinessException(restantes + " copie(s) a corriger ou a arbitrer avant de publier");
            }
            x.setNotesPubliees(true);
            x.setNotesPublieesLe(Instant.now());
            if (p != null && p.prevenir()) {
                prevenir(x, toutes);
            }
        }
        x.setCorrigeVisible(p != null && p.corrigeVisible());
        certificats.delivrer(x);
        return liste(examenId, pe, utilisateurId);
    }

    public ListeCorrection retirerPublication(Long examenId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen x = examens.examen(examenId);
        exigerArbitre(pe, x, utilisateurId);
        x.setNotesPubliees(false);
        x.setNotesPublieesLe(null);
        certificats.revoquer(examenId);
        return liste(examenId, pe, utilisateurId);
    }

    /** Message WhatsApp a chaque eleve et a son parent : la note est publiee (envoye apres validation). */
    private void prevenir(Examen x, List<Copie> toutes) {
        String etab = structure.etablissement(x.getEtablissementId()).getNom();
        String matiere = structure.matiere(x.getMatiereId()).getNom();
        Map<Long, Eleve> parId = eleves.findAllById(toutes.stream().map(Copie::getEleveId).toList()).stream()
                .collect(Collectors.toMap(Eleve::getId, Function.identity()));
        String lien = urlApplication.replaceAll("/+$", "") + "/eleve";
        for (Copie c : toutes) {
            Eleve e = parId.get(c.getEleveId());
            if (e == null || c.getNote() == null) {
                continue;
            }
            String texte = etab + " : la note de " + e.nomComplet() + " pour « " + x.getTitre() + " » (" + matiere
                    + ") est publiee : " + c.getNote().stripTrailingZeros().toPlainString().replace('.', ',') + " / "
                    + x.getNoteSur().stripTrailingZeros().toPlainString() + ". Copie corrigee dans l'espace eleve : " + lien;
            java.util.Set<String> numeros = new java.util.LinkedHashSet<>();
            if (e.getTelephone() != null) {
                numeros.add(e.getTelephone().replaceAll("[^0-9+]", ""));
            }
            if (e.getTelephoneParent() != null) {
                numeros.add(e.getTelephoneParent().replaceAll("[^0-9+]", ""));
            }
            numeros.forEach(n -> notifications.whatsapp(x.getEntrepriseId(), n, texte, "EXAMEN_NOTE"));
        }
    }

    // ================================================================ aide de l'IA

    /**
     * Suggestion de points et de commentaire pour une reponse redigee. Rien n'est
     * enregistre : le correcteur reprend ou non la suggestion. Seuls l'enonce, le
     * bareme, le corrige et la reponse partent vers l'IA (jamais le nom de l'eleve).
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    public tg.parcauto.api.examen.ia.AssistantCorrection.Suggestion suggestion(Long copieId, Long questionId,
                                                                              PerimetreExamen.Perimetre pe, Long utilisateurId) {
        // Lecture dans une transaction courte : l'appel a l'IA (jusqu'a 3 minutes) ne garde aucune connexion.
        org.springframework.transaction.support.TransactionTemplate lecture =
                new org.springframework.transaction.support.TransactionTemplate(transactions);
        lecture.setReadOnly(true);
        DemandeIa d = lecture.execute(statut -> {
            Copie c = copieRemise(copieId);
            corrigeable(c.getExamenId(), pe, utilisateurId);
            if (!ContenuQuestion.listeDe(ContenuQuestion.lire(c.getOrdreQuestions())).contains(String.valueOf(questionId))) {
                throw new ResourceNotFoundException("Question introuvable");
            }
            Question q = questions.findById(questionId).orElseThrow(() -> new ResourceNotFoundException("Question introuvable"));
            if (q.getType().isAutomatique() || q.getType() == TypeQuestion.FICHIER) {
                throw new BusinessException("L'aide de l'IA porte sur les reponses redigees");
            }
            Reponse r = reponses.findByCopieIdAndQuestionId(copieId, questionId).orElse(null);
            String texte = r == null ? null : RenduReponse.eleve(q.getType(), ContenuQuestion.lire(q.getDonnees()),
                    r.getValeur() == null ? null : ContenuQuestion.lire(r.getValeur()), null);
            if (texte == null || texte.isBlank()) {
                throw new BusinessException("L'eleve n'a pas repondu a cette question");
            }
            Examen x = examens.examen(c.getExamenId());
            return new DemandeIa(structure.matiere(x.getMatiereId()).getNom(), q.getEnonce(), q.getPoints(),
                    RenduReponse.attendue(q.getType(), ContenuQuestion.lire(q.getDonnees())), q.getExplication(), texte);
        });
        return assistant.suggerer(d.matiere(), d.enonce(), d.points(), d.attendue(), d.explication(), d.reponse());
    }

    /** Ce qui part vers l'IA, lu en base avant l'appel. */
    private record DemandeIa(String matiere, String enonce, BigDecimal points, String attendue, String explication,
                             String reponse) {
    }

    public boolean iaActive() {
        return assistant.active();
    }

    // ================================================================ fichier remis

    public record Fichier(Resource contenu, String nom) {
    }

    @Transactional(readOnly = true)
    public Fichier fichier(Long copieId, Long questionId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Copie c = copieRemise(copieId);
        corrigeable(c.getExamenId(), pe, utilisateurId);
        Reponse r = reponses.findByCopieIdAndQuestionId(c.getId(), questionId)
                .filter(x -> x.getFichierChemin() != null)
                .orElseThrow(() -> new ResourceNotFoundException("Aucun fichier remis pour cette question"));
        return new Fichier(stockage.charger(r.getFichierChemin()), r.getFichierNom());
    }

    // ================================================================ regles

    /**
     * Tour de l'utilisateur sur la copie. En double correction, les tours 1 et 2
     * vont a deux personnes differentes ; l'arbitre prend le tour 3 des que les
     * deux sont termines (ou pour reprendre une copie deja corrigee).
     */
    private static Choix choisir(Examen x, Copie c, List<Correction> cs, Long utilisateurId, boolean arbitre) {
        Correction t1 = tour(cs, 1);
        Correction t2 = tour(cs, 2);
        if (!x.isDoubleCorrection()) {
            if (t1 != null && t1.isTerminee() && !t1.getCorrecteurId().equals(utilisateurId) && !arbitre) {
                return new Choix(1, "Copie deja corrigee par un autre correcteur");
            }
            return new Choix(1, null);
        }
        EtatCorrection etat = c.getEtatCorrection();
        if (etat == EtatCorrection.ARBITRAGE || etat == EtatCorrection.CORRIGEE) {
            if (arbitre) {
                return new Choix(3, null);
            }
            if (etat == EtatCorrection.ARBITRAGE) {
                return new Choix(mienne(t1, t2, utilisateurId), "Copie en arbitrage : le prof ou l'administrateur tranche");
            }
            return new Choix(mienne(t1, t2, utilisateurId), "Copie deja corrigee");
        }
        if (t1 != null && t1.getCorrecteurId().equals(utilisateurId)) {
            return new Choix(1, null);
        }
        if (t2 != null && t2.getCorrecteurId().equals(utilisateurId)) {
            return new Choix(2, null);
        }
        if (t1 == null) {
            return new Choix(1, null);
        }
        if (t2 == null) {
            return new Choix(2, null);
        }
        return new Choix(arbitre ? 3 : 1, "Cette copie a deja ses deux correcteurs");
    }

    private static int mienne(Correction t1, Correction t2, Long utilisateurId) {
        if (t2 != null && t2.getCorrecteurId().equals(utilisateurId)) {
            return 2;
        }
        return 1;
    }

    private Examen corrigeable(Long examenId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen x = examens.examen(examenId);
        if (!perimetre.peutCorriger(pe, x, utilisateurId)) {
            throw new AccessDeniedException("Vous ne corrigez pas cet examen");
        }
        return x;
    }

    private void exigerArbitre(PerimetreExamen.Perimetre pe, Examen x, Long utilisateurId) {
        if (!perimetre.arbitre(pe, x, utilisateurId)) {
            throw new AccessDeniedException("Reserve au prof de l'examen et a l'administrateur");
        }
    }

    private Copie copieRemise(Long copieId) {
        Copie c = copies.findById(copieId).orElseThrow(() -> ResourceNotFoundException.of("Copie", copieId));
        if (c.getStatut() != StatutCopie.REMISE || c.getEtatCorrection() == null) {
            throw new BusinessException("Cette copie n'est pas encore remise");
        }
        return c;
    }

    /** Anonymat en vigueur : demande par l'examen, et notes pas encore publiees. */
    public static boolean anonyme(Examen x) {
        return x.isAnonymat() && !x.isNotesPubliees();
    }

    // ================================================================ outils

    private List<Copie> rangees(Examen x, List<Copie> liste) {
        if (anonyme(x)) {
            return liste.stream().sorted(Comparator.comparing(Copie::getNumeroAnonyme)).toList();
        }
        Map<Long, Eleve> parEleve = eleves(liste);
        return liste.stream().sorted(Comparator.comparing(c -> {
            Eleve e = parEleve.get(c.getEleveId());
            return e == null ? "" : e.nomComplet().toLowerCase();
        })).toList();
    }

    private Map<Long, Eleve> eleves(List<Copie> liste) {
        return eleves.findAllById(liste.stream().map(Copie::getEleveId).distinct().toList()).stream()
                .collect(Collectors.toMap(Eleve::getId, Function.identity()));
    }

    private Map<Long, Classe> classes(java.util.Collection<Eleve> liste) {
        return structure.classesParId(liste.stream().map(Eleve::getClasseId).filter(Objects::nonNull)
                .collect(Collectors.toSet()));
    }

    private static String nomClasse(Eleve e, Map<Long, Classe> classes) {
        Classe cl = e == null || e.getClasseId() == null ? null : classes.get(e.getClasseId());
        return cl == null ? null : cl.getNom();
    }

    private static String libelle(Copie c, Eleve e, boolean anonyme) {
        if (anonyme || e == null) {
            return "Copie " + c.getNumeroAnonyme();
        }
        return e.nomComplet() + " (" + e.getMatricule() + ")";
    }

    private Map<Long, String> noms(List<Long> ids) {
        return utilisateurs.findAllById(ids.stream().distinct().toList()).stream()
                .collect(Collectors.toMap(Utilisateur::getId, Utilisateur::nomComplet));
    }

    private BigDecimal totalPoints(Long examenId) {
        return questions.findByExamenIdOrderByOrdreAsc(examenId).stream().map(Question::getPoints)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static long compter(List<Copie> liste, EtatCorrection etat) {
        return liste.stream().filter(c -> c.getEtatCorrection() == etat).count();
    }

    private static boolean repondu(Reponse r) {
        return r != null && (r.getValeur() != null || r.getFichierChemin() != null);
    }

    private static Correction tour(List<Correction> cs, int tour) {
        return cs.stream().filter(k -> k.getTour() == tour).findFirst().orElse(null);
    }

    private static BigDecimal points(Correction k, Long questionId) {
        return valeur(ContenuQuestion.lire(k.getPoints()).path(String.valueOf(questionId)));
    }

    private static BigDecimal valeur(JsonNode n) {
        return n.hasNonNull("points") ? n.get("points").decimalValue() : null;
    }

    static Set<EtatCorrection> enAttente() {
        return EN_ATTENTE;
    }
}
