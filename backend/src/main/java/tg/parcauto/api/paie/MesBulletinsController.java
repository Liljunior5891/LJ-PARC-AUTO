package tg.parcauto.api.paie;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.util.List;

/**
 * Bulletins de l'employe connecte, quel que soit son profil (caissier,
 * chauffeur...) : le module doit etre actif, mais aucun profil n'est exige.
 * Il ne lit que les bulletins valides de la fiche reliee a son compte.
 */
@RestController
@RequestMapping("/api/paie/moi")
@RequiredArgsConstructor
@ModuleRequis(value = ModuleApplicatif.PAIE, publique = true)
@PreAuthorize("isAuthenticated()")
@Tag(name = "Paie et RH - mes bulletins")
public class MesBulletinsController {

    private final BulletinPaieService bulletins;

    @GetMapping("/bulletins")
    public List<BulletinPaieService.BulletinReponse> mesBulletins(@AuthenticationPrincipal UtilisateurPrincipal p) {
        return bulletins.mesBulletins(p);
    }
}
