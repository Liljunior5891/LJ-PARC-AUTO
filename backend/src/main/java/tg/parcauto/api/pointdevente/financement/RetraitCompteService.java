package tg.parcauto.api.pointdevente.financement;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.Utilisateur;
import tg.parcauto.api.security.UtilisateurPrincipal;
import tg.parcauto.api.security.UtilisateurRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;

/**
 * Retraits et departs des financeurs : demande, versement, refus, annulation.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class RetraitCompteService {

    private static final ZoneId FUSEAU = ZoneId.of("Africa/Lome");

    private final PerimetreCompteRepository perimetres;
    private final FinanceurCompteRepository financeurs;
    private final UtilisateurRepository utilisateurs;
    private final ReglagePdvService reglages;
    private final NumerotationService numerotation;
    private final RetraitCompteRepository retraits;
    private final tg.parcauto.api.pointdevente.tresorerie.CoffreService soldesCoffre;
    private final tg.parcauto.api.pointdevente.associe.AssocieService associesService;
    private final AlerteCompteService alertesComptes;
    private final CompteSpecialService comptesSpeciaux;

    /** Demande de retrait (montant voulu) ou de depart (tout l'avoir, calcule a la validation). */
    public record RetraitRequete(@NotNull Long associeId, @NotNull RetraitCompte.Type type, @Positive BigDecimal montant,
                                 @Size(max = 500) String motif) {
    }

    /** D'ou sort l'argent verse : compte de l'entreprise (banque) ou coffre d'un gerant. */
    public record Versement(@NotNull RetraitCompte.Source source, Long coffreId, @Size(max = 100) String banque,
                            @NotBlank @Size(max = 80) String reference, @NotNull LocalDate dateVersement) {
    }

    /** Ce que le formulaire de validation propose : coffres des gerants (circuit des especes actif). */
    public record FormulaireVersement(boolean circuitActif, List<CompteSpecialService.Choix> coffres) {
    }

    /**
     * Demande de retrait ou de depart d'un financeur, par l'administrateur ou le gerant.
     * Le montant est controle ici a titre indicatif, puis a nouveau a la validation.
     */
    public CompteSpecialService.RetraitDto demanderRetrait(Long id, RetraitRequete r, UtilisateurPrincipal auteur) {
        reglages.exigerAssocies();
        alertesComptes.oublierAlertes();
        CompteSpecial c = comptesSpeciaux.charger(id);
        if (financeurs.findByCompteIdOrderById(id).stream().noneMatch(f -> f.getAssocieId().equals(r.associeId()))) {
            throw new BusinessException("Cet associe ne finance pas le compte " + c.getNom());
        }
        boolean enAttente = retraits.findByCompteIdOrderByDemandeLeDescIdDesc(id).stream()
                .anyMatch(x -> x.getAssocieId().equals(r.associeId()) && x.getStatut() == RetraitCompte.Statut.DEMANDE);
        if (enAttente) {
            throw new BusinessException("Une demande de cet associe attend deja la validation de l'administrateur");
        }
        RetraitCompte retrait = new RetraitCompte();
        retrait.setCompte(c);
        retrait.setNumero(numerotation.prochainNumero("CSR"));
        retrait.setType(r.type());
        retrait.setAssocieId(r.associeId());
        retrait.setAssocieNom(utilisateurs.findById(r.associeId()).map(Utilisateur::nomComplet).orElse("Associe"));
        if (r.type() == RetraitCompte.Type.RETRAIT) {
            if (r.montant() == null) {
                throw new BusinessException("Indiquez le montant du retrait");
            }
            BigDecimal montant = CalculCompte.arrondi(r.montant());
            Limite limite = limite(c, r.associeId());
            if (montant.compareTo(limite.maximum()) > 0) {
                throw new BusinessException("Retrait limite a " + CompteSpecialService.entier(limite.maximum()) + " F : " + limite.raison());
            }
            retrait.setMontantDemande(montant);
        }
        retrait.setMotif(vide(r.motif()));
        retrait.setDemandeParNom(auteur.getNomComplet());
        retrait.setDemandeLe(Instant.now());
        retraits.save(retrait);
        return comptesSpeciaux.dto(retrait);
    }

    @Transactional(readOnly = true)
    public FormulaireVersement formulaireVersement() {
        boolean circuit = reglages.lire().circuitCaisseActif();
        return new FormulaireVersement(circuit, circuit
                ? soldesCoffre.coffres().stream().map(k -> new CompteSpecialService.Choix(k.gerantId(), k.gerantNom() + " (" + CompteSpecialService.entier(k.solde()) + " F)")).toList()
                : List.of());
    }

    /**
     * Validation par l'administrateur, avec le versement. Retrait : dans la limite du
     * solde du compte et de l'avoir du financeur. Depart : tout l'avoir ; la part que
     * le solde couvre sort du compte, le reste est rachete au cout par l'entreprise,
     * qui reprend aussi le taux de financement du partant.
     */
    public CompteSpecialService.RetraitDto validerRetrait(Long retraitId, Versement v, UtilisateurPrincipal admin) {
        reglages.exigerAssocies();
        alertesComptes.oublierAlertes();
        RetraitCompte r = chargerRetrait(retraitId);
        if (r.getStatut() != RetraitCompte.Statut.DEMANDE) {
            throw new BusinessException("La demande " + r.getNumero() + " n'attend plus de validation");
        }
        if (v.dateVersement().isAfter(LocalDate.now(FUSEAU))) {
            throw new BusinessException("La date du versement ne peut pas etre dans le futur");
        }
        CompteSpecial c = r.getCompte();
        Limite limite = limite(c, r.getAssocieId());
        BigDecimal montantCompte;
        BigDecimal rachat;
        if (r.getType() == RetraitCompte.Type.RETRAIT) {
            if (r.getMontantDemande().compareTo(limite.maximum()) > 0) {
                throw new BusinessException("Retrait limite a " + CompteSpecialService.entier(limite.maximum()) + " F : " + limite.raison());
            }
            montantCompte = r.getMontantDemande();
            rachat = BigDecimal.ZERO;
        } else {
            // Au franc inferieur : on ne verse ni centimes, ni plus que son avoir.
            BigDecimal avoir = limite.avoir().max(BigDecimal.ZERO).setScale(0, java.math.RoundingMode.DOWN);
            montantCompte = avoir.min(limite.solde().max(BigDecimal.ZERO).setScale(0, java.math.RoundingMode.DOWN));
            rachat = avoir.subtract(montantCompte);
            FinanceurCompte f = financeurs.findByCompteIdOrderById(c.getId()).stream()
                    .filter(x -> x.getAssocieId().equals(r.getAssocieId())).findFirst()
                    .orElseThrow(() -> new BusinessException(r.getAssocieNom() + " ne finance plus ce compte"));
            r.setTauxFinancement(f.getTauxFinancement());
            financeurs.delete(f);
            // Il ne touche plus de marge sur les produits du compte.
            List<PerimetreCompte> lignes = perimetres.toutes().stream()
                    .filter(p -> p.getCompte().getId().equals(c.getId()) && p.getRetireLe() == null).toList();
            associesService.fixerParts(r.getAssocieId(),
                    lignes.stream().filter(p -> p.getArticle() != null).map(p -> p.getArticle().getId()).toList(),
                    lignes.stream().filter(p -> p.getCategorie() != null).map(p -> p.getCategorie().getId()).toList(),
                    BigDecimal.ZERO);
        }
        BigDecimal montant = montantCompte.add(rachat);
        r.setSource(v.source());
        if (v.source() == RetraitCompte.Source.COFFRE && montant.signum() > 0) {
            if (!reglages.lire().circuitCaisseActif()) {
                throw new BusinessException("Le coffre du gerant n'existe qu'avec le circuit des especes");
            }
            var coffre = soldesCoffre.coffres().stream().filter(k -> k.gerantId().equals(v.coffreId())).findFirst()
                    .orElseThrow(() -> new BusinessException("Choisissez le coffre d'ou sortent les especes"));
            if (coffre.solde().compareTo(montant) < 0) {
                throw new BusinessException("Le coffre de " + coffre.gerantNom() + " ne contient que " + CompteSpecialService.entier(coffre.solde()) + " F");
            }
            r.setCoffreId(coffre.gerantId());
        } else if (v.source() == RetraitCompte.Source.COFFRE) {
            r.setSource(RetraitCompte.Source.BANQUE);
        }
        r.setMontantCompte(montantCompte);
        r.setMontantRachat(rachat);
        r.setMontant(montant);
        r.setBanque(vide(v.banque()));
        r.setReference(v.reference().trim());
        r.setDateVersement(v.dateVersement());
        r.setStatut(RetraitCompte.Statut.VALIDE);
        r.setTraiteParNom(admin.getNomComplet());
        r.setTraiteLe(Instant.now());
        return comptesSpeciaux.dto(r);
    }

    public CompteSpecialService.RetraitDto refuserRetrait(Long retraitId, String motif, UtilisateurPrincipal admin) {
        reglages.exigerAssocies();
        RetraitCompte r = chargerRetrait(retraitId);
        if (r.getStatut() != RetraitCompte.Statut.DEMANDE) {
            throw new BusinessException("La demande " + r.getNumero() + " n'attend plus de validation");
        }
        r.setStatut(RetraitCompte.Statut.REFUSE);
        r.setMotifRefus(motif.trim());
        r.setTraiteParNom(admin.getNomComplet());
        r.setTraiteLe(Instant.now());
        return comptesSpeciaux.dto(r);
    }

    /**
     * Annulation : une demande par son auteur, le gerant ou l'administrateur ; un
     * versement valide par l'administrateur seul (l'argent est revenu). Un depart
     * annule rend au financeur son taux, si le total le permet encore.
     */
    public CompteSpecialService.RetraitDto annulerRetrait(Long retraitId, String motif, UtilisateurPrincipal auteur) {
        reglages.exigerAssocies();
        alertesComptes.oublierAlertes();
        RetraitCompte r = chargerRetrait(retraitId);
        boolean admin = auteur.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals(Role.ADMIN.authority()));
        if (r.getStatut() == RetraitCompte.Statut.VALIDE) {
            if (!admin) {
                throw new BusinessException("Seul l'administrateur annule un versement deja fait");
            }
            if (r.getType() == RetraitCompte.Type.DEPART && r.getTauxFinancement() != null) {
                List<FinanceurCompte> actuels = financeurs.findByCompteIdOrderById(r.getCompte().getId());
                BigDecimal total = actuels.stream().map(FinanceurCompte::getTauxFinancement).reduce(BigDecimal.ZERO, BigDecimal::add);
                if (actuels.stream().anyMatch(f -> f.getAssocieId().equals(r.getAssocieId()))) {
                    throw new BusinessException(r.getAssocieNom() + " finance de nouveau ce compte : retirez-le d'abord");
                }
                if (total.add(r.getTauxFinancement()).compareTo(CalculCompte.CENT) > 0) {
                    throw new BusinessException("Le taux de " + r.getAssocieNom() + " (" + r.getTauxFinancement().stripTrailingZeros().toPlainString()
                            + " %) ne tient plus dans les 100 % : ajustez d'abord les autres financeurs");
                }
                FinanceurCompte f = new FinanceurCompte();
                f.setCompte(r.getCompte());
                f.setAssocieId(r.getAssocieId());
                f.setTauxFinancement(r.getTauxFinancement());
                financeurs.save(f);
            }
        } else if (r.getStatut() != RetraitCompte.Statut.DEMANDE) {
            throw new BusinessException("La demande " + r.getNumero() + " est deja " + r.getStatut().name().toLowerCase());
        }
        r.setStatut(RetraitCompte.Statut.ANNULE);
        r.setAnnuleLe(Instant.now());
        r.setAnnuleParNom(auteur.getNomComplet());
        r.setMotifAnnulation(motif.trim());
        return comptesSpeciaux.dto(r);
    }

    /** Retraits et departs demandes dans la periode, tous comptes, les plus recents d'abord. */
    @Transactional(readOnly = true)
    public List<CompteSpecialService.RetraitDto> retraitsDemandesEntre(Instant debut, Instant fin) {
        reglages.exigerAssocies();
        return retraits.findAll().stream()
                .filter(r -> !r.getDemandeLe().isBefore(debut) && r.getDemandeLe().isBefore(fin))
                .sorted(Comparator.comparing(RetraitCompte::getDemandeLe).reversed())
                .map(comptesSpeciaux::dto).toList();
    }

    /** Capital rendu (retraits et departs verses) entre deux jours, par associe. */
    @Transactional(readOnly = true)
    public java.util.Map<Long, BigDecimal> versesEntre(LocalDate du, LocalDate au) {
        return retraits.findByStatutAndDateVersementBetween(RetraitCompte.Statut.VALIDE, du, au).stream()
                .filter(r -> r.getMontant() != null)
                .collect(java.util.stream.Collectors.toMap(RetraitCompte::getAssocieId, RetraitCompte::getMontant, BigDecimal::add));
    }

    /** Demandes de retrait en attente de l'administrateur, pour ses notifications. */
    @Transactional(readOnly = true)
    public List<CompteSpecialService.RetraitDto> demandesEnAttente() {
        if (!reglages.lire().associesActif()) {
            return List.of();
        }
        return retraits.findByStatutOrderByDemandeLeAsc(RetraitCompte.Statut.DEMANDE).stream().map(comptesSpeciaux::dto).toList();
    }

    /** Ce qu'un financeur peut retirer : son avoir, dans la limite du solde du compte. */
    record Limite(BigDecimal avoir, BigDecimal solde, BigDecimal maximum, String raison) {
    }

    Limite limite(CompteSpecial c, Long associeId) {
        CompteSpecialService.Detail d = comptesSpeciaux.detail(c.getId());
        BigDecimal avoir = d.parts().stream().filter(p -> associeId.equals(p.associeId())).findFirst()
                .map(CalculCompte.Part::avoir).orElse(BigDecimal.ZERO);
        BigDecimal solde = d.compte().situation().solde();
        BigDecimal maximum = avoir.min(solde).max(BigDecimal.ZERO);
        String raison = avoir.compareTo(solde) <= 0 ? "c'est l'avoir de ce financeur"
                : "c'est le solde du compte ; le reste de son avoir est dans le stock";
        return new Limite(avoir, solde, maximum, raison);
    }

    RetraitCompte chargerRetrait(Long id) {
        return retraits.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Retrait", id));
    }

    private static String vide(String texte) {
        return texte == null || texte.isBlank() ? null : texte.trim();
    }
}
