package tg.parcauto.api.plateforme.abonnement;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.parc.document.StockageFichierService;
import tg.parcauto.api.plateforme.entreprise.Entreprise;
import tg.parcauto.api.plateforme.entreprise.EntrepriseRepository;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Paiements des abonnements : l'entreprise declare, le super-administrateur valide, rejette ou saisit.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PaiementAbonnementService {

    private final tg.parcauto.api.common.audit.JournalActiviteService journal;
    private final PaiementAbonnementRepository paiements;
    private final EntrepriseRepository entreprises;
    private final StockageFichierService stockage;
    private final JdbcTemplate jdbc;
    private final DevisAbonnementService devisAbonnement;
    private final FormuleService formulesAbonnement;
    private final PeriodeAbonnementService periodes;

    public record Declaration(@NotNull Long formuleId, @NotNull Periodicite periodicite,
                              List<ModuleApplicatif> modules,
                              @NotNull MoyenPaiementAbonnement moyen,
                              @Size(max = 100) String reference,
                              @Size(max = 500) String note) {
    }

    /** Paiement saisi par le super-administrateur ; montant nul ou absent : celui du devis. */
    public record Saisie(@NotNull Long formuleId, @NotNull Periodicite periodicite,
                         List<ModuleApplicatif> modules,
                         @NotNull MoyenPaiementAbonnement moyen,
                         @Size(max = 100) String reference,
                         @Size(max = 500) String note,
                         @PositiveOrZero BigDecimal montant,
                         /** Duree libre en mois (1 a 36) ; nulle : celle de la periodicite. */
                         @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(36) Integer mois,
                         /** Entreprise en essai : la periode payee commence aujourd'hui, l'essai s'arrete. */
                         Boolean debutImmediat) {
    }

    public record PaiementVue(Long id, Long entrepriseId, String entrepriseNom, Long formuleId, String formuleNom,
                              String periodicite, String periodiciteLibelle, List<String> modules,
                              /** Prix mensuel de chaque module au moment du paiement. */
                              List<DevisAbonnementService.Ligne> lignes, BigDecimal montant, String devise, String moyen,
                              String moyenLibelle, String reference, String note, boolean preuve, String preuveNom,
                              String statut, String motifRejet, boolean saisiPlateforme, String traitePar,
                              Instant traiteLe, LocalDate periodeDebut, LocalDate periodeFin,
                              String numeroFacture, Instant creeLe, String creePar) {
    }

    /** L'entreprise declare un paiement ; il attend la validation du super-administrateur. */
    public PaiementVue declarer(Long entrepriseId, Declaration d) {
        if (paiements.existsByEntrepriseIdAndStatut(entrepriseId, StatutPaiementAbonnement.EN_ATTENTE)) {
            throw new BusinessException("Un paiement attend deja la validation : annulez-le pour en declarer un autre");
        }
        if (d.moyen() == MoyenPaiementAbonnement.PAYGATE) {
            throw new BusinessException("Le paiement en ligne se fait par le bouton Payer en ligne");
        }
        Formule f = formulesAbonnement.formuleOuverte(d.formuleId());
        DevisAbonnementService.Devis devis = devisAbonnement.devis(f, d.periodicite(), d.modules());
        if (devis.montant().signum() <= 0) {
            throw new BusinessException("Le montant a payer est nul : choisissez des modules tarifes");
        }
        exigerReferenceInedite(d.moyen() == null ? null : d.moyen().toString(), d.reference());
        PaiementAbonnement p = nouveauPaiement(entrepriseId, f, d.periodicite(), devis, d.moyen(),
                d.reference(), d.note(), devis.montant());
        return vue(paiements.save(p), nomEntreprise(entrepriseId));
    }

    @Transactional(readOnly = true)
    public PaiementVue vuePaiement(Long id) {
        PaiementAbonnement p = paiement(id);
        return vue(p, nomEntreprise(p.getEntrepriseId()));
    }

    /** Le super-administrateur saisit un paiement recu : il est valide aussitot. */
    public PaiementVue enregistrer(Long entrepriseId, Saisie s, String auteur) {
        if (!entreprises.existsById(entrepriseId)) {
            throw ResourceNotFoundException.of("Entreprise", entrepriseId);
        }
        // Une declaration en attente est sans doute ce meme paiement : la saisir en plus le compterait deux fois.
        if (paiements.existsByEntrepriseIdAndStatut(entrepriseId, StatutPaiementAbonnement.EN_ATTENTE)) {
            throw new BusinessException("L'entreprise a declare un paiement qui attend votre decision :"
                    + " validez-le ou rejetez-le dans Abonnements > Paiements avant d'en saisir un autre");
        }
        Formule f = formulesAbonnement.formule(s.formuleId());
        // Duree libre : la periodicite retenue est la tranche de remise atteinte (5 mois : trimestrielle).
        Periodicite periodicite = s.mois() == null ? s.periodicite() : Periodicite.pour(s.mois());
        int mois = s.mois() == null ? periodicite.getMois() : s.mois();
        DevisAbonnementService.Devis devis = devisAbonnement.devis(f, periodicite, s.modules(), mois);
        boolean sansMontant = s.montant() == null || s.montant().signum() == 0;
        PaiementAbonnement p = nouveauPaiement(entrepriseId, f, periodicite, devis, s.moyen(),
                s.reference(), s.note(), sansMontant ? devis.montant() : s.montant());
        p.setMois(s.mois() == null ? null : mois);
        p.setSaisiPlateforme(true);
        paiements.save(p);
        periodes.appliquer(p, auteur, Boolean.TRUE.equals(s.debutImmediat()));
        journal.plateforme("PAIEMENT_SAISI", "PaiementAbonnement", p.getNumeroFacture(), p.getId(),
                "Paiement de " + p.getMontant().toPlainString() + " " + p.getDevise() + " (" + p.getMoyen().getLibelle()
                        + ", " + p.libelleDuree() + ") saisi pour " + nomEntreprise(entrepriseId) + " : abonnement jusqu'au "
                        + p.getPeriodeFin(), null, null);
        return vue(p, nomEntreprise(entrepriseId));
    }

    public PaiementVue valider(Long id, String auteur) {
        PaiementAbonnement p = paiement(id);
        if (p.getStatut() != StatutPaiementAbonnement.EN_ATTENTE) {
            throw new BusinessException("Ce paiement a deja ete traite");
        }
        periodes.appliquer(p, auteur);
        return vue(p, nomEntreprise(p.getEntrepriseId()));
    }

    public PaiementVue rejeter(Long id, String motif, String auteur) {
        PaiementAbonnement p = paiement(id);
        if (p.getStatut() != StatutPaiementAbonnement.EN_ATTENTE) {
            throw new BusinessException("Ce paiement a deja ete traite");
        }
        if (motif == null || motif.isBlank()) {
            throw new BusinessException("Indiquez le motif du rejet : l'entreprise le verra");
        }
        p.setStatut(StatutPaiementAbonnement.REJETE);
        p.setMotifRejet(motif.trim().length() > 300 ? motif.trim().substring(0, 300) : motif.trim());
        p.setTraitePar(auteur);
        p.setTraiteLe(Instant.now());
        return vue(p, nomEntreprise(p.getEntrepriseId()));
    }

    /** L'entreprise retire une declaration encore en attente. */
    public void annulerDeclaration(Long entrepriseId, Long id) {
        PaiementAbonnement p = paiementDe(entrepriseId, id);
        if (p.getStatut() != StatutPaiementAbonnement.EN_ATTENTE) {
            throw new BusinessException("Seul un paiement en attente peut etre annule");
        }
        if (p.getMoyen() == MoyenPaiementAbonnement.PAYGATE) {
            throw new BusinessException("Un paiement en ligne ne s'annule pas ici : s'il n'est pas valide sur le"
                    + " telephone, il expire de lui-meme et vous pourrez recommencer");
        }
        if (p.getPreuveChemin() != null) {
            stockage.supprimer(p.getPreuveChemin());
        }
        paiements.delete(p);
    }

    @Transactional(readOnly = true)
    public List<PaiementVue> paiementsDe(Long entrepriseId) {
        String nom = nomEntreprise(entrepriseId);
        return paiements.findByEntrepriseIdOrderByCreeLeDesc(entrepriseId).stream().map(p -> vue(p, nom)).toList();
    }

    @Transactional(readOnly = true)
    public List<PaiementVue> tousLesPaiements() {
        Map<Long, String> noms = entreprises.findAll().stream()
                .collect(Collectors.toMap(Entreprise::getId, Entreprise::getNom));
        return paiements.findAllByOrderByCreeLeDesc().stream()
                .map(p -> vue(p, noms.get(p.getEntrepriseId()))).toList();
    }

    /** Une reference de virement ou de mobile money deja declaree (et non rejetee) ne sert pas deux fois. */
    private void exigerReferenceInedite(String moyen, String reference) {
        if (moyen == null || reference == null || reference.isBlank()) {
            return;
        }
        Integer deja = jdbc.queryForObject("""
                select count(*) from abo_paiement
                where moyen = ? and lower(reference) = lower(?) and statut <> 'REJETE'
                """, Integer.class, moyen, reference.trim());
        if (deja != null && deja > 0) {
            throw new BusinessException("Cette reference de paiement a deja ete declaree");
        }
    }

    PaiementAbonnement nouveauPaiement(Long entrepriseId, Formule f, Periodicite periodicite, DevisAbonnementService.Devis devis,
                                       MoyenPaiementAbonnement moyen, String reference, String note,
                                       BigDecimal montant) {
        PaiementAbonnement p = new PaiementAbonnement();
        p.setEntrepriseId(entrepriseId);
        p.setFormule(f);
        p.setFormuleNom(f.getNom());
        p.setPeriodicite(periodicite);
        p.setModules(String.join(",", devis.modules()));
        p.setDetail(devis.lignes().stream().map(l -> l.module() + "=" + l.prixMensuel().toPlainString())
                .collect(Collectors.joining(";")));
        p.setMontant(montant);
        p.setDevise(devis.devise());
        p.setMoyen(moyen);
        p.setReference(vide(reference));
        p.setNote(vide(note));
        p.setStatut(StatutPaiementAbonnement.EN_ATTENTE);
        return p;
    }

    PaiementAbonnement paiement(Long id) {
        return paiements.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Paiement", id));
    }

    PaiementAbonnement paiementDe(Long entrepriseId, Long id) {
        PaiementAbonnement p = paiement(id);
        if (!p.getEntrepriseId().equals(entrepriseId)) {
            throw ResourceNotFoundException.of("Paiement", id);
        }
        return p;
    }

    String nomEntreprise(Long id) {
        return entreprises.findById(id).map(Entreprise::getNom).orElse(null);
    }

    PaiementVue vue(PaiementAbonnement p, String nom) {
        return new PaiementVue(p.getId(), p.getEntrepriseId(), nom, p.getFormule().getId(), p.getFormuleNom(),
                p.getPeriodicite().name(), p.libelleDuree(),
                p.modulesListe().stream().map(Enum::name).toList(),
                p.detailPrix().entrySet().stream()
                        .map(e -> new DevisAbonnementService.Ligne(e.getKey().name(), e.getKey().getLibelle(), e.getValue())).toList(),
                p.getMontant(), p.getDevise(), p.getMoyen().name(), p.getMoyen().getLibelle(), p.getReference(),
                p.getNote(), p.getPreuveChemin() != null, p.getPreuveNom(), p.getStatut().name(), p.getMotifRejet(),
                p.isSaisiPlateforme(), p.getTraitePar(), p.getTraiteLe(), p.getPeriodeDebut(), p.getPeriodeFin(),
                p.getNumeroFacture(), p.getCreeLe(), p.getCreePar());
    }

    private static String vide(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.trim();
    }
}
