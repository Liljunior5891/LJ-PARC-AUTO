package tg.parcauto.api.presence;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

/**
 * Code d'appairage d'une borne : cherche dans toutes les entreprises, puis echange contre le jeton de la borne.
 */
@Service
@RequiredArgsConstructor
public class AppairageBorneService {

    private final JdbcTemplate jdbc;
    private final ModuleService modules;
    private final AffichageBorneService affichagesBorne;
    private final SecuritePresence securite;

    /** Codes d'appairage expires : effaces, pour liberer l'index unique et ne rien laisser a deviner. */
    @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 3_600_000, initialDelay = 300_000)
    public void purgerCodesExpires() {
        jdbc.update("update pres_borne set code_appairage = null, code_expire_le = null"
                + " where code_appairage is not null and code_expire_le < now()");
    }

    public AffichageBorneService.Appairage appairer(String saisi, String adresse) {
        String appareil = "appairage:" + adresse;
        long essai = securite.reserverEssai(appareil);
        // Compteur global des essais d'appairage : une enumeration repartie sur plusieurs adresses
        // s'arrete aussi (les codes en attente sont cherches dans toutes les entreprises).
        long essaiGlobal = securite.reserverEssaiEntreprise(0L);
        String code = saisi == null ? "" : saisi.trim();
        List<long[]> trouvees = code.matches("\\d{6}")
                ? jdbc.query("select id, entreprise_id from pres_borne where code_appairage = ? and code_expire_le > ? and actif",
                (rs, i) -> new long[]{rs.getLong(1), rs.getLong(2)}, code, Timestamp.from(Instant.now()))
                : List.of();
        if (trouvees.isEmpty()) {
            throw new BusinessException("Code inconnu ou expire : demandez un nouveau code au gerant");
        }
        try {
            ContexteEntreprise.definir(trouvees.get(0)[1]);
            if (!modules.estActif(trouvees.get(0)[1], ModuleApplicatif.PRESENCE)) {
                throw new BusinessException("Le module Gestion de presence n'est pas active pour cette entreprise");
            }
            securite.reussi(appareil, essai);
            securite.reussi("entreprise:0", essaiGlobal);
            return affichagesBorne.appairer(trouvees.get(0)[0]);
        } finally {
            ContexteEntreprise.effacer();
        }
    }
}
