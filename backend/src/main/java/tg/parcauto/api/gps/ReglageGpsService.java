package tg.parcauto.api.gps;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.audit.JournalActiviteService;
import tg.parcauto.api.finance.depense.ReglageParc;
import tg.parcauto.api.finance.depense.ReglageParcRepository;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

/**
 * Horaires de service de l'entreprise, pour l'alerte « Utilisation hors horaires ».
 * Ils sont gardes dans le reglage du parc ; sans ligne, 5 h - 21 h.
 */
@Service
@RequiredArgsConstructor
public class ReglageGpsService {

    private final ReglageParcRepository reglages;
    private final JournalActiviteService journal;

    /**
     * @param heureDebut debut du service (0-23)
     * @param heureFin   fin du service (0-23), exclue ; egale au debut : pas d'alerte
     */
    public record HorairesService(int heureDebut, int heureFin) {
    }

    @Transactional(readOnly = true)
    public HorairesService horaires() {
        return reglages.findFirstByOrderByIdAsc()
                .map(r -> new HorairesService(r.getGpsHeureDebutService(), r.getGpsHeureFinService()))
                .orElseGet(() -> new HorairesService(5, 21));
    }

    /** Horaires enregistres par entreprise, gardes quelques minutes : lus a chaque position recue. */
    private final java.util.concurrent.ConcurrentHashMap<Long, Object[]> cache = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long DUREE_CACHE_MS = 5 * 60_000;

    /**
     * Horaires enregistres de l'entreprise courante, vide sans reglage. Pour la
     * surveillance des positions : un acces a la base au plus toutes les 5 minutes
     * par entreprise, et aussitot apres une modification.
     */
    public java.util.Optional<HorairesService> horairesEnregistres() {
        Long entreprise = ContexteEntreprise.courante().orElse(null);
        if (entreprise == null) {
            return lire();
        }
        long maintenant = System.currentTimeMillis();
        Object[] entree = cache.compute(entreprise, (cle, avant) ->
                avant != null && maintenant - (long) avant[0] < DUREE_CACHE_MS ? avant : new Object[]{maintenant, lire()});
        @SuppressWarnings("unchecked")
        java.util.Optional<HorairesService> horaires = (java.util.Optional<HorairesService>) entree[1];
        return horaires;
    }

    private java.util.Optional<HorairesService> lire() {
        return reglages.findFirstByOrderByIdAsc()
                .map(r -> new HorairesService(r.getGpsHeureDebutService(), r.getGpsHeureFinService()));
    }

    @Transactional
    public HorairesService modifier(HorairesService h) {
        if (h == null || h.heureDebut() < 0 || h.heureDebut() > 23 || h.heureFin() < 0 || h.heureFin() > 23) {
            throw new BusinessException("Les heures de service vont de 0 a 23");
        }
        ReglageParc reglage = reglages.findFirstByOrderByIdAsc().orElseGet(ReglageParc::new);
        String avant = reglage.getId() == null ? "5h-21h"
                : reglage.getGpsHeureDebutService() + "h-" + reglage.getGpsHeureFinService() + "h";
        reglage.setGpsHeureDebutService(h.heureDebut());
        reglage.setGpsHeureFinService(h.heureFin());
        reglages.save(reglage);
        cache.remove(ContexteEntreprise.exiger());
        String apres = h.heureDebut() == h.heureFin() ? "desactivee" : h.heureDebut() + "h-" + h.heureFin() + "h";
        journal.administration(ContexteEntreprise.exiger(), "REGLAGE_GPS", "ReglageParc", "Horaires de service",
                reglage.getId(), "Horaires de service GPS : " + avant + " -> " + apres, null, null);
        return horaires();
    }
}
