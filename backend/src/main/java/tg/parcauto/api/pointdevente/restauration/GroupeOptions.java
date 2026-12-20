package tg.parcauto.api.pointdevente.restauration;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;
import tg.parcauto.api.pointdevente.catalogue.Categorie;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Choix proposes pour les plats de certaines categories : cuisson, piment, supplements payants. */
@Entity
@Table(name = "pdv_groupe_options")
@Getter
@Setter
@NoArgsConstructor
public class GroupeOptions extends BaseEntity {

    @Column(nullable = false, length = 60)
    private String nom;

    /** Vrai pour une cuisson (un seul choix), faux pour des supplements. */
    @Column(name = "choix_unique", nullable = false)
    private boolean choixUnique;

    @Convert(converter = OptionChoisie.EnJson.class)
    @Column(nullable = false)
    private List<OptionChoisie> choix = List.of();

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "pdv_groupe_options_categorie",
            joinColumns = @JoinColumn(name = "groupe_id"),
            inverseJoinColumns = @JoinColumn(name = "categorie_id"))
    private Set<Categorie> categories = new HashSet<>();
}
