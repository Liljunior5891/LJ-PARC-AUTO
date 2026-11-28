package tg.parcauto.api.agence.fonds;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

/** Personne qui apporte des fonds aux agences ; elle n'a pas de compte utilisateur. */
@Entity
@Table(name = "agc_apporteur")
@Getter
@Setter
@NoArgsConstructor
public class Apporteur extends BaseEntity {

    @Column(nullable = false, length = 150)
    private String nom;

    @Column(length = 30)
    private String telephone;

    @Column(length = 500)
    private String observations;

    @Column(nullable = false)
    private boolean actif = true;
}
