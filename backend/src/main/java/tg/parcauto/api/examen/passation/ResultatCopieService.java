package tg.parcauto.api.examen.passation;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.examen.epreuve.ContenuQuestion;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenRepository;
import tg.parcauto.api.examen.epreuve.Question;
import tg.parcauto.api.examen.epreuve.QuestionRepository;
import tg.parcauto.api.examen.epreuve.StatutExamen;
import tg.parcauto.api.examen.epreuve.TypeExamen;
import tg.parcauto.api.examen.epreuve.TypeQuestion;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.structure.Etablissement;
import tg.parcauto.api.examen.structure.StructureService;
import tg.parcauto.api.examen.epreuve.RenduReponse;
import tg.parcauto.api.examen.certificat.CertificatRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Copie corrigee rendue a l'eleve une fois les notes publiees.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ResultatCopieService {

    private final ExamenRepository examens;
    private final QuestionRepository questions;
    private final CopieRepository copies;
    private final ReponseRepository reponses;
    private final StructureService structure;
    private final CertificatRepository certificats;
    private final PassationService passation;

    /** Meilleure note de l'eleve sur ses essais (entrainement), copie courante comprise. */
    static BigDecimal meilleure(Copie c) {
        if (c.getNote() == null || c.getStatut() != StatutCopie.REMISE) {
            return c.getMeilleureNote();
        }
        return c.getMeilleureNote() == null || c.getNote().compareTo(c.getMeilleureNote()) > 0 ? c.getNote() : c.getMeilleureNote();
    }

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
        Copie c = passation.copie(eleveId, copieId);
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
        Copie c = passation.copie(eleveId, copieId);
        Eleve e = passation.eleve(eleveId);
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
}
