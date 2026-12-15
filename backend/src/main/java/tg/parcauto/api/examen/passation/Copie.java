package tg.parcauto.api.examen.passation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Copie d'un eleve pour un examen : l'ordre tire au hasard de ses questions et
 * de ses choix, son temps, ses sorties et sa note.
 */
@Entity
@Table(name = "exa_copie")
@Getter
@Setter
@NoArgsConstructor
public class Copie extends BaseEntity {

    @Column(name = "examen_id", nullable = false, updatable = false)
    private Long examenId;

    @Column(name = "eleve_id", nullable = false, updatable = false)
    private Long eleveId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private StatutCopie statut = StatutCopie.EN_COURS;

    @Column(name = "commencee_le", nullable = false, updatable = false)
    private Instant commenceeLe;

    @Column(name = "fin_prevue", nullable = false)
    private Instant finPrevue;

    @Column(name = "remise_le")
    private Instant remiseLe;

    @Column(name = "remise_auto", nullable = false)
    private boolean remiseAuto;

    @Column(name = "motif_remise", length = 120)
    private String motifRemise;

    /** Reponses arrivees apres la fin prevue (eleve hors ligne) : a juger par le prof. */
    @Column(name = "remise_tardive", nullable = false)
    private boolean remiseTardive;

    /** Identifiants des questions dans l'ordre vu par l'eleve (JSON). */
    @Column(name = "ordre_questions", nullable = false, columnDefinition = "TEXT", updatable = false)
    private String ordreQuestions;

    /** Pour chaque question a choix : ordre des choix vu par l'eleve (JSON). */
    @Column(name = "ordre_choix", nullable = false, columnDefinition = "TEXT", updatable = false)
    private String ordreChoix = "{}";

    @Column(nullable = false)
    private int sorties;

    @Column(name = "minutes_ajoutees", nullable = false)
    private int minutesAjoutees;

    @Column(name = "points_auto", precision = 8, scale = 2)
    private BigDecimal pointsAuto;

    @Column(name = "a_corriger", nullable = false)
    private boolean aCorriger;

    @Column(precision = 6, scale = 2)
    private BigDecimal note;

    /** Numero montre aux correcteurs quand l'examen est anonyme ; unique dans l'examen. */
    @Column(name = "numero_anonyme", nullable = false, length = 8, updatable = false)
    private String numeroAnonyme;

    @Enumerated(EnumType.STRING)
    @Column(name = "etat_correction", length = 12)
    private EtatCorrection etatCorrection;

    /** Code de la salle valide : l'eleve a commence devant le surveillant. */
    @Column(name = "entree_salle_le")
    private Instant entreeSalleLe;

    /** Numero de l'essai : un entrainement se repasse autant de fois que voulu. */
    /** Kit de salle : dernier envoi reussi au serveur, et sa reponse. */
    @Column(name = "salle_envoyee_le")
    private Instant salleEnvoyeeLe;
    @Column(name = "salle_message", length = 255)
    private String salleMessage;
    /** Serveur : copie recue d'un kit de salle, remplacee a chaque nouvel envoi du kit. */
    @Column(name = "depuis_salle", nullable = false)
    private boolean depuisSalle;

    @Column(nullable = false)
    private int tentative = 1;

    /** Meilleure note des essais precedents (entrainement). */
    @Column(name = "meilleure_note", precision = 6, scale = 2)
    private BigDecimal meilleureNote;
}
