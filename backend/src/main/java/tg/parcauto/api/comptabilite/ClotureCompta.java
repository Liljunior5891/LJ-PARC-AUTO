package tg.parcauto.api.comptabilite;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

/** Mois cloture (AAAA-MM) : plus aucune ecriture n'y entre. */
@Entity
@Table(name = "cpt_cloture")
@Getter
@Setter
@NoArgsConstructor
public class ClotureCompta extends BaseEntity {

    @Column(nullable = false, length = 7)
    private String mois;
}
