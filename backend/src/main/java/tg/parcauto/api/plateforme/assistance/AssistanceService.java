package tg.parcauto.api.plateforme.assistance;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.common.audit.JournalActiviteService;
import tg.parcauto.api.plateforme.entreprise.Entreprise;
import tg.parcauto.api.plateforme.entreprise.EntrepriseRepository;
import tg.parcauto.api.security.AuthController;
import tg.parcauto.api.security.SessionService;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.util.Map;

/**
 * Assistance : le super-administrateur entre dans l'espace d'une entreprise, et les deux journaux en gardent la trace.
 */
@Service
@RequiredArgsConstructor
public class AssistanceService {

    private final EntrepriseRepository entreprises;
    private final SessionService sessions;
    private final JournalActiviteService journal;

    public AuthController.LoginResponse ouvrir(Long id, String mode, String motifSaisi, UtilisateurPrincipal superAdmin) {
        Entreprise e = entreprises.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Entreprise", id));
        String motif = motifSaisi.trim();
        String libelleMode = "CONSULTATION".equals(mode) ? "consultation" : "intervention";
        journal.plateforme("ASSISTANCE_DEBUT", "Entreprise", e.getNom(), e.getId(),
                "Assistance (" + libelleMode + ") ouverte dans " + e.getNom() + " : " + motif, null,
                Map.of("mode", mode, "motif", motif));
        journal.administration(e.getId(), "ASSISTANCE_DEBUT", "Entreprise", e.getNom(), e.getId(),
                "L'assistance Nova (" + superAdmin.getNomComplet() + ") ouvre votre espace en " + libelleMode
                        + " : " + motif, null, Map.of("mode", mode, "motif", motif));
        return sessions.ouvrirAssistance(superAdmin, e.getId(), e.getNom(), mode);
    }

    public void terminer(UtilisateurPrincipal p) {
        if (p == null || !p.enAssistance()) {
            return;
        }
        journal.administration(p.getEntrepriseId(), "ASSISTANCE_FIN", "Entreprise", p.getEntrepriseNom(),
                p.getEntrepriseId(), p.getNomComplet() + " quitte votre espace", null, null);
    }
}
