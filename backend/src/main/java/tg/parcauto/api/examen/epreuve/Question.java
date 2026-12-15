package tg.parcauto.api.examen.epreuve;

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

/**
 * Question d'un examen. Les reglages propres au type (choix et bonnes reponses,
 * tolerance, paires, trous...) sont gardes en JSON dans {@code donnees} ; ils ne
 * partent jamais tels quels chez l'eleve (voir {@link ContenuQuestion}).
 */
@Entity
@Table(name = "exa_question")
@Getter
@Setter
@NoArgsConstructor
public class Question extends BaseEntity {

    @Column(name = "examen_id", nullable = false, updatable = false)
    private Long examenId;

    @Column(nullable = false)
    private int ordre;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TypeQuestion type;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String enonce;

    @Column(nullable = false, precision = 6, scale = 2)
    private BigDecimal points = BigDecimal.ONE;

    @Column(name = "duree_secondes")
    private Integer dureeSecondes;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String donnees = "{}";

    @Column(columnDefinition = "TEXT")
    private String explication;

    /** Kit de salle : identifiant de la question sur le serveur. */
    @Column(name = "origine_id")
    private Long origineId;

    @Column(name = "media_chemin", length = 255)
    private String mediaChemin;

    @Column(name = "media_nom", length = 255)
    private String mediaNom;
}
