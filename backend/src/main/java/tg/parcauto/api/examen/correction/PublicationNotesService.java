package tg.parcauto.api.examen.correction;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenService;
import tg.parcauto.api.examen.passation.Copie;
import tg.parcauto.api.examen.passation.CopieRepository;
import tg.parcauto.api.examen.passation.EtatCorrection;
import tg.parcauto.api.examen.passation.StatutCopie;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.structure.StructureService;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Publication des notes d'un examen, et message aux eleves.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PublicationNotesService {

    private final CopieRepository copies;
    private final EleveRepository eleves;
    private final ExamenService fichesExamen;
    private final StructureService structure;
    private final tg.parcauto.api.examen.certificat.CertificatService certificats;
    private final tg.parcauto.api.common.notification.NotificationService notifications;
    private final AttributionCorrectionService attributions;
    private final ListeCorrectionService listesCorrection;

    @org.springframework.beans.factory.annotation.Value("${parcauto.notifications.url-application:http://localhost:4300}")
    private String urlApplication;

    /** Publication des notes ; prevenir = message WhatsApp a l'eleve et a son parent. */
    public record Publication(boolean corrigeVisible, boolean prevenir) {
    }

    public ListeCorrectionService.ListeCorrection publier(Long examenId, Publication p, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen x = fichesExamen.examen(examenId);
        attributions.exigerArbitre(pe, x, utilisateurId);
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
        return listesCorrection.liste(examenId, pe, utilisateurId);
    }

    public ListeCorrectionService.ListeCorrection retirerPublication(Long examenId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen x = fichesExamen.examen(examenId);
        attributions.exigerArbitre(pe, x, utilisateurId);
        x.setNotesPubliees(false);
        x.setNotesPublieesLe(null);
        certificats.revoquer(examenId);
        return listesCorrection.liste(examenId, pe, utilisateurId);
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
}
