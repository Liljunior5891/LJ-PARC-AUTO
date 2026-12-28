package tg.parcauto.api.examen.passation;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.examen.epreuve.ContenuQuestion;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenRepository;
import tg.parcauto.api.examen.epreuve.ReactionSortie;
import tg.parcauto.api.examen.epreuve.TypeExamen;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Reponses et incidents envoyes par l'appareil de l'eleve, et temps rendu par le surveillant.
 * <p>
 * L'appareil garde chaque reponse et chaque incident des qu'ils se produisent,
 * puis les envoie par lots ({@link #synchroniser}) : une coupure de reseau ne fait
 * rien perdre. Une reponse est retenue si l'heure ou l'eleve l'a donnee precede
 * la fin prevue de sa copie (a {@value #TOLERANCE_SECONDES} s pres, pour l'ecart
 * des horloges) ; si elle arrive apres cette fin, la copie est marquee « remise
 * tardive » pour que le prof juge. Le serveur remet d'office les copies dont la
 * fin est depassee depuis {@link RemiseCopieService#DELAI_SYNCHRONISATION} (eleve parti sans remettre).
 */
@Service
@RequiredArgsConstructor
@Transactional
public class SynchronisationCopieService {

    static final int TOLERANCE_SECONDES = 30;
    /** Temps que les codes de prolongation peuvent rendre a une copie, en tout. */
    static final int MINUTES_PROLONGATION_MAX = 60;
    private static final int TAILLE_MAX_REPONSE = 60_000;
    /** Types d'incident que l'appareil peut signaler ; les autres viennent du serveur. */
    private static final Set<String> TYPES_APPAREIL = Set.of("SORTIE_ECRAN", "SORTIE_PLEIN_ECRAN", "RETOUR",
            "COPIER", "COLLER", "CLIC_DROIT", "RACCOURCI", "PERTE_RESEAU", "RETOUR_RESEAU", "IMPRESSION",
            "CAMERA_REFUSEE", "TEMPS_QUESTION_ECOULE", "OUTILS_DEVELOPPEUR", "ECRAN_REDIMENSIONNE");

    private final ExamenRepository examens;
    private final ReponseRepository reponses;
    private final IncidentCopieRepository incidents;
    private final IncidentCopieService incidentsCopie;
    private final PassationService passation;
    private final RemiseCopieService remises;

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

    public PassationService.Etat synchroniser(Long eleveId, Long copieId, Lot lot) {
        Copie c = passation.copie(eleveId, copieId);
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
                incidentsCopie.noter(c, i.cle(), type, i.survenuLe().isAfter(maintenant) ? maintenant : i.survenuLe(), i.detail());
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
                incidentsCopie.noter(c, "srv-verrou-" + c.getSorties(), "VERROUILLAGE", maintenant,
                        c.getSorties() + " sorties pour " + x.getSortiesTolerees() + " tolerees");
                message = "Trop de sorties : votre copie est bloquee. Appelez le surveillant.";
            } else if (x.getReactionSortie() == ReactionSortie.SOUMETTRE) {
                remises.remettre(c, x, true, "Sorties de l'examen au-dela de la limite");
                message = "Trop de sorties : votre copie a ete remise automatiquement.";
            }
        }

        // 4. Remise demandee par l'eleve, ou par l'appareil a la fin du temps.
        if (lot.remettre() && c.getStatut() != StatutCopie.REMISE) {
            if (c.getStatut() == StatutCopie.VERROUILLEE && !lot.auto()) {
                message = "Copie bloquee : attendez que le surveillant la debloque";
            } else {
                remises.remettre(c, x, lot.auto(), lot.auto() ? (lot.motif() == null ? "Temps ecoule" : lot.motif()) : null);
            }
        }
        if (lot.recu() != null && !lot.recu().isBlank() && c.getStatut() == StatutCopie.REMISE) {
            String recu = ChiffrementHorsLigne.normaliser(lot.recu());
            incidentsCopie.noter(c, "recu-" + recu, "RECU", maintenant, "Recu de remise affiche a l'eleve : " + recu);
        }
        return passation.etat(c, x, acceptees, refusees, message);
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
        if (!passation.prolongeable(c, x) || c.getStatut() != StatutCopie.EN_COURS) {
            incidentsCopie.noter(c, "code-refuse-" + code, "CODE_INVALIDE", Instant.now(),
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
                        incidentsCopie.noter(c, "plafond-" + code, "CODE_INVALIDE", Instant.now(), "Code de prolongation refuse : "
                                + MINUTES_PROLONGATION_MAX + " minutes rendues au plus par copie");
                        return;
                    }
                    c.setFinPrevue(c.getFinPrevue().plus(Duration.ofMinutes(minutes)));
                    c.setMinutesAjoutees(c.getMinutesAjoutees() + minutes);
                    incidentsCopie.noter(c, cle, "PROLONGATION", Instant.now(), minutes + " min rendues par code du surveillant (n° "
                            + p.path("numero").asInt() + ")");
                }
                return;
            }
        }
        incidentsCopie.noter(c, "code-faux-" + code, "CODE_INVALIDE", Instant.now(), "Code de prolongation inconnu : " + code);
    }
}
