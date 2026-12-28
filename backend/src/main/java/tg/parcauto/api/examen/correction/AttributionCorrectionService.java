package tg.parcauto.api.examen.correction;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.PerimetreExamen;
import tg.parcauto.api.examen.epreuve.Examen;
import tg.parcauto.api.examen.epreuve.ExamenService;
import tg.parcauto.api.examen.passation.Copie;
import tg.parcauto.api.examen.passation.CopieRepository;
import tg.parcauto.api.examen.passation.EtatCorrection;
import tg.parcauto.api.examen.passation.StatutCopie;

import java.util.List;

/**
 * Qui corrige quelle copie, et a quel tour : premiere, seconde correction ou arbitrage.
 * <p>
 * <ul>
 *   <li>Correction simple : un correcteur (tour 1) note chaque question ; la
 *       note tombe quand il termine.</li>
 *   <li>Double correction : deux correcteurs differents (tours 1 et 2), sans voir
 *       les points l'un de l'autre. Si leurs notes s'ecartent de plus que
 *       l'ecart permis, la copie part en arbitrage (tour 3, prof ou
 *       administrateur) ; sinon chaque question recoit la moyenne des deux.</li>
 *   <li>Anonymat : jusqu'a la publication, les ecrans de correction ne montrent
 *       que le numero tire au hasard pour la copie.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Transactional
public class AttributionCorrectionService {

    private final CopieRepository copies;
    private final ExamenService fichesExamen;
    private final PerimetreExamen perimetre;

    /** Tour attribue a l'utilisateur sur une copie, ou la raison pour laquelle il ne peut que la lire. */
    record Choix(int tour, String lectureSeule) {
    }

    /**
     * Tour de l'utilisateur sur la copie. En double correction, les tours 1 et 2
     * vont a deux personnes differentes ; l'arbitre prend le tour 3 des que les
     * deux sont termines (ou pour reprendre une copie deja corrigee).
     */
    static Choix choisir(Examen x, Copie c, List<Correction> cs, Long utilisateurId, boolean arbitre) {
        Correction t1 = tour(cs, 1);
        Correction t2 = tour(cs, 2);
        if (!x.isDoubleCorrection()) {
            if (t1 != null && t1.isTerminee() && !t1.getCorrecteurId().equals(utilisateurId) && !arbitre) {
                return new Choix(1, "Copie deja corrigee par un autre correcteur");
            }
            return new Choix(1, null);
        }
        EtatCorrection etat = c.getEtatCorrection();
        if (etat == EtatCorrection.ARBITRAGE || etat == EtatCorrection.CORRIGEE) {
            if (arbitre) {
                return new Choix(3, null);
            }
            if (etat == EtatCorrection.ARBITRAGE) {
                return new Choix(mienne(t1, t2, utilisateurId), "Copie en arbitrage : le prof ou l'administrateur tranche");
            }
            return new Choix(mienne(t1, t2, utilisateurId), "Copie deja corrigee");
        }
        if (t1 != null && t1.getCorrecteurId().equals(utilisateurId)) {
            return new Choix(1, null);
        }
        if (t2 != null && t2.getCorrecteurId().equals(utilisateurId)) {
            return new Choix(2, null);
        }
        if (t1 == null) {
            return new Choix(1, null);
        }
        if (t2 == null) {
            return new Choix(2, null);
        }
        return new Choix(arbitre ? 3 : 1, "Cette copie a deja ses deux correcteurs");
    }

    private static int mienne(Correction t1, Correction t2, Long utilisateurId) {
        if (t2 != null && t2.getCorrecteurId().equals(utilisateurId)) {
            return 2;
        }
        return 1;
    }

    Examen corrigeable(Long examenId, PerimetreExamen.Perimetre pe, Long utilisateurId) {
        Examen x = fichesExamen.examen(examenId);
        if (!perimetre.peutCorriger(pe, x, utilisateurId)) {
            throw new AccessDeniedException("Vous ne corrigez pas cet examen");
        }
        return x;
    }

    void exigerArbitre(PerimetreExamen.Perimetre pe, Examen x, Long utilisateurId) {
        if (!perimetre.arbitre(pe, x, utilisateurId)) {
            throw new AccessDeniedException("Reserve au prof de l'examen et a l'administrateur");
        }
    }

    Copie copieRemise(Long copieId) {
        Copie c = copies.findById(copieId).orElseThrow(() -> ResourceNotFoundException.of("Copie", copieId));
        if (c.getStatut() != StatutCopie.REMISE || c.getEtatCorrection() == null) {
            throw new BusinessException("Cette copie n'est pas encore remise");
        }
        return c;
    }

    static Correction tour(List<Correction> cs, int tour) {
        return cs.stream().filter(k -> k.getTour() == tour).findFirst().orElse(null);
    }
}
