package tg.parcauto.api.marketplace.paiement;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.marketplace.CommandeEnLigne;
import tg.parcauto.api.plateforme.abonnement.paygate.PaiementEnLigneService;
import tg.parcauto.api.plateforme.abonnement.paygate.PayGateClient;

import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * Paiement des commandes par PayGate Global (Flooz, T-Money), active par
 * {@code parcauto.paiement.fournisseur=paygate}. Ici, seul l'identifiant {@code MKT...} est tire :
 * la demande part chez PayGate apres l'enregistrement de la commande ({@link PayGateCommandes}),
 * pour ne pas tenir de transaction pendant l'appel ni faire payer une commande non enregistree.
 */
@Component
@ConditionalOnProperty(name = "parcauto.paiement.fournisseur", havingValue = "paygate")
public class PaiementPayGate implements FournisseurPaiement {

    public static final String PREFIXE = "MKT";

    private final PayGateClient payGate;
    private final SecureRandom hasard = new SecureRandom();

    public PaiementPayGate(PayGateClient payGate) {
        this.payGate = payGate;
    }

    @Override
    public String code() {
        return "paygate";
    }

    @Override
    public boolean actif() {
        return payGate.actif();
    }

    @Override
    public Initiation initier(CommandeEnLigne commande) {
        if (!payGate.actif()) {
            throw new BusinessException("Le paiement en ligne n'est pas disponible pour le moment");
        }
        String reseau = commande.getReseauPaiement();
        if (!PayGateClient.FLOOZ.equals(reseau) && !PayGateClient.TMONEY.equals(reseau)) {
            throw new BusinessException("Choisissez Flooz ou T-Money pour payer");
        }
        commande.setTelephonePaiement(PaiementEnLigneService.telephone(commande.getTelephonePaiement()));
        if (commande.getTotal() == null || commande.getTotal().signum() <= 0
                || commande.getTotal().stripTrailingZeros().scale() > 0) {
            throw new BusinessException("Montant de la commande invalide pour le paiement mobile money");
        }
        byte[] id = new byte[12];
        hasard.nextBytes(id);
        return new Initiation(PREFIXE + HexFormat.of().withUpperCase().formatHex(id), null);
    }
}
