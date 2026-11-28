package tg.parcauto.api.examen.passation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;
import java.time.Instant;

/** Reponse de l'eleve a une question : derniere valeur envoyee, et points une fois corrigee. */
@Entity
@Table(name = "exa_reponse")
@Getter
@Setter
@NoArgsConstructor
public class Reponse extends BaseEntity {

    @Column(name = "copie_id", nullable = false, updatable = false)
    private Long copieId;

    @Column(name = "question_id", nullable = false, updatable = false)
    private Long questionId;

    /** Valeur en JSON : identifiant(s) de choix, texte, nombre, paires, ordre ou trous. */
    @Column(columnDefinition = "TEXT")
    private String valeur;

    @Column(name = "fichier_chemin", length = 255)
    private String fichierChemin;

    @Column(name = "fichier_nom", length = 255)
    private String fichierNom;

    /** Heure de l'appareil au moment de la reponse ; hors ligne, elle precede l'envoi. */
    @Column(name = "repondu_le")
    private Instant reponduLe;

    @Column(precision = 6, scale = 2)
    private BigDecimal points;

    @Column(nullable = false)
    private boolean corrigee;

    @Column(columnDefinition = "TEXT")
    private String commentaire;
}
