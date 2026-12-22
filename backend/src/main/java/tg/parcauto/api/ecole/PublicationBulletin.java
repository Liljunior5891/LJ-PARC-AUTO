package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;


/** Bulletins d'une classe publies pour une periode : visibles des parents. */
@Entity
@Table(name = "ecl_publication")
@Getter
@Setter
@NoArgsConstructor
public class PublicationBulletin extends BaseEntity {

    @Column(name = "classe_id")
    private Long classeId;

    @Column(name = "periode_id")
    private Long periodeId;

    @Column(name = "publie_par")
    private String publiePar;
}
