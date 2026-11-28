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
}
