package tg.parcauto.api.ecole;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.time.Instant;

/** Session ouverte d'un parent (jeton garde en empreinte). */
@Entity
@Table(name = "ecl_session_parent")
@Getter
@Setter
@NoArgsConstructor
public class SessionParent extends BaseEntity {

    @Column(name = "parent_id")
    private Long parentId;

    @Column(name = "jeton_empreinte")
    private String jetonEmpreinte;

    @Column(name = "expire_le")
    private Instant expireLe;

    @Column(name = "derniere_activite")
    private Instant derniereActivite;
}
