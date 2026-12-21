package tg.parcauto.api.comptabilite;

import jakarta.persistence.CascadeType;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** EcritureComptable equilibree d'un journal ; {@code sourceType} nul pour une saisie manuelle. */
@Entity
@Table(name = "cpt_ecriture")
@Getter
@Setter
@NoArgsConstructor
public class EcritureComptable extends BaseEntity {

    @Column(nullable = false, length = 30, updatable = false)
    private String numero;

    @Column(nullable = false, length = 2)
    private String journal;

    @Column(name = "date_ecriture", nullable = false)
    private LocalDate dateEcriture;

    @Column(nullable = false, length = 200)
    private String libelle;

    @Column(length = 60)
    private String piece;

    @Column(name = "source_type", length = 30)
    private String sourceType;

    @Column(name = "source_id")
    private Long sourceId;

    @Column(name = "source_etape", length = 20)
    private String sourceEtape;

    @Column(length = 150)
    private String auteur;

    @OneToMany(mappedBy = "ecriture", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<LigneEcriture> lignes = new ArrayList<>();
}
