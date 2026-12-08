package tg.parcauto.api.plateforme.installation;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/**
 * Nova installe sur le serveur d'un client (installation privee), et non plus
 * service en ligne partage.
 * <p>
 * Une seule entreprise, creee au premier demarrage ; ni inscription, ni
 * abonnements, ni console de la plateforme ; seuls les modules de
 * l'installation peuvent s'activer. Le meme code sert les deux usages : le
 * mode se choisit au demarrage par NOVA_INSTALLATION=true.
 */
@Component
public class InstallationPrivee {

    private final boolean active;
    private final String entreprise;
    private final String adminEmail;
    private final String adminMotDePasse;
    private final Map<ModuleApplicatif, String> modules;

    public InstallationPrivee(@Value("${parcauto.installation.active:false}") boolean active,
                              @Value("${parcauto.installation.entreprise:}") String entreprise,
                              @Value("${parcauto.installation.admin.email:}") String adminEmail,
                              @Value("${parcauto.installation.admin.password:}") String adminMotDePasse,
                              @Value("${parcauto.installation.modules:}") String modules) {
        this.active = active;
        this.entreprise = entreprise == null ? "" : entreprise.trim();
        this.adminEmail = adminEmail == null ? "" : adminEmail.trim();
        this.adminMotDePasse = adminMotDePasse == null ? "" : adminMotDePasse;
        this.modules = active ? lireModules(modules) : Map.of();
        if (active) {
            verifierConfiguration();
        }
    }

    /**
     * « POINT_DE_VENTE:MATERIAUX,GESTION_PARC » : chaque module, avec son type
     * d'activite pour ceux qui se declinent.
     */
    static Map<ModuleApplicatif, String> lireModules(String valeur) {
        Map<ModuleApplicatif, String> resultat = new EnumMap<>(ModuleApplicatif.class);
        if (valeur == null || valeur.isBlank()) {
            return resultat;
        }
        for (String morceau : valeur.split(",")) {
            String element = morceau.trim();
            if (element.isEmpty()) {
                continue;
            }
            String[] parties = element.split(":", 2);
            ModuleApplicatif module;
            try {
                module = ModuleApplicatif.valueOf(parties[0].trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException("NOVA_MODULES : module inconnu « " + parties[0].trim() + " »");
            }
            String variante = parties.length > 1 && !parties[1].isBlank() ? module.varianteValide(parties[1].trim().toUpperCase(Locale.ROOT)) : null;
            resultat.put(module, variante);
        }
        return resultat;
    }

    private void verifierConfiguration() {
        StringBuilder manque = new StringBuilder();
        if (entreprise.isEmpty()) {
            manque.append(" NOVA_ENTREPRISE (nom de l'entreprise du client) ;");
        }
        if (!adminEmail.contains("@")) {
            manque.append(" NOVA_ADMIN_EMAIL (adresse de son administrateur) ;");
        }
        if (adminMotDePasse.length() < 8) {
            manque.append(" NOVA_ADMIN_PASSWORD (mot de passe provisoire, 8 caracteres au moins) ;");
        }
        if (modules.isEmpty()) {
            manque.append(" NOVA_MODULES (modules de l'installation, ex. POINT_DE_VENTE:MATERIAUX) ;");
        }
        if (!manque.isEmpty()) {
            throw new IllegalStateException("Installation privee : demarrage refuse, a renseigner :" + manque);
        }
    }

    public boolean active() {
        return active;
    }

    public String entreprise() {
        return entreprise;
    }

    public String adminEmail() {
        return adminEmail;
    }

    public String adminMotDePasse() {
        return adminMotDePasse;
    }

    /** Modules de l'installation et leur type d'activite initial (nul : celui par defaut). */
    public Map<ModuleApplicatif, String> modules() {
        return Collections.unmodifiableMap(modules);
    }

    /** Hors installation privee, tout module est permis ; sinon seuls ceux de l'installation. */
    public boolean permet(ModuleApplicatif module) {
        return !active || modules.containsKey(module);
    }
}
