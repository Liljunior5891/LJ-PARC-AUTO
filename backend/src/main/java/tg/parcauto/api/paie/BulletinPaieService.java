package tg.parcauto.api.paie;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.paie.LigneBulletin.Nature;
import tg.parcauto.api.paie.LigneBulletin.Origine;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.presence.EmployePresenceRepository;
import tg.parcauto.api.presence.HistoriquePresenceService;
import tg.parcauto.api.presence.PointageService;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Bulletins du mois : preparation depuis les fiches (salaire, primes fixes,
 * absences et retards de la presence, avances), saisie des primes et retenues
 * du mois, validation, paiement ; et les bulletins de l'employe connecte.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class BulletinPaieService {

    private static final Set<Origine> MODIFIABLES = EnumSet.of(Origine.SAISIE, Origine.PRESENCE, Origine.AVANCE);

    private final BulletinPaieRepository bulletins;
    private final EmployePaieRepository employes;
    private final AvancePaieRepository avances;
    private final PaieService paie;
    private final ModuleService modules;
    private final EmployePresenceRepository employesPresence;
    private final HistoriquePresenceService historiquesPresence;

    // ------------------------------------------------------------- lecture

    public record LigneDto(Long id, Nature nature, Origine origine, String libelle, BigDecimal base, BigDecimal taux,
                           BigDecimal montant, BigDecimal montantEmployeur, boolean imposable, boolean cotisable) {
    }

    public record BulletinReponse(Long id, Long employeId, String mois, String nom, String matricule, String fonction,
                                  String numeroCnss, BigDecimal salaireBase, int personnesACharge, int joursAbsence,
                                  int minutesRetard, BigDecimal brut, BigDecimal cotisationsSalariales,
                                  BigDecimal cotisationsPatronales, BigDecimal baseImposable, BigDecimal irpp,
                                  BigDecimal retenues, BigDecimal netAPayer, BulletinPaie.Statut statut, Instant valideLe,
                                  LocalDate payeLe, EmployePaie.ModePaiement modePaiement, String referencePaiement,
                                  EmployePaie.ModePaiement modePrevu, String coordonneesPaiement, List<LigneDto> lignes) {
    }

    /** Mois : ses bulletins et les employes actifs qui n'en ont pas encore. */
    public record Mois(String mois, List<BulletinReponse> bulletins, int sansBulletin) {
    }

    @Transactional(readOnly = true)
    public Mois mois(YearMonth mois) {
        List<BulletinReponse> liste = bulletins.findByMoisOrderByNomAsc(mois.toString()).stream().map(BulletinPaieService::reponse).toList();
        Set<Long> avecBulletin = liste.stream().map(BulletinReponse::employeId).collect(java.util.stream.Collectors.toSet());
        int manquants = (int) employes.findAll().stream().filter(e -> payable(e, mois) && !avecBulletin.contains(e.getId())).count();
        return new Mois(mois.toString(), liste, manquants);
    }

    @Transactional(readOnly = true)
    public BulletinReponse lire(Long id) {
        return reponse(charger(id));
    }

    /** Bulletins valides ou payes de l'employe relie au compte connecte. */
    @Transactional(readOnly = true)
    public List<BulletinReponse> mesBulletins(UtilisateurPrincipal p) {
        return employes.findByUtilisateurId(p.getId())
                .map(e -> bulletins.findByEmployeIdAndStatutInOrderByMoisDesc(e.getId(),
                        EnumSet.of(BulletinPaie.Statut.VALIDE, BulletinPaie.Statut.PAYE)).stream().map(BulletinPaieService::reponse).toList())
                .orElse(List.of());
    }

    // ------------------------------------------------------------- preparation

    /** Cree les bulletins manquants du mois ; ceux qui existent ne bougent pas. Renvoie le nombre cree. */
    public int preparer(YearMonth mois) {
        exigerMoisPasse(mois);
        CalculPaie.Parametres params = paie.parametres();
        Contexte ctx = contexte();
        int crees = 0;
        for (EmployePaie e : employes.findAll()) {
            if (payable(e, mois) && bulletins.findByEmployeIdAndMois(e.getId(), mois.toString()).isEmpty()) {
                BulletinPaie b = new BulletinPaie();
                b.setEmploye(e);
                b.setMois(mois.toString());
                remplir(b, e, mois, ctx, params);
                bulletins.save(b);
                crees++;
            }
        }
        return crees;
    }

    /** Refait un brouillon depuis la fiche : les primes et retenues saisies a la main sont perdues. */
    public BulletinReponse recalculer(Long id) {
        BulletinPaie b = exigerBrouillon(charger(id));
        b.getLignes().clear();
        remplir(b, b.getEmploye(), YearMonth.parse(b.getMois()), contexte(), paie.parametres());
        return reponse(bulletins.save(b));
    }

    private record Contexte(ReglagePaie reglage, boolean presence) {
    }

    private Contexte contexte() {
        ReglagePaie r = paie.reglageCourant();
        return new Contexte(r, r.isRetenuePresence() && modules.estActif(ContexteEntreprise.exiger(), ModuleApplicatif.PRESENCE));
    }

    private void remplir(BulletinPaie b, EmployePaie e, YearMonth mois, Contexte ctx, CalculPaie.Parametres params) {
        b.setNom(e.nomComplet());
        b.setMatricule(e.getMatricule());
        b.setFonction(e.getFonction());
        b.setNumeroCnss(e.getNumeroCnss());
        b.setSalaireBase(e.getSalaireBase());
        b.setPersonnesACharge(e.getPersonnesACharge());
        int ordre = 0;
        ajouter(b, LigneBulletin.de(Nature.GAIN, Origine.BASE, "Salaire de base", e.getSalaireBase(), true, true), ordre++);
        for (ElementFixe f : e.getElements()) {
            ajouter(b, LigneBulletin.de(Nature.GAIN, Origine.FIXE, f.getLibelle(), f.getMontant(), f.isImposable(), f.isCotisable()), ordre++);
        }
        b.setJoursAbsence(0);
        b.setMinutesRetard(0);
        if (ctx.presence() && e.getEmployePresenceId() != null) {
            var fiche = employesPresence.findById(e.getEmployePresenceId());
            if (fiche.isPresent()) {
                var totaux = historiquesPresence.historique(fiche.get(), mois).totaux();
                b.setJoursAbsence(totaux.absences());
                b.setMinutesRetard(totaux.minutesRetard());
                BigDecimal jour = e.getSalaireBase().divide(BigDecimal.valueOf(ctx.reglage().getJoursParMois()), 4, RoundingMode.HALF_UP);
                if (totaux.absences() > 0) {
                    ajouter(b, LigneBulletin.de(Nature.DEDUCTION, Origine.PRESENCE,
                            "Absences non justifiees (" + totaux.absences() + " j)",
                            jour.multiply(BigDecimal.valueOf(totaux.absences())).setScale(0, RoundingMode.HALF_UP), true, true), ordre++);
                }
                if (totaux.minutesRetard() > 0) {
                    BigDecimal minute = jour.divide(ctx.reglage().getHeuresParJour().multiply(BigDecimal.valueOf(60)), 6, RoundingMode.HALF_UP);
                    ajouter(b, LigneBulletin.de(Nature.DEDUCTION, Origine.PRESENCE,
                            "Retards (" + totaux.minutesRetard() + " min)",
                            minute.multiply(BigDecimal.valueOf(totaux.minutesRetard())).setScale(0, RoundingMode.HALF_UP), true, true), ordre++);
                }
            }
        }
        for (AvancePaie a : avances.findByEmployeIdAndMoisRetenue(e.getId(), mois.toString())) {
            ajouter(b, LigneBulletin.de(Nature.RETENUE, Origine.AVANCE, "Avance du " + a.getDateAvance().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")), a.getMontant(), false, false), ordre++);
        }
        CalculPaie.calculer(b, e.isSoumisCotisations(), e.isSoumisIrpp(), params);
    }

    // ------------------------------------------------------------- saisie du mois

    public record LigneRequete(@NotNull Nature nature, @NotNull Origine origine, @NotBlank @Size(max = 120) String libelle,
                               @NotNull @DecimalMin("0") BigDecimal montant, boolean imposable, boolean cotisable) {
    }

    /**
     * Remplace les lignes modifiables du brouillon (primes et retenues du mois, retenues
     * de presence et avances) ; salaire de base et primes fixes restent ceux de la fiche.
     */
    public record Lignes(@NotNull @Valid @Size(max = 40) List<LigneRequete> lignes) {
    }

    public BulletinReponse modifier(Long id, Lignes requete) {
        List<LigneRequete> lignes = requete.lignes();
        BulletinPaie b = exigerBrouillon(charger(id));
        for (LigneRequete l : lignes) {
            if (!MODIFIABLES.contains(l.origine()) || l.nature() == Nature.COTISATION || l.nature() == Nature.IMPOT) {
                throw new BusinessException("Seules les primes et retenues du mois se modifient");
            }
        }
        b.getLignes().removeIf(l -> MODIFIABLES.contains(l.getOrigine()));
        int ordre = 500;
        for (LigneRequete l : lignes) {
            if (l.montant().signum() > 0) {
                ajouter(b, LigneBulletin.de(l.nature(), l.origine(), l.libelle().trim(), l.montant(),
                        l.nature() == Nature.GAIN ? l.imposable() : l.nature() == Nature.DEDUCTION,
                        l.nature() == Nature.GAIN ? l.cotisable() : l.nature() == Nature.DEDUCTION), ordre++);
            }
        }
        EmployePaie e = b.getEmploye();
        CalculPaie.calculer(b, e.isSoumisCotisations(), e.isSoumisIrpp(), paie.parametres());
        return reponse(bulletins.save(b));
    }

    // ------------------------------------------------------------- validation et paiement

    /** Valide des brouillons : l'employe les voit, ils ne se modifient plus. */
    public int valider(List<Long> ids, UtilisateurPrincipal p) {
        int n = 0;
        for (Long id : ids) {
            BulletinPaie b = charger(id);
            if (b.getStatut() != BulletinPaie.Statut.BROUILLON) {
                continue;
            }
            if (b.getNetAPayer().signum() < 0) {
                throw new BusinessException("Le net a payer de " + b.getNom() + " est negatif : reduisez ses retenues");
            }
            b.setStatut(BulletinPaie.Statut.VALIDE);
            b.setValideLe(Instant.now());
            b.setValidePar(p.getEmail());
            n++;
        }
        return n;
    }

    /** Remet un bulletin valide en brouillon, tant qu'il n'est pas paye. */
    public BulletinReponse rouvrir(Long id) {
        BulletinPaie b = charger(id);
        if (b.getStatut() != BulletinPaie.Statut.VALIDE) {
            throw new BusinessException("Seul un bulletin valide, pas encore paye, se rouvre");
        }
        b.setStatut(BulletinPaie.Statut.BROUILLON);
        b.setValideLe(null);
        b.setValidePar(null);
        return reponse(b);
    }

    public record Paiement(@NotEmpty @Size(max = 500) List<Long> ids, @NotNull LocalDate date,
                           EmployePaie.ModePaiement mode, @Size(max = 60) String reference) {
    }

    /** Marque payes des bulletins valides ; sans mode precise, celui de chaque fiche. */
    public int payer(Paiement r) {
        if (r.date().isAfter(LocalDate.now(PointageService.FUSEAU))) {
            throw new BusinessException("La date de paiement ne peut pas etre dans le futur");
        }
        int n = 0;
        for (Long id : r.ids()) {
            BulletinPaie b = charger(id);
            if (b.getStatut() != BulletinPaie.Statut.VALIDE) {
                continue;
            }
            b.setStatut(BulletinPaie.Statut.PAYE);
            b.setPayeLe(r.date());
            b.setModePaiement(r.mode() != null ? r.mode() : b.getEmploye().getModePaiement());
            b.setReferencePaiement(r.reference() == null || r.reference().isBlank() ? null : r.reference().trim());
            n++;
        }
        return n;
    }

    /** Supprime un brouillon (employe paye a tort ce mois). */
    public void supprimer(Long id) {
        bulletins.delete(exigerBrouillon(charger(id)));
    }

    // ------------------------------------------------------------- outils

    /** Employe actif, embauche au plus tard ce mois et pas sorti avant. */
    static boolean payable(EmployePaie e, YearMonth mois) {
        return e.isActif()
                && (e.getDateEmbauche() == null || !e.getDateEmbauche().isAfter(mois.atEndOfMonth()))
                && (e.getDateSortie() == null || !e.getDateSortie().isBefore(mois.atDay(1)));
    }

    private static void exigerMoisPasse(YearMonth mois) {
        if (mois.isAfter(YearMonth.now(PointageService.FUSEAU))) {
            throw new BusinessException("On ne prepare pas la paie d'un mois a venir");
        }
    }

    private BulletinPaie charger(Long id) {
        return bulletins.findById(id).orElseThrow(() -> new ResourceNotFoundException("Bulletin introuvable"));
    }

    private static BulletinPaie exigerBrouillon(BulletinPaie b) {
        if (b.getStatut() != BulletinPaie.Statut.BROUILLON) {
            throw new BusinessException("Ce bulletin est valide : rouvrez-le pour le modifier");
        }
        return b;
    }

    private static void ajouter(BulletinPaie b, LigneBulletin l, int ordre) {
        l.setOrdre(ordre);
        l.setBulletin(b);
        b.getLignes().add(l);
    }

    static BulletinReponse reponse(BulletinPaie b) {
        EmployePaie e = b.getEmploye();
        return new BulletinReponse(b.getId(), e.getId(), b.getMois(), b.getNom(), b.getMatricule(), b.getFonction(),
                b.getNumeroCnss(), b.getSalaireBase(), b.getPersonnesACharge(), b.getJoursAbsence(), b.getMinutesRetard(),
                b.getBrut(), b.getCotisationsSalariales(), b.getCotisationsPatronales(), b.getBaseImposable(), b.getIrpp(),
                b.getRetenues(), b.getNetAPayer(), b.getStatut(), b.getValideLe(), b.getPayeLe(), b.getModePaiement(),
                b.getReferencePaiement(), e.getModePaiement(), e.getCoordonneesPaiement(),
                b.getLignes().stream().map(l -> new LigneDto(l.getId(), l.getNature(), l.getOrigine(), l.getLibelle(),
                        l.getBase(), l.getTaux(), l.getMontant(), l.getMontantEmployeur(), l.isImposable(), l.isCotisable())).toList());
    }
}
