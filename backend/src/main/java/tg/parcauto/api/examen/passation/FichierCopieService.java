package tg.parcauto.api.examen.passation;

import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.epreuve.ContenuQuestion;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenRepository;
import tg.parcauto.api.examen.epreuve.MediaExamen;
import tg.parcauto.api.examen.epreuve.Question;
import tg.parcauto.api.examen.epreuve.QuestionRepository;
import tg.parcauto.api.examen.epreuve.TypeQuestion;
import tg.parcauto.api.parc.document.StockageFichierService;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Fichiers de la copie : medias du sujet, fichiers deposes et photos de la camera.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class FichierCopieService {

    /** Au plus une photo par demi-intervalle (10 s minimum) et 500 par copie : l'exces est ignore. */
    static final int PHOTOS_MAX = 500;
    private static final long TAILLE_MAX_PHOTO = 400_000;

    private final ExamenRepository examens;
    private final QuestionRepository questions;
    private final ReponseRepository reponses;
    private final StockageFichierService stockage;
    private final PhotoCopieRepository photos;
    private final PassationService passation;

    /** reponduLe : heure du depot sur l'appareil, pour un fichier choisi hors ligne et envoye au retour du reseau. */
    public PassationService.Etat deposerFichier(Long eleveId, Long copieId, Long questionId, MultipartFile fichier, Instant reponduLe) {
        Copie c = passation.copie(eleveId, copieId);
        Examen x = examens.findById(c.getExamenId()).orElseThrow();
        Instant maintenant = Instant.now();
        Instant le = reponduLe == null || reponduLe.isAfter(maintenant) ? maintenant : reponduLe;
        if (le.isBefore(c.getCommenceeLe())) {
            le = c.getCommenceeLe();
        }
        Instant limite = c.getFinPrevue().plusSeconds(SynchronisationCopieService.TOLERANCE_SECONDES);
        // Copie en ligne : un fichier garde pendant une coupure arrive au plus tard avec la remise d'office.
        boolean tropTard = !passation.demarreeHorsLigne(c) && maintenant.isAfter(limite.plus(RemiseCopieService.DELAI_SYNCHRONISATION));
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
        return passation.etat(c, x, 1, 0, null);
    }

    public record Media(Resource contenu, String nom) {
    }

    @Transactional(readOnly = true)
    public Media media(Long eleveId, Long copieId, Long questionId) {
        Copie c = passation.copie(eleveId, copieId);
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

    /**
     * priseLe : heure de la photo sur l'appareil, pour une photo prise hors ligne et envoyee au retour
     * du reseau, meme apres la remise (si elle a ete prise avant).
     */
    public void deposerPhoto(Long eleveId, Long copieId, MultipartFile fichier, Instant priseLe) {
        Copie c = passation.copie(eleveId, copieId);
        Examen x = examens.findById(c.getExamenId()).orElseThrow();
        Instant maintenant = Instant.now();
        boolean differee = priseLe != null && priseLe.isBefore(maintenant.minusSeconds(SynchronisationCopieService.TOLERANCE_SECONDES));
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
}
