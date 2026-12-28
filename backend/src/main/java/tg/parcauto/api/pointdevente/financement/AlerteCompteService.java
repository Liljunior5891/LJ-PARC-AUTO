package tg.parcauto.api.pointdevente.financement;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Comptes de produits finances a decouvert, pour les notifications.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class AlerteCompteService {

    private static final long ALERTES_VALIDITE_MS = 60 * 1000L;

    private final CompteSpecialRepository comptes;
    private final ReglagePdvService reglages;
    private final Map<Long, Map.Entry<Long, List<Alerte>>> alertesEnCache = new java.util.concurrent.ConcurrentHashMap<>();
    private final CalculCompteSpecialService calculs;

    /** Les alertes de decouvert seront recalculees (apport enregistre ou annule). */
    public void oublierAlertes() {
        alertesEnCache.remove(ContexteEntreprise.exiger());
    }

    /** Compte dont le solde est negatif : l'entreprise lui avance de l'argent. */
    public record Alerte(Long compteId, String nom, BigDecimal solde, Instant depuis) {
    }

    /**
     * Comptes a decouvert, pour les notifications de l'administrateur et du gerant.
     * Le calcul relit ventes et stock : il est garde une minute par entreprise.
     */
    @Transactional(readOnly = true)
    public List<Alerte> alertes() {
        Long entreprise = ContexteEntreprise.exiger();
        long maintenant = System.currentTimeMillis();
        Map.Entry<Long, List<Alerte>> cache = alertesEnCache.get(entreprise);
        if (cache != null && maintenant - cache.getKey() < ALERTES_VALIDITE_MS) {
            return cache.getValue();
        }
        List<Alerte> resultat = new ArrayList<>();
        if (reglages.lire().associesActif()) {
            List<CompteSpecial> actifs = comptes.findAllByOrderByNomAsc().stream().filter(CompteSpecial::isActif).toList();
            if (!actifs.isEmpty()) {
                CalculCompteSpecialService.Contexte ctx = calculs.contexte();
                for (CompteSpecial c : actifs) {
                    CalculCompteSpecialService.Calcul calcul = calculs.calculer(c, ctx);
                    if (calcul.situation().solde().signum() < 0) {
                        // Depuis le dernier passage du solde sous zero (releve du plus recent au plus ancien).
                        Instant depuis = null;
                        for (CalculCompteSpecialService.Mouvement m : calcul.releve()) {
                            if (m.solde().signum() >= 0) {
                                break;
                            }
                            depuis = m.date();
                        }
                        resultat.add(new Alerte(c.getId(), c.getNom(), calcul.situation().solde(), depuis));
                    }
                }
            }
        }
        alertesEnCache.put(entreprise, Map.entry(maintenant, List.copyOf(resultat)));
        return resultat;
    }
}
