package tg.parcauto.api.plateforme.installation;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Nova installe sur le serveur d'un client (installation privee), et non plus
 * service en ligne partage.
 * <p>
 * Une seule entreprise, creee au premier demarrage ; ni inscription, ni
 * abonnements, ni console de la plateforme. Les modules et la date de fin
 * viennent de la licence signee par l'editeur ({@link Licence}). Le meme code
 * sert les deux usages : le mode se choisit au demarrage par NOVA_INSTALLATION=true.
 */
@Component
public class InstallationPrivee {

    private final boolean active;
    private final String entreprise;
    private final String adminEmail;
    private final String adminMotDePasse;
    private final Licence licence;

    public InstallationPrivee(@Value("${parcauto.installation.active:false}") boolean active,
                              @Value("${parcauto.installation.entreprise:}") String entreprise,
                              @Value("${parcauto.installation.admin.email:}") String adminEmail,
                              @Value("${parcauto.installation.admin.password:}") String adminMotDePasse,
                              @Value("${parcauto.installation.licence-fichier:}") String fichierLicence) {
        this.active = active;
        this.entreprise = entreprise == null ? "" : entreprise.trim();
        this.adminEmail = adminEmail == null ? "" : adminEmail.trim();
        this.adminMotDePasse = adminMotDePasse == null ? "" : adminMotDePasse;
        if (active) {
            verifierConfiguration(fichierLicence);
            this.licence = Licence.lire(lireFichier(fichierLicence));
        } else {
            this.licence = null;
        }
    }

    private static String lireFichier(String chemin) {
        try {
            return Files.readString(Path.of(chemin.trim()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new Licence.LicenceInvalide("fichier illisible (" + chemin.trim() + ")");
        }
    }

    private void verifierConfiguration(String fichierLicence) {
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
        if (fichierLicence == null || fichierLicence.isBlank()) {
            manque.append(" NOVA_LICENCE_FICHIER (chemin du fichier de licence fourni par l'editeur) ;");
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

    /** Licence de l'installation ; nulle sur le service en ligne. */
    public Licence licence() {
        return licence;
    }

    /** Modules de la licence et leur type d'activite initial (nul : celui par defaut) ; vide en ligne. */
    public Map<ModuleApplicatif, String> modules() {
        return licence == null ? Map.of() : licence.modules();
    }

    /** Hors installation privee, tout module est permis ; sinon seuls ceux de la licence. */
    public boolean permet(ModuleApplicatif module) {
        return !active || licence.modules().containsKey(module);
    }
}
