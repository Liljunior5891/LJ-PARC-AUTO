package tg.parcauto.api.examen.personne;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.time.Instant;

/** Session ouverte sur l'espace eleve ; seule l'empreinte (SHA-256) du jeton est gardee. */
@Entity
@Table(name = "exa_session_eleve")
@Getter
@Setter
@NoArgsConstructor
public class SessionEleve extends BaseEntity {

    @Column(name = "eleve_id", nullable = false, updatable = false)
    private Long eleveId;

    @Column(name = "jeton_empreinte", nullable = false, length = 64, updatable = false)
    private String jetonEmpreinte;

    @Column(name = "expire_le", nullable = false)
    private Instant expireLe;

    @Column(name = "derniere_activite")
    private Instant derniereActivite;

    @Column(length = 255)
    private String appareil;
}
