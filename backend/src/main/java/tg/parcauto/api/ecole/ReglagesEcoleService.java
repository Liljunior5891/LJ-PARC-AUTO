package tg.parcauto.api.ecole;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.notification.NotificationService;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.math.BigDecimal;
import java.time.LocalTime;

/** Reglages du module Ecole et messages WhatsApp aux parents. */
@Service
@RequiredArgsConstructor
@Transactional
public class ReglagesEcoleService {

    private final ReglageEcoleRepository reglages;
    private final NotificationService notifications;
    private final ModuleService modules;

    public record Reglages(@NotNull @DecimalMin("0") @DecimalMax("10") BigDecimal poidsClasse,
                           @NotNull @DecimalMin("0") @DecimalMax("10") BigDecimal poidsComposition,
                           @NotNull @DecimalMin("0") @DecimalMax("20") BigDecimal seuilPassage,
                           boolean notifierAbsences, boolean notifierBulletins, boolean notifierPaiements,
                           @NotNull LocalTime heureEntree, @Min(0) @Max(120) int toleranceMinutes, boolean notifierPointages,
                           boolean paiementEnLigne, boolean preinscriptionEnLigne, @Size(max = 150) String signataire,
                           @Size(max = 80) String ville, String variante) {
    }

    public ReglageEcole reglage() {
        return reglages.findFirstByOrderByIdAsc().orElseGet(() -> reglages.save(new ReglageEcole()));
    }

    /** ECOLE ou UNIVERSITE, choisie a l'activation du module. */
    @Transactional(readOnly = true)
    public String variante() {
        String v = modules.variante(ContexteEntreprise.exiger(), ModuleApplicatif.ECOLE);
        return v == null ? "ECOLE" : v;
    }

    public Reglages lire() {
        ReglageEcole r = reglage();
        return new Reglages(r.getPoidsClasse(), r.getPoidsComposition(), r.getSeuilPassage(), r.isNotifierAbsences(),
                r.isNotifierBulletins(), r.isNotifierPaiements(), r.getHeureEntree(), r.getToleranceMinutes(), r.isNotifierPointages(),
                r.isPaiementEnLigne(), r.isPreinscriptionEnLigne(), r.getSignataire(), r.getVille(), variante());
    }

    public Reglages modifier(Reglages n) {
        if (n.poidsClasse().add(n.poidsComposition()).signum() == 0) {
            throw new BusinessException("La note de classe ou la composition doit compter");
        }
        ReglageEcole r = reglage();
        r.setPoidsClasse(n.poidsClasse());
        r.setPoidsComposition(n.poidsComposition());
        r.setSeuilPassage(n.seuilPassage());
        r.setNotifierAbsences(n.notifierAbsences());
        r.setNotifierBulletins(n.notifierBulletins());
        r.setNotifierPaiements(n.notifierPaiements());
        r.setHeureEntree(n.heureEntree());
        r.setToleranceMinutes(n.toleranceMinutes());
        r.setNotifierPointages(n.notifierPointages());
        r.setPaiementEnLigne(n.paiementEnLigne());
        r.setPreinscriptionEnLigne(n.preinscriptionEnLigne());
        r.setSignataire(ScolariteService.vide(n.signataire()) ? null : n.signataire().trim());
        r.setVille(ScolariteService.vide(n.ville()) ? null : n.ville().trim());
        return lire();
    }

    /** Message WhatsApp au parent de l'eleve (telephone de sa fiche), envoye apres validation de la transaction. */
    public void prevenirParent(Eleve e, String texte, String motif) {
        if (e.getTelephoneParent() == null || e.getTelephoneParent().isBlank()) {
            return;
        }
        notifications.whatsapp(ContexteEntreprise.exiger(), e.getTelephoneParent(), texte, motif);
    }
}
