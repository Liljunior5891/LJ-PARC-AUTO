package tg.parcauto.api.security;

import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

/**
 * Connexion : mot de passe, limite des essais, puis code de double authentification s'il est actif.
 */
@Service
@RequiredArgsConstructor
public class ConnexionService {

    private final AuthenticationManager authenticationManager;
    private final SessionService sessionService;
    private final tg.parcauto.api.common.audit.JournalActiviteService journal;
    private final UtilisateurRepository utilisateurs;
    private final PinService pinService;
    private final tg.parcauto.api.common.LimiteurRequetes limiteur;
    private final JwtService jwtService;
    private final UtilisateurDetailsService utilisateurDetails;
    private final DeuxFacteursService deuxFacteurs;

    /** Echecs de connexion toleres avant blocage temporaire, par adresse IP et par compte. */
    private static final int ECHECS_MAX_IP = 20;
    private static final int ECHECS_MAX_COMPTE = 5;
    private static final java.time.Duration FENETRE_ECHECS = java.time.Duration.ofMinutes(15);
    private static final String TROP_D_ESSAIS = "Trop de tentatives de connexion. Reessayez dans quelques minutes.";

    public AuthController.LoginResponse ouvrir(String email, String motDePasse, String adresse) {
        String cleIp = "login-ip:" + adresse;
        String cleCompte = "login-compte:" + email.trim().toLowerCase(java.util.Locale.ROOT);
        // Bloque avant toute verification du mot de passe : ni essai, ni ligne de journal.
        limiteur.verifier(cleIp, ECHECS_MAX_IP, FENETRE_ECHECS, TROP_D_ESSAIS);
        limiteur.verifier(cleCompte, ECHECS_MAX_COMPTE, FENETRE_ECHECS, TROP_D_ESSAIS);
        if (motDePasse.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            limiteur.noter(cleIp);
            throw new org.springframework.security.authentication.BadCredentialsException("Identifiants invalides");
        }
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(email, motDePasse));
        } catch (org.springframework.security.core.AuthenticationException e) {
            limiteur.noter(cleIp);
            limiteur.noter(cleCompte);
            // Journal d'audit de l'entreprise du compte vise, s'il existe.
            // Compte du super-admin : journal general de la plateforme (entreprise vide).
            utilisateurs.findByEmailIgnoreCase(email)
                    .ifPresent(u -> journal.echecConnexion(u.getEntrepriseId(), u.getId(), u.nomComplet(),
                            e instanceof org.springframework.security.authentication.DisabledException ? "compte desactive" : "mot de passe incorrect"));
            throw e;
        }
        UtilisateurPrincipal principal = (UtilisateurPrincipal) authentication.getPrincipal();
        limiteur.oublier(cleCompte);
        if (principal.isDeuxFacteursActif()) {
            // Mot de passe bon : la session ne s'ouvre qu'avec le code de l'application.
            return new AuthController.LoginResponse(null, 0, null, jwtService.genererJetonDeuxFacteurs(principal));
        }
        // Le mot de passe prouve l'identite : le PIN bloque par trop d'essais se debloque.
        pinService.debloquer(principal.getId());
        AuthController.LoginResponse reponse = sessionService.ouvrir(principal);
        journal.connexion(principal);
        return reponse;
    }

    /** Seconde etape de la connexion : le code de l'application d'authentification (ou un code de secours). */
    public AuthController.LoginResponse confirmer(String jeton, String code) {
        io.jsonwebtoken.Claims claims;
        try {
            claims = jwtService.lireJetonDeuxFacteurs(jeton);
        } catch (RuntimeException e) {
            throw new org.springframework.security.authentication.BadCredentialsException(
                    "Delai depasse : reconnectez-vous avec votre mot de passe");
        }
        UtilisateurPrincipal principal = (UtilisateurPrincipal) utilisateurDetails.loadUserByUsername(claims.getSubject());
        Object uid = claims.get("uid");
        if (!principal.isEnabled() || !(uid instanceof Number n && n.longValue() == principal.getId())
                || principal.jetonPerime(claims.get("ver"))) {
            throw new org.springframework.security.authentication.BadCredentialsException("Session refusee");
        }
        deuxFacteurs.verifierConnexion(principal.getId(), code);
        pinService.debloquer(principal.getId());
        AuthController.LoginResponse reponse = sessionService.ouvrir(principal);
        journal.connexion(principal);
        return reponse;
    }
}
