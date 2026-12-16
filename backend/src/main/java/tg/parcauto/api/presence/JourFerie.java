package tg.parcauto.api.presence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.time.LocalDate;

/** Jour ou toute l'entreprise est fermee : personne n'est attendu. */
@Entity
@Table(name = "pres_jour_ferie")
@Getter
@Setter
@NoArgsConstructor
public class JourFerie extends BaseEntity {

    @Column(nullable = false)
    private LocalDate jour;

    @Column(nullable = false, length = 80)
    private String libelle;
}
