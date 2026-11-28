package tg.parcauto.api.examen.structure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.time.LocalDate;

/** Annee scolaire d'un etablissement, decoupee en trimestres ou en semestres. */
@Entity
@Table(name = "exa_annee")
@Getter
@Setter
@NoArgsConstructor
public class AnneeScolaire extends BaseEntity {

    @Column(name = "etablissement_id", nullable = false, updatable = false)
    private Long etablissementId;

    @Column(nullable = false, length = 40)
    private String libelle;

    @Column(nullable = false)
    private LocalDate debut;

    @Column(nullable = false)
    private LocalDate fin;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Decoupage decoupage;

    /** Annee proposee par defaut dans les ecrans ; une seule par etablissement. */
    @Column(nullable = false)
    private boolean courante;
}
