package tg.parcauto.api.examen.structure;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

/** Etablissement d'une organisation (ecole, campus, centre) ; l'eleve s'y connecte avec son code public. */
@Entity
@Table(name = "exa_etablissement")
@Getter
@Setter
@NoArgsConstructor
public class Etablissement extends BaseEntity {

    @Column(nullable = false, length = 120)
    private String nom;

    /** Code court tape par l'eleve a la connexion ; unique sur toute la plateforme. */
    @Column(name = "code_public", nullable = false, length = 8, updatable = false)
    private String codePublic;

    @Column(length = 255)
    private String adresse;

    @Column(length = 30)
    private String telephone;

    @Column(nullable = false)
    private boolean actif = true;

    /** Logo en PNG re-encode, base64 ; nul sans logo. */
    @Column(name = "logo_base64", columnDefinition = "text")
    private String logoBase64;
}
