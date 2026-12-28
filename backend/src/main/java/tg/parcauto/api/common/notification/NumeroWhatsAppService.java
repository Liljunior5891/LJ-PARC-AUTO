package tg.parcauto.api.common.notification;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.audit.JournalActiviteService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

/**
 * Numero WhatsApp de l'entreprise : code de confirmation et message d'essai.
 */
@Service
@RequiredArgsConstructor
public class NumeroWhatsAppService {

    private final AlertesEntreprise alertes;
    private final NotificationService notifications;
    private final JournalActiviteService journal;
    private final tg.parcauto.api.common.LimiteurRequetes limiteur;

    public void essai() {
        Long entreprise = ContexteEntreprise.exiger();
        String numero = alertes.numeroVerifie(entreprise);
        if (numero == null) {
            throw new BusinessException("Confirmez d'abord le numero WhatsApp avec le code recu.");
        }
        limiteur.exiger("whatsapp-essai:" + entreprise, 5, java.time.Duration.ofDays(1),
                "Cinq messages d'essai par jour au plus : reessayez demain.");
        if (!alertes.marquer(entreprise, "essai-" + (System.currentTimeMillis() / 60_000))) {
            throw new BusinessException("Un message d'essai vient de partir : patientez une minute.");
        }
        Long id = notifications.whatsapp(entreprise, numero, "*Message d'essai*\nLes notifications WhatsApp de Nova"
                + " arrivent bien sur ce numero.\n\n_Nova_", "ESSAI");
        if (id == null) {
            throw new BusinessException("Le numero " + numero + " n'est pas valide pour WhatsApp.");
        }
    }

    public String demanderCode() {
        Long entreprise = ContexteEntreprise.exiger();
        // Le code part vers un numero non encore confirme : peu d'envois, pour ne harceler personne.
        limiteur.exiger("whatsapp-code-heure:" + entreprise, 3, java.time.Duration.ofHours(1),
                "Trois codes par heure au plus : patientez avant d'en demander un autre.");
        limiteur.exiger("whatsapp-code-jour:" + entreprise, 6, java.time.Duration.ofDays(1),
                "Six codes par jour au plus : reessayez demain.");
        return alertes.demanderCode(entreprise);
    }

    public void confirmerCode(String code) {
        Long entreprise = ContexteEntreprise.exiger();
        String auteur = tg.parcauto.api.common.audit.EcritureJournal.contexte().auteurNom();
        alertes.confirmerCode(entreprise, code, auteur);
        journal.administration(entreprise, "MODIFICATION", "PreferenceNotification", "Numero WhatsApp", null,
                "Numero WhatsApp des notifications confirme (" + NotificationService.masquer(alertes.numeroVerifie(entreprise)) + ")",
                null, null);
    }
}
