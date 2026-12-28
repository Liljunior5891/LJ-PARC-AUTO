package tg.parcauto.api.common.notification;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tg.parcauto.api.common.audit.JournalActiviteService;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Notifications que l'entreprise a choisi de recevoir, par type et par canal.
 */
@Service
@RequiredArgsConstructor
public class PreferencesNotificationService {

    private final AlertesEntreprise alertes;
    private final NotificationService notifications;
    private final JournalActiviteService journal;

    public record Ligne(TypeAlerte type, String libelle, String description, String module, boolean whatsapp,
                        boolean email, boolean emailObligatoire) {
    }

    public record Vue(String numeroWhatsapp, boolean numeroVerifie, boolean whatsappBranche, List<String> emails,
                      List<Ligne> types) {
    }

    public record Choix(@NotNull TypeAlerte type, boolean whatsapp, boolean email) {
    }

    public record Enregistrement(@NotNull @Valid List<Choix> types) {
    }

    public Vue lire() {
        Long entreprise = ContexteEntreprise.exiger();
        List<ModuleApplicatif> modules = alertes.modules(entreprise);
        Map<TypeAlerte, AlertesEntreprise.Choix> choix = alertes.choix(entreprise);
        List<Ligne> lignes = choix.entrySet().stream()
                .filter(e -> e.getKey().getModule() == null || modules.contains(e.getKey().getModule()))
                .map(e -> new Ligne(e.getKey(), e.getKey().getLibelle(), e.getKey().getDescription(),
                        e.getKey().getModule() == null ? null : e.getKey().getModule().getLibelle(),
                        e.getValue().whatsapp(), e.getValue().email(), e.getKey().isEmailObligatoire()))
                .toList();
        return new Vue(alertes.numero(entreprise), alertes.numeroVerifie(entreprise) != null,
                notifications.fournisseurActif(NotificationService.Canal.WHATSAPP),
                alertes.emailsAdministrateurs(entreprise), lignes);
    }

    public Vue enregistrer(Enregistrement e) {
        Long entreprise = ContexteEntreprise.exiger();
        Map<TypeAlerte, AlertesEntreprise.Choix> avant = alertes.choix(entreprise);
        Map<String, String> ancien = new LinkedHashMap<>();
        Map<String, String> nouveau = new LinkedHashMap<>();
        String auteur = tg.parcauto.api.common.audit.EcritureJournal.contexte().auteurNom();
        for (Choix c : e.types()) {
            AlertesEntreprise.Choix precedent = avant.get(c.type());
            boolean email = c.email() || c.type().isEmailObligatoire();
            if (precedent.whatsapp() == c.whatsapp() && precedent.email() == email) {
                continue;
            }
            alertes.choisir(entreprise, c.type(), new AlertesEntreprise.Choix(c.whatsapp(), email), auteur);
            ancien.put(c.type().getLibelle(), resume(precedent.whatsapp(), precedent.email()));
            nouveau.put(c.type().getLibelle(), resume(c.whatsapp(), email));
        }
        if (!nouveau.isEmpty()) {
            journal.administration(entreprise, "MODIFICATION", "PreferenceNotification", "Notifications recues", null,
                    "Choix des notifications modifie (" + String.join(", ", nouveau.keySet()) + ")", ancien, nouveau);
        }
        return lire();
    }

    private static String resume(boolean whatsapp, boolean email) {
        if (whatsapp && email) {
            return "WhatsApp et e-mail";
        }
        return whatsapp ? "WhatsApp" : email ? "E-mail" : "Aucun";
    }
}
