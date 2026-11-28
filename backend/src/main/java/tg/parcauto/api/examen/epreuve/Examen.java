package tg.parcauto.api.examen.epreuve;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

/**
 * Examen, devoir, entrainement ou concours : ses questions, sa fenetre de
 * passation et ses reglages de surveillance.
 */
@Entity
@Table(name = "exa_examen")
@Getter
@Setter
@NoArgsConstructor
public class Examen extends BaseEntity {

    @Column(name = "etablissement_id", nullable = false, updatable = false)
    private Long etablissementId;

    @Column(name = "matiere_id", nullable = false)
    private Long matiereId;

    @Column(name = "periode_id")
    private Long periodeId;

    /** Compte (prof ou administrateur) qui a cree l'examen. */
    @Column(name = "auteur_id", nullable = false, updatable = false)
    private Long auteurId;

    @Column(nullable = false, length = 150)
    private String titre;

    @Column(columnDefinition = "TEXT")
    private String consignes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private TypeExamen type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private StatutExamen statut = StatutExamen.BROUILLON;

    /** Debut de la fenetre : l'eleve peut commencer entre debut et fin. */
    @Column(nullable = false)
    private Instant debut;

    @Column(nullable = false)
    private Instant fin;

    @Column(name = "duree_minutes", nullable = false)
    private int dureeMinutes;

    @Column(name = "note_sur", nullable = false, precision = 6, scale = 2)
    private BigDecimal noteSur = BigDecimal.valueOf(20);

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal coefficient = BigDecimal.ONE;

    /** Code donne le jour J ; nul = pas de code. */
    @Column(name = "code_acces", length = 8)
    private String codeAcces;

    @Column(name = "melanger_questions", nullable = false)
    private boolean melangerQuestions = true;

    @Column(name = "melanger_reponses", nullable = false)
    private boolean melangerReponses = true;

    @Column(name = "retour_arriere", nullable = false)
    private boolean retourArriere = true;

    @Column(name = "plein_ecran", nullable = false)
    private boolean pleinEcran = true;

    @Column(name = "bloquer_copier", nullable = false)
    private boolean bloquerCopier = true;

    @Column(nullable = false)
    private boolean filigrane = true;

    @Enumerated(EnumType.STRING)
    @Column(name = "reaction_sortie", nullable = false, length = 12)
    private ReactionSortie reactionSortie = ReactionSortie.AVERTIR;

    @Column(name = "sorties_tolerees", nullable = false)
    private int sortiesTolerees = 3;

    @Column(nullable = false)
    private boolean camera;

    @Column(name = "camera_intervalle_secondes", nullable = false)
    private int cameraIntervalleSecondes = 60;

    @Column(name = "tiers_temps_pourcent", nullable = false)
    private int tiersTempsPourcent = 33;

    @Column(name = "notes_publiees", nullable = false)
    private boolean notesPubliees;

    @Column(name = "notes_publiees_le")
    private Instant notesPublieesLe;

    @Column(name = "corrige_visible", nullable = false)
    private boolean corrigeVisible;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "exa_examen_classe", joinColumns = @JoinColumn(name = "examen_id"))
    @Column(name = "classe_id", nullable = false)
    private Set<Long> classes = new HashSet<>();
}
