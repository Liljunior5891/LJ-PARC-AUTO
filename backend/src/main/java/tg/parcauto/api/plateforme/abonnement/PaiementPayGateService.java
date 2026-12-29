package tg.parcauto.api.plateforme.abonnement;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Etat des paiements d'abonnement passes par PayGate. Les echanges avec PayGate se font
 * hors transaction, dans PaiementEnLigneService.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PaiementPayGateService {

    /** Plus haut montant envoye en une fois a PayGate (plafond des portefeuilles mobile money). */
    static final long MONTANT_MAX_EN_LIGNE = 1_000_000;

    private final tg.parcauto.api.common.audit.JournalActiviteService journal;
    private final PaiementAbonnementRepository paiements;
    private final DevisAbonnementService devisAbonnement;
    private final FormuleService formulesAbonnement;
    private final PaiementAbonnementService paiementsAbonnement;
    private final PeriodeAbonnementService periodes;

    /** Paiement en ligne : la formule choisie, et le telephone mobile money qui paie. */
    public record DemandeEnLigne(@NotNull Long formuleId, @NotNull Periodicite periodicite,
                                 List<ModuleApplicatif> modules,
                                 @NotNull @jakarta.validation.constraints.Pattern(regexp = "^(FLOOZ|TMONEY)$") String reseau,
                                 @NotNull @Size(max = 20) String telephone) {
    }

    /**
     * Prepare un paiement en ligne : meme devis qu'une declaration, enregistre en attente avec
     * un identifiant aleatoire. La demande part ensuite chez PayGate, hors de cette transaction.
     */
    public PaiementAbonnement preparerPaiementEnLigne(Long entrepriseId, DemandeEnLigne d, String telephone) {
        if (paiements.existsByEntrepriseIdAndStatut(entrepriseId, StatutPaiementAbonnement.EN_ATTENTE)) {
            throw new BusinessException("Un paiement attend deja sa confirmation : patientez ou annulez-le");
        }
        Formule f = formulesAbonnement.formuleOuverte(d.formuleId());
        DevisAbonnementService.Devis devis = devisAbonnement.devis(f, d.periodicite(), d.modules());
        BigDecimal montant = devis.montant();
        if (montant.signum() <= 0) {
            throw new BusinessException("Le montant a payer est nul : choisissez des modules tarifes");
        }
        if (montant.stripTrailingZeros().scale() > 0 || montant.compareTo(BigDecimal.valueOf(MONTANT_MAX_EN_LIGNE)) > 0) {
            throw new BusinessException("Ce montant ne peut pas etre paye en ligne en une fois : choisissez une"
                    + " periode plus courte ou declarez un virement");
        }
        PaiementAbonnement p = paiementsAbonnement.nouveauPaiement(entrepriseId, f, d.periodicite(), devis, MoyenPaiementAbonnement.PAYGATE,
                null, null, montant);
        String identifiant = "ABO" + java.util.HexFormat.of().formatHex(aleatoire(12)).toUpperCase();
        p.setPaygateIdentifiant(identifiant);
        p.setReference(identifiant);
        p.setPaygateReseau(d.reseau());
        p.setPaygateTelephone(telephone);
        return paiements.saveAndFlush(p);
    }

    /** PayGate a enregistre la demande : le client la valide maintenant sur son telephone. */
    public PaiementAbonnementService.PaiementVue demandeEnvoyee(Long id, String txReference) {
        PaiementAbonnement p = paiementsAbonnement.paiement(id);
        p.setPaygateTxReference(txReference);
        return paiementsAbonnement.vue(p, paiementsAbonnement.nomEntreprise(p.getEntrepriseId()));
    }

    /** PayGate a refuse la demande : le paiement est rejete, l'entreprise peut recommencer. */
    public void demandeRefusee(Long id, String motif) {
        PaiementAbonnement p = paiementsAbonnement.paiement(id);
        p.setStatut(StatutPaiementAbonnement.REJETE);
        p.setMotifRejet(motif);
        p.setTraitePar("PayGate");
        p.setTraiteLe(Instant.now());
    }

    /** Demande dont PayGate n'a aucune trace. Un debit tardif la valide encore, comme tout paiement rejete par PayGate. */
    public void cloreSansTrace(String identifiant) {
        paiements.verrouillerPayGate(identifiant)
                .filter(p -> p.getStatut() == StatutPaiementAbonnement.EN_ATTENTE && p.getPaygateTxReference() == null)
                .ifPresent(p -> demandeRefusee(p.getId(), "PayGate n'a pas recu la demande : recommencez"));
    }

    /**
     * Applique l'etat verifie aupres de PayGate (jamais celui d'un rappel non signe).
     * Paye : l'abonnement s'ouvre comme apres une validation du super-administrateur.
     * Un paiement rejete puis confirme paye (debit tardif) est quand meme valide : l'argent est recu.
     */
    public PaiementAbonnementService.PaiementVue appliquerEtatPayGate(String identifiant,
                                                                      tg.parcauto.api.plateforme.abonnement.paygate.PayGateClient.Etat etat) {
        PaiementAbonnement p = paiements.verrouillerPayGate(identifiant)
                .orElseThrow(() -> new ResourceNotFoundException("Paiement en ligne introuvable"));
        p.setPaygateVerifieLe(Instant.now());
        if (etat.txReference() != null && p.getPaygateTxReference() == null) {
            p.setPaygateTxReference(etat.txReference());
        }
        boolean traitable = p.getStatut() == StatutPaiementAbonnement.EN_ATTENTE
                || (p.getStatut() == StatutPaiementAbonnement.REJETE && "PayGate".equals(p.getTraitePar()));
        if (!traitable) {
            return paiementsAbonnement.vue(p, paiementsAbonnement.nomEntreprise(p.getEntrepriseId()));
        }
        switch (etat.statut()) {
            case tg.parcauto.api.plateforme.abonnement.paygate.PayGateClient.PAYE -> {
                p.setPaygateReferencePaiement(etat.referencePaiement());
                p.setMotifRejet(null);
                periodes.appliquer(p, "PayGate (paiement en ligne)");
                journal.plateforme("PAIEMENT_EN_LIGNE", "PaiementAbonnement", p.getNumeroFacture(), p.getId(),
                        "Paiement en ligne " + identifiant + " confirme par PayGate ("
                                + p.getMontant().toPlainString() + " " + p.getDevise() + ")", null, null);
            }
            case tg.parcauto.api.plateforme.abonnement.paygate.PayGateClient.EXPIRE,
                 tg.parcauto.api.plateforme.abonnement.paygate.PayGateClient.ANNULE -> {
                if (p.getStatut() == StatutPaiementAbonnement.EN_ATTENTE) {
                    p.setStatut(StatutPaiementAbonnement.REJETE);
                    p.setMotifRejet(etat.statut() == tg.parcauto.api.plateforme.abonnement.paygate.PayGateClient.EXPIRE
                            ? "Paiement non valide a temps sur le telephone (expire)" : "Paiement annule");
                    p.setTraitePar("PayGate");
                    p.setTraiteLe(Instant.now());
                }
            }
            default -> {
                // En cours : rien a faire, la verification reprendra.
            }
        }
        return paiementsAbonnement.vue(p, paiementsAbonnement.nomEntreprise(p.getEntrepriseId()));
    }

    /** Paiement en ligne de l'entreprise, pour verifier son etat depuis l'ecran. */
    @Transactional(readOnly = true)
    public PaiementAbonnement paiementEnLigneDe(Long entrepriseId, Long id) {
        PaiementAbonnement p = paiementsAbonnement.paiementDe(entrepriseId, id);
        if (p.getMoyen() != MoyenPaiementAbonnement.PAYGATE || p.getPaygateIdentifiant() == null) {
            throw new BusinessException("Ce paiement n'a pas ete fait en ligne");
        }
        return p;
    }

    private static byte[] aleatoire(int octets) {
        byte[] b = new byte[octets];
        new java.security.SecureRandom().nextBytes(b);
        return b;
    }
}
