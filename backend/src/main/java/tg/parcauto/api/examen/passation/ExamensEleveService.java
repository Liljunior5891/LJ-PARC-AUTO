package tg.parcauto.api.examen.passation;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenRepository;
import tg.parcauto.api.examen.epreuve.QuestionRepository;
import tg.parcauto.api.examen.epreuve.StatutExamen;
import tg.parcauto.api.examen.epreuve.TypeExamen;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.structure.Matiere;
import tg.parcauto.api.examen.structure.StructureService;
import tg.parcauto.api.examen.certificat.Certificat;
import tg.parcauto.api.examen.certificat.CertificatRepository;
import tg.parcauto.api.examen.concours.Inscription;
import tg.parcauto.api.examen.concours.InscriptionRepository;
import tg.parcauto.api.examen.concours.StatutInscription;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Examens proposes a l'eleve : a venir, ouverts, remis et notes publiees.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ExamensEleveService {

    private final ExamenRepository examens;
    private final QuestionRepository questions;
    private final CopieRepository copies;
    private final StructureService structure;
    private final InscriptionRepository inscriptions;
    private final CertificatRepository certificats;
    private final OuvertureCopieService ouverturesCopie;
    private final PassationService passation;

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

    @Transactional(readOnly = true)
    public List<ExamenEleve> mesExamens(Long eleveId) {
        Eleve e = passation.eleve(eleveId);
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
                    x.getFin(), x.getDureeMinutes(), OuvertureCopieService.dureeEffective(x, e), x.getCodeAcces() != null, etat,
                    c == null ? null : c.getId(), note, x.getNoteSur(), questions.countByExamenId(x.getId()),
                    x.isEntreeQr(), resultat, c == null ? 0 : c.getTentative(), recommencer,
                    c == null ? null : ResultatCopieService.meilleure(c), c != null && avecCertificat.contains(c.getId()),
                    c != null && ouverturesCopie.modifiable(c, x, maintenant)));
        }
        return vues;
    }
}
