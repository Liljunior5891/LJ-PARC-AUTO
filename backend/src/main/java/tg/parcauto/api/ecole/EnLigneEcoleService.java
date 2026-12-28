package tg.parcauto.api.ecole;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.plateforme.abonnement.paygate.PayGateClient;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * Paiement de la scolarite par le parent, ecrit en transactions courtes : la
 * demande PayGate part entre elles ({@link PaiementEcolePayGate}). L'argent arrive
 * chez Nova, qui le reverse a l'ecole a sa demande (ReversementService).
 */
@Service
@RequiredArgsConstructor
@Transactional
public class EnLigneEcoleService {

    static final String ATTENTE = "ATTENTE";
    private static final BigDecimal MINIMUM = new BigDecimal("100");

    private final PaiementEcoleEnLigneRepository demandes;
    private final InscriptionEcoleRepository inscriptions;
    private final EnfantsParentService enfantsParent;
    private final ScolariteService scolarite;
    private final ReglagesEcoleService reglages;
    private final PayGateClient payGate;
    private final SecureRandom hasard = new SecureRandom();

    public record Demande(@NotNull Long inscriptionId, @NotNull @Positive BigDecimal montant,
                          @NotNull @Pattern(regexp = "^(FLOOZ|TMONEY)$") String reseau, @NotNull @Size(max = 30) String telephone) {
    }

    public record Etat(String identifiant, String statut, BigDecimal montant, String message) {
    }

    record Preparee(String identifiant, long montant, String telephone, String reseau, String description) {
    }

    Preparee preparer(Long parentId, Long eleveId, Demande d) {
        if (!reglages.reglage().isPaiementEnLigne() || !payGate.actif()) {
            throw new BusinessException("Le paiement en ligne n'est pas ouvert : payez au secretariat de l'ecole");
        }
        EnfantsParentService.Profil parent = enfantsParent.exigerEnfant(parentId, eleveId);
        // Inscription verrouillee : deux demandes simultanees ne partent pas ensemble.
        InscriptionEcole i = inscriptions.verrouiller(d.inscriptionId()).filter(x -> x.getEleveId().equals(eleveId))
                .orElseThrow(() -> new ResourceNotFoundException("Inscription introuvable"));
        if (d.montant().stripTrailingZeros().scale() > 0 || d.montant().compareTo(MINIMUM) < 0) {
            throw new BusinessException("Indiquez un montant en francs entiers, 100 F au moins");
        }
        ScolariteService.InscriptionVue v = scolarite.inscription(i.getId());
        if (!"ACTIVE".equals(i.getStatut()) || d.montant().compareTo(v.situation().reste()) > 0) {
            throw new BusinessException("Le montant depasse le reste a payer (" + ScolariteService.montant(v.situation().reste()) + " F)");
        }
        if (demandes.existsByInscriptionIdAndStatut(i.getId(), ATTENTE)) {
            throw new BusinessException("Un paiement est deja en cours : validez-le sur votre telephone, ou patientez qu'il expire");
        }
        String telephone = ParentEleve.normaliser(d.telephone());
        if (telephone == null || !telephone.matches("^[279]\\d{7}$")) {
            throw new BusinessException("Numero mobile money invalide : 8 chiffres commencant par 2, 7 ou 9");
        }
        byte[] id = new byte[12];
        hasard.nextBytes(id);
        PaiementEcoleEnLigne x = new PaiementEcoleEnLigne();
        x.setIdentifiant("ECO" + HexFormat.of().withUpperCase().formatHex(id));
        x.setInscriptionId(i.getId());
        x.setParentId(parentId);
        x.setPayeur(parent.nom() == null ? parent.telephone() : parent.nom());
        x.setMontant(d.montant());
        x.setTelephone(telephone);
        x.setReseau(d.reseau());
        demandes.save(x);
        return new Preparee(x.getIdentifiant(), d.montant().longValueExact(), telephone, d.reseau(), "Scolarite " + i.getNumero());
    }

    /** Etat rapporte par PayGate : paye, l'encaissement est cree une seule fois, meme apres une expiration. */
    public void appliquer(String identifiant, int statutPayGate, String reference) {
        PaiementEcoleEnLigne x = demandes.verrouiller(identifiant).orElse(null);
        if (x == null || "PAYE".equals(x.getStatut())) {
            return;
        }
        if (statutPayGate == PayGateClient.PAYE) {
            x.setPaiementId(scolarite.encaisserEnLigne(x.getInscriptionId(), x.getMontant(),
                    reference == null ? "PayGate" : "PayGate " + reference, x.getPayeur()));
            x.setStatut("PAYE");
        } else if (statutPayGate == PayGateClient.EXPIRE || statutPayGate == PayGateClient.ANNULE) {
            x.setStatut("ECHOUE");
        }
    }

    public void echouer(String identifiant) {
        demandes.verrouiller(identifiant).filter(x -> ATTENTE.equals(x.getStatut())).ifPresent(x -> x.setStatut("ECHOUE"));
    }

    @Transactional(readOnly = true)
    public Etat etat(Long parentId, String identifiant) {
        PaiementEcoleEnLigne x = demandes.findByIdentifiant(identifiant).filter(p -> parentId.equals(p.getParentId()))
                .orElseThrow(() -> new ResourceNotFoundException("Paiement introuvable"));
        return new Etat(x.getIdentifiant(), x.getStatut(), x.getMontant(), switch (x.getStatut()) {
            case "PAYE" -> "Paiement recu. Merci !";
            case "ECHOUE" -> "Le paiement n'a pas abouti : vous pouvez reessayer.";
            default -> "Validez le paiement sur votre telephone avec votre code secret.";
        });
    }
}
