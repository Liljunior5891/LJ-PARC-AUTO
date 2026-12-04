package tg.parcauto.api.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import tg.parcauto.api.plateforme.tenant.DiffusionEntreprise;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.security.Principal;
import java.util.Arrays;

/**
 * Diffusion temps reel des positions, des alertes GPS et des incidents
 * (chapitres 23, 26 et 33).
 * <p>
 * Chaque entreprise publie sous son propre canal ; un abonnement a un canal qui
 * n'est pas celui de l'entreprise de l'utilisateur est refuse. Seul le serveur
 * diffuse : un navigateur ne peut rien publier, sur aucun canal.
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    @Value("${parcauto.cors.allowed-origins}")
    private String allowedOrigins;

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic");
        registry.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                .setAllowedOrigins(Arrays.stream(allowedOrigins.split(",")).map(String::trim)
                        .toArray(String[]::new))
                .withSockJS();
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor entetes = StompHeaderAccessor.wrap(message);
                if (StompCommand.CONNECT.equals(entetes.getCommand())) {
                    // Un navigateur ne pose pas d'en-tete sur l'ouverture d'une WebSocket : le jeton de
                    // session arrive dans la trame CONNECT, controle comme sur une requete de l'API.
                    var mutable = org.springframework.messaging.support.MessageHeaderAccessor
                            .getAccessor(message, StompHeaderAccessor.class);
                    UsernamePasswordAuthenticationToken auth = authentifier(entetes.getFirstNativeHeader("Authorization"));
                    if (auth == null || mutable == null) {
                        throw new MessageDeliveryException("Connexion refusee : jeton de session absent ou invalide");
                    }
                    mutable.setUser(auth);
                    if (entetes.getSessionId() != null) {
                        utilisateurs.put(entetes.getSessionId(), auth);
                    }
                    return message;
                }
                if (StompCommand.SEND.equals(entetes.getCommand())) {
                    throw new MessageDeliveryException("Envoi refuse : seul le serveur diffuse sur les canaux");
                }
                if (StompCommand.SUBSCRIBE.equals(entetes.getCommand())) {
                    if (!DiffusionEntreprise.appartientA(entetes.getDestination(), entreprise(entetes.getUser()))) {
                        throw new MessageDeliveryException("Abonnement refuse : canal d'une autre entreprise");
                    }
                    // Les canaux diffusent incidents, positions et alertes de la flotte : gestion seule,
                    // avec un compte encore actif et un jeton toujours valable (relus en base a chaque abonnement).
                    if (!gestionnaireActif(entetes.getUser())) {
                        throw new MessageDeliveryException("Abonnement refuse : canal reserve a la gestion du parc");
                    }
                }
                return message;
            }
        });
    }

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.beans.factory.ObjectProvider<tg.parcauto.api.security.UtilisateurDetailsService> comptes;

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.beans.factory.ObjectProvider<tg.parcauto.api.security.JwtService> jwt;

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.beans.factory.ObjectProvider<tg.parcauto.api.security.SessionService> sessions;

    /**
     * Memes controles que le filtre JWT de l'API : compte actif, jeton du meme compte et
     * de la version courante, pas de mot de passe provisoire ni de double authentification
     * a activer. Les sessions d'assistance du super-administrateur n'ouvrent pas ces canaux.
     */
    private UsernamePasswordAuthenticationToken authentifier(String entete) {
        if (entete == null || !entete.startsWith("Bearer ") || entete.length() > 4096) {
            return null;
        }
        try {
            io.jsonwebtoken.Claims claims = jwt.getObject().lire(entete.substring(7));
            if (claims.get("assist") != null) {
                return null;
            }
            var details = comptes.getObject().loadUserByUsername(claims.getSubject());
            if (!(details instanceof UtilisateurPrincipal compte)) {
                return null;
            }
            boolean memeCompte = claims.get("uid") instanceof Number n && n.longValue() == compte.getId();
            if (!details.isEnabled() || !memeCompte || compte.jetonPerime(claims.get("ver"))
                    || compte.isMotDePasseAChanger() || sessions.getObject().deuxFacteursAActiver(compte)) {
                return null;
            }
            UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(compte, null, compte.getAuthorities());
            // Version du jeton presente a la connexion : relue a chaque abonnement et pendant la diffusion.
            auth.setDetails(claims.get("ver"));
            return auth;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Utilisateur de chaque connexion ouverte : les trames sortantes ne portent pas toujours son identite. */
    private final java.util.concurrent.ConcurrentHashMap<String, Principal> utilisateurs = new java.util.concurrent.ConcurrentHashMap<>();

    /** Derniere verification de chaque connexion : [instant, encore valable]. */
    private final java.util.concurrent.ConcurrentHashMap<String, long[]> verifiees = new java.util.concurrent.ConcurrentHashMap<>();
    private static final long DELAI_VERIFICATION_MS = 30_000;

    /**
     * Ce que le serveur envoie a une connexion ouverte cesse des que la session de
     * l'utilisateur n'est plus valable (deconnexion, mot de passe change, compte
     * desactive) : la connexion est reverifiee au plus toutes les 30 secondes.
     */
    @Override
    public void configureClientOutboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor entetes = StompHeaderAccessor.wrap(message);
                String session = entetes.getSessionId();
                if (StompCommand.MESSAGE.equals(entetes.getCommand()) && session != null) {
                    long maintenant = System.currentTimeMillis();
                    long[] derniere = verifiees.compute(session, (cle, avant) ->
                            avant != null && maintenant - avant[0] < DELAI_VERIFICATION_MS ? avant
                                    : new long[]{maintenant, gestionnaireActif(utilisateurs.get(cle)) ? 1 : 0});
                    return derniere[1] == 1 ? message : null;
                }
                return message;
            }
        });
    }

    @org.springframework.context.event.EventListener
    public void connexionFermee(org.springframework.web.socket.messaging.SessionDisconnectEvent evenement) {
        verifiees.remove(evenement.getSessionId());
        utilisateurs.remove(evenement.getSessionId());
    }

    private boolean gestionnaireActif(Principal utilisateur) {
        if (!(utilisateur instanceof UsernamePasswordAuthenticationToken jeton
                && jeton.getPrincipal() instanceof UtilisateurPrincipal principal)) {
            return false;
        }
        try {
            var relu = comptes.getObject().loadUserByUsername(principal.getUsername());
            if (!(relu instanceof UtilisateurPrincipal compte) || compte.jetonPerime(jeton.getDetails())
                    || compte.isMotDePasseAChanger()) {
                return false;
            }
            return relu.isEnabled() && relu.getAuthorities().stream().anyMatch(a ->
                    "ROLE_ADMIN".equals(a.getAuthority()) || "ROLE_GESTIONNAIRE_PARC".equals(a.getAuthority()));
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static Long entreprise(Principal utilisateur) {
        if (utilisateur instanceof UsernamePasswordAuthenticationToken jeton
                && jeton.getPrincipal() instanceof UtilisateurPrincipal principal) {
            return principal.getEntrepriseId();
        }
        return null;
    }
}
