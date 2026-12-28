package tg.parcauto.api.security;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "Authentification")
public class AuthController {

    private final ConnexionService connexions;
    private final SessionService sessionService;
    private final UtilisateurService comptes;

    public record LoginRequest(
            @NotBlank @Email @jakarta.validation.constraints.Size(max = 254) String email,
            // BCrypt ne lit que 72 octets : au-dela, deux mots de passe differents seraient egaux.
            @NotBlank @jakarta.validation.constraints.Size(max = 72) String motDePasse) {
    }

    /**
     * Profil connecte. Les modules actives de l'entreprise y figurent pour que
     * l'interface n'affiche que les espaces auxquels l'entreprise a souscrit.
     */
    public record UtilisateurCourant(
            Long id, String email, String nomComplet, Long chauffeurId, List<String> roles,
            Long entrepriseId, String entrepriseNom, List<String> modules,
            /** Type d'activite des modules qui se declinent, par code de module. */
            Map<String, String> variantes,
            /** Mot de passe provisoire : l'interface ouvre « Mon compte » pour le changer. */
            boolean motDePasseAChanger,
            /** Double authentification active sur ce compte. */
            boolean deuxFacteursActif,
            /** Super-administrateur sans double authentification : il doit l'activer avant tout. */
            boolean deuxFacteursAActiver,
            /** Assistance du super-administrateur : CONSULTATION ou INTERVENTION ; nul sinon. */
            String assistance) {
    }

    /**
     * Reponse de connexion. Avec la double authentification, la premiere etape ne renvoie
     * que {@code jetonDeuxFacteurs} : la session s'ouvre avec le code (POST /deux-facteurs).
     */
    public record LoginResponse(String token, long expiresIn, UtilisateurCourant utilisateur, String jetonDeuxFacteurs) {
        public LoginResponse(String token, long expiresIn, UtilisateurCourant utilisateur) {
            this(token, expiresIn, utilisateur, null);
        }
    }

    public record CodeDeuxFacteurs(@NotBlank @jakarta.validation.constraints.Size(max = 2000) String jeton,
                                   @NotBlank @jakarta.validation.constraints.Size(max = 20) String code) {
    }

    @PostMapping("/login")
    @Operation(summary = "Authentifie un utilisateur et retourne un jeton JWT")
    public LoginResponse login(@Valid @RequestBody LoginRequest request,
                               jakarta.servlet.http.HttpServletRequest http) {
        return connexions.ouvrir(request.email(), request.motDePasse(), http.getRemoteAddr());
    }

    /** Seconde etape de la connexion : le code de l'application d'authentification (ou un code de secours). */
    @PostMapping("/deux-facteurs")
    @Operation(summary = "Ouvre la session avec le code de double authentification")
    public LoginResponse deuxFacteurs(@Valid @RequestBody CodeDeuxFacteurs demande) {
        return connexions.confirmer(demande.jeton(), demande.code());
    }

    /**
     * Deconnexion : invalide cote serveur tous les jetons du compte (un jeton
     * copie avant la deconnexion sur un poste partage ne rouvre plus rien).
     */
    @PostMapping("/logout")
    @Operation(summary = "Ferme la session : les jetons deja emis pour ce compte ne sont plus acceptes")
    public void logout(@AuthenticationPrincipal UtilisateurPrincipal principal) {
        if (principal != null) {
            comptes.deconnecter(principal.getId());
        }
    }

    @GetMapping("/moi")
    @Operation(summary = "Retourne le profil de l'utilisateur connecte et les modules de son entreprise")
    public UtilisateurCourant moi(@AuthenticationPrincipal UtilisateurPrincipal principal) {
        return sessionService.profil(principal);
    }
}
