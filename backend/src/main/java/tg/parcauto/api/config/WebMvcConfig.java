package tg.parcauto.api.config;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tg.parcauto.api.marketplace.ContexteBoutiqueInterceptor;
import tg.parcauto.api.plateforme.module.ControleModuleInterceptor;
import tg.parcauto.api.pointdevente.restauration.qr.ContexteTableInterceptor;

@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final ControleModuleInterceptor controleModule;
    private final ContexteTableInterceptor contexteTable;
    private final ContexteBoutiqueInterceptor contexteBoutique;
    private final tg.parcauto.api.gps.ContexteGpsInterceptor contexteGps;
    private final tg.parcauto.api.presence.ContextePresenceInterceptor contextePresence;
    private final tg.parcauto.api.examen.passation.ContexteEleveInterceptor contexteEleve;
    private final tg.parcauto.api.ecole.ContexteParentInterceptor contexteParent;
    private final tg.parcauto.api.hotel.ContexteHotelInterceptor contexteHotel;
    private final tg.parcauto.api.plateforme.abonnement.LectureSeuleInterceptor lectureSeule;
    private final tg.parcauto.api.plateforme.abonnement.AccesPublicInterceptor accesPublic;
    private final TriAutorise triAutorise;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // L'entreprise d'un client sans compte vient du jeton de sa table, avant tout controle de module.
        registry.addInterceptor(contexteTable).addPathPatterns("/api/public/qr/**").order(0);
        // Boutique en ligne et suivi de commande : l'entreprise vient de l'adresse ou du jeton de suivi.
        registry.addInterceptor(contexteBoutique)
                .addPathPatterns("/api/public/boutiques/**", "/api/public/suivi/**").order(0);
        // Pointage sans compte : l'entreprise vient du jeton du lieu (code QR) ou de la borne.
        registry.addInterceptor(contextePresence)
                .addPathPatterns("/api/public/presence/lieux/**", "/api/public/presence/bornes/**").order(0);
        // Traceurs GPS : l'entreprise vient du jeton GPS.
        registry.addInterceptor(contexteGps).addPathPatterns("/api/public/gps/**").order(0);
        // Espace eleve de Nova Examen : l'entreprise vient du code de l'etablissement ou du jeton de session.
        registry.addInterceptor(contexteEleve).addPathPatterns("/api/public/examen/**").order(0);
        // Espace parent du module Ecole : l'entreprise vient du code de l'etablissement ou du jeton de session.
        registry.addInterceptor(contexteParent).addPathPatterns("/api/public/ecole/**").order(0);
        // Reservation en ligne de l'hotel : l'entreprise vient du code public de l'hotel.
        registry.addInterceptor(contexteHotel).addPathPatterns("/api/public/hotel/**").order(0);
        // Entreprise suspendue ou abonnement expire : memes regles sur les points publics a jeton.
        registry.addInterceptor(accesPublic)
                .addPathPatterns("/api/public/qr/**", "/api/public/boutiques/**", "/api/public/suivi/**",
                        "/api/public/presence/lieux/**", "/api/public/presence/bornes/**", "/api/public/gps/**",
                        "/api/public/examen/**", "/api/public/ecole/**", "/api/public/hotel/**")
                .order(1);
        registry.addInterceptor(controleModule).addPathPatterns("/api/**").order(1);
        // Tri sur un champ interne : refuse partout.
        registry.addInterceptor(triAutorise).addPathPatterns("/api/**").order(0);
        // Abonnement expire : plus aucune ecriture, sauf pour se connecter, payer, changer son mot de passe
        // et reclamer l'argent des ventes en ligne que Nova lui doit.
        registry.addInterceptor(lectureSeule).addPathPatterns("/api/**")
                .excludePathPatterns("/api/auth/**", "/api/public/**", "/api/abonnement/**", "/api/plateforme/**",
                        "/api/utilisateurs/moi/**", "/api/marketplace/reversements", "/api/marketplace/reversements/**")
                .order(2);
    }
}
