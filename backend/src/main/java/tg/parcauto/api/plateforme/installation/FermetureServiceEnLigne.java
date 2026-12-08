package tg.parcauto.api.plateforme.installation;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Installation privee : les fonctions du service en ligne n'existent pas.
 * L'inscription, les abonnements (paiements, formules) et la console de la
 * plateforme repondent 404, comme des chemins inconnus.
 * <p>
 * L'etat de l'abonnement reste lisible : il est toujours actif et les ecrans
 * le consultent pour leur bandeau.
 */
@Component
// Avant la securite : la reponse est la meme, connecte ou non.
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class FermetureServiceEnLigne extends OncePerRequestFilter {

    private static final List<String> FERMES = List.of(
            "/api/public/inscription", "/api/abonnement", "/api/plateforme", "/api/auth/assistance");
    private static final String OUVERT = "/api/abonnement/etat";

    private final InstallationPrivee installation;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!installation.active()) {
            return true;
        }
        String chemin = request.getRequestURI().substring(request.getContextPath().length());
        return chemin.equals(OUVERT) || FERMES.stream().noneMatch(f -> chemin.equals(f) || chemin.startsWith(f + "/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chaine)
            throws ServletException, IOException {
        response.setStatus(HttpServletResponse.SC_NOT_FOUND);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":\"INSTALLATION_PRIVEE\",\"message\":\"Fonction absente de cette installation\"}");
    }
}
