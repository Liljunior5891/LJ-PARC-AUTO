package tg.parcauto.api.paie;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tg.parcauto.api.common.BaseEntity;

import java.math.BigDecimal;

/** Ligne d'un bulletin : gain, deduction du brut, cotisation, impot ou retenue sur le net. */
@Entity
@Table(name = "paie_ligne_bulletin")
@Getter
@Setter
@NoArgsConstructor
public class LigneBulletin extends BaseEntity {

    /** DEDUCTION diminue le brut (absences) ; RETENUE se prend sur le net (avance). */
    public enum Nature { GAIN, DEDUCTION, COTISATION, IMPOT, RETENUE }

    /** D'ou vient la ligne : seules SAISIE, PRESENCE et AVANCE se modifient a la main ; CALCUL est refait a chaque fois. */
    public enum Origine { BASE, FIXE, SAISIE, PRESENCE, AVANCE, CALCUL }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bulletin_id")
    private BulletinPaie bulletin;

    @Column(nullable = false)
    private int ordre;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Nature nature;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Origine origine;

    @Column(nullable = false, length = 120)
    private String libelle;

    private BigDecimal base;

    private BigDecimal taux;

    @Column(nullable = false)
    private BigDecimal montant;

    @Column(name = "montant_employeur")
    private BigDecimal montantEmployeur;

    @Column(nullable = false)
    private boolean imposable = true;

    @Column(nullable = false)
    private boolean cotisable = true;

    public static LigneBulletin de(Nature nature, Origine origine, String libelle, BigDecimal montant,
                                   boolean imposable, boolean cotisable) {
        LigneBulletin l = new LigneBulletin();
        l.nature = nature;
        l.origine = origine;
        l.libelle = libelle;
        l.montant = montant;
        l.imposable = imposable;
        l.cotisable = cotisable;
        return l;
    }
}
