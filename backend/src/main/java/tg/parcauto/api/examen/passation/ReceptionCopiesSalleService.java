package tg.parcauto.api.examen.passation;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.util.List;

/**
 * Copies envoyees par un kit de salle, qui n'a pas de compte : l'entreprise se deduit de l'examen,
 * puis le jeton de salle est verifie avec elle.
 */
@Service
@RequiredArgsConstructor
public class ReceptionCopiesSalleService {

    private final SalleExamenService salle;
    private final JdbcTemplate jdbc;

    public List<HorsLigneService.ResultatImport> recevoir(Long id, String jeton, SalleExamenService.EnvoiSalle envoi) {
        List<Long> entreprise = jdbc.queryForList("select entreprise_id from exa_examen where id = ?", Long.class, id);
        if (entreprise.isEmpty()) {
            throw new ResourceNotFoundException("Examen introuvable");
        }
        return ContexteEntreprise.pourEntreprise(entreprise.get(0), () -> salle.recevoir(id, jeton, envoi));
    }
}
