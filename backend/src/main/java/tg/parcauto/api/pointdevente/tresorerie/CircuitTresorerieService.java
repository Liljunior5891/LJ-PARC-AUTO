package tg.parcauto.api.pointdevente.tresorerie;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * Ce que le circuit de caisse attend encore : demandes a valider, et ce qui empeche de l'arreter.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CircuitTresorerieService implements ReglagePdvService.ControleOptions {

    private final RemiseCaisseRepository remises;
    private final DegagementCoffreRepository degagements;
    private final tg.parcauto.api.pointdevente.caisse.SessionCaisseRepository sessions;
    private final ReglagePdvService reglages;
    private final CoffreService soldesCoffre;

    public record Refus(@NotBlank @Size(max = 2000) String motif) {
    }

    /** Compteurs des validations en attente, pour les pastilles du menu. */
    public record EnAttente(long remises, long degagements) {
    }

    @Transactional(readOnly = true)
    public EnAttente enAttente() {
        if (!reglages.lire().circuitCaisseActif()) {
            return new EnAttente(0, 0);
        }
        return new EnAttente(remises.countByStatut(RemiseCaisse.Statut.EN_ATTENTE) + sessions.countByRecetteAVerserNotNull(),
                degagements.countByStatut(DegagementCoffre.Statut.EN_ATTENTE));
    }

    @Override
    @Transactional(readOnly = true)
    public String blocageArretCircuit() {
        if (remises.countByStatut(RemiseCaisse.Statut.EN_ATTENTE) > 0) {
            return "des remises attendent la validation du gerant";
        }
        if (sessions.countByRecetteAVerserNotNull() > 0) {
            return "la recette de caisses fermees reste a verser (Remises et coffre)";
        }
        if (degagements.countByStatut(DegagementCoffre.Statut.EN_ATTENTE) > 0) {
            return "des degagements attendent la validation de l'administrateur";
        }
        for (Object[] g : soldesCoffre.gerants()) {
            if (soldesCoffre.solde((Long) g[0]).signum() != 0) {
                return "le coffre de " + g[1] + " n'est pas vide (" + entier(soldesCoffre.solde((Long) g[0])) + " F) : degagez-le d'abord";
            }
        }
        return null;
    }

    private static String entier(BigDecimal v) {
        return String.format(Locale.FRANCE, "%,d", v.setScale(0, RoundingMode.HALF_UP).longValue()).replace(' ', ' ');
    }
}
