package tg.parcauto.api.examen.passation;

import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.LimiteurRequetes;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.epreuve.ContenuQuestion;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenRepository;
import tg.parcauto.api.examen.epreuve.Question;
import tg.parcauto.api.examen.epreuve.QuestionRepository;
import tg.parcauto.api.examen.epreuve.StatutExamen;
import tg.parcauto.api.examen.epreuve.TypeExamen;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.parc.document.StockageFichierService;
import tg.parcauto.api.presence.SecuritePresence;
import tg.parcauto.api.examen.concours.InscriptionRepository;
import tg.parcauto.api.examen.concours.StatutInscription;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Ouverture de la copie : controle de l'entree, tirage des questions et nouvel essai.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class OuvertureCopieService {

    private static final String ALPHABET_ANONYME = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private final ExamenRepository examens;
    private final QuestionRepository questions;
    private final CopieRepository copies;
    private final ReponseRepository reponses;
    private final StockageFichierService stockage;
    private final LimiteurRequetes limiteur;
    private final SecuritePresence codesQr;
    private final PhotoCopieRepository photos;
    private final InscriptionRepository inscriptions;
    private final tg.parcauto.api.examen.correction.CorrectionRepository corrections;
    private final PreparationRepository preparations;
    private final SecureRandom hasard = new SecureRandom();
    private final IncidentCopieService incidentsCopie;
    private final PassationService passation;

    /** reprendre : demande explicite de l'eleve (« Modifier ma copie ») pour rouvrir une copie remise. */
    public record Commencer(@Size(max = 8) String code, @Size(max = 6) String codeSalle, boolean reprendre) {
    }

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

    public PassationService.Passation commencer(Long eleveId, Long examenId, Commencer demande) {
        Eleve e = passation.eleve(eleveId);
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
                return passation.passation(existante, x, e);
            }
            if (demande != null && demande.reprendre() && modifiable(existante, x, Instant.now())) {
                // Reprendre une copie remise demande les memes codes qu'au depart : sinon on la modifierait hors de la salle.
                verifierEntree(x, eleveId, demande);
                rouvrir(existante);
                return passation.passation(existante, x, e);
            }
            if (x.getType() != TypeExamen.ENTRAINEMENT) {
                throw new BusinessException("Vous avez deja remis votre copie pour cet examen");
            }
            if (x.getStatut() == StatutExamen.CLOS || Instant.now().isAfter(x.getFin())) {
                throw new BusinessException("Cet entrainement est termine");
            }
            // Entrainement : nouvel essai. L'ancienne copie s'efface, sa note compte pour la meilleure.
            tentative = existante.getTentative() + 1;
            meilleure = ResultatCopieService.meilleure(existante);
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
        return passation.passation(c, x, e);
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
        incidentsCopie.noter(c, "srv-reprise-" + System.nanoTime(), "REPRISE", Instant.now(), "Copie reprise par l'eleve avant correction");
        copies.saveAndFlush(c);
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

    /** Duree en minutes, tiers-temps compris pour un eleve qui en beneficie. */
    static int dureeEffective(Examen x, Eleve e) {
        if (!e.isTiersTemps() || x.getTiersTempsPourcent() == 0) {
            return x.getDureeMinutes();
        }
        return x.getDureeMinutes() + (int) Math.ceil(x.getDureeMinutes() * x.getTiersTempsPourcent() / 100.0);
    }
}
