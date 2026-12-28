package tg.parcauto.api.plateforme.abonnement;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.plateforme.entreprise.Entreprise;
import tg.parcauto.api.plateforme.entreprise.EntrepriseRepository;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleService;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Periodes payees : un paiement valide ouvre la sienne, qui prend effet a son premier jour.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PeriodeAbonnementService {

    private final AbonnementRepository abonnements;
    private final PaiementAbonnementRepository paiements;
    private final EntrepriseRepository entreprises;
    private final ModuleService moduleService;
    private final JdbcTemplate jdbc;
    private final NotificationsAbonnement notificationsAbonnement;
    private final AbonnementService abonnementService;

    /**
     * Valide le paiement : la periode suit l'echeance en cours si l'abonnement
     * paye court encore, sinon elle part d'aujourd'hui. Formule, limites et
     * modules ne changent qu'au debut de la periode payee : un renouvellement
     * anticipe laisse l'entreprise profiter jusqu'au bout de ce qu'elle a deja paye.
     */
    void appliquer(PaiementAbonnement p, String auteur) {
        appliquer(p, auteur, false);
    }

    /**
     * @param debutImmediat entreprise en essai : la periode payee commence aujourd'hui (l'essai
     *                      s'arrete) au lieu de suivre la fin de l'essai.
     */
    void appliquer(PaiementAbonnement p, String auteur, boolean debutImmediat) {
        Abonnement a = abonnementService.abonnement(p.getEntrepriseId());
        LocalDate jour = LocalDate.now();
        // Paye pendant l'essai ou avant l'echeance : la periode payee commence apres, rien n'est perdu.
        boolean continuite = !a.getFin().isBefore(jour) && !(debutImmediat && a.isEssai());
        LocalDate debut = continuite ? a.getFin().plusDays(1) : jour;
        LocalDate fin = debut.plusMonths(p.dureeMois()).minusDays(1);

        p.setStatut(StatutPaiementAbonnement.VALIDE);
        p.setTraitePar(auteur);
        p.setTraiteLe(Instant.now());
        p.setPeriodeDebut(debut);
        p.setPeriodeFin(fin);
        Long numero = jdbc.queryForObject("SELECT nextval('abo_facture_seq')", Long.class);
        p.setNumeroFacture("FA-" + jour.getYear() + "-" + String.format("%05d", numero));

        boolean etaitEssai = a.isEssai();
        if (!continuite) {
            a.setDebut(debut);
        }
        a.setFin(fin);
        a.setEssai(false);
        // Pendant un essai, rien de paye n'est a proteger : la formule s'applique aussitot,
        // et la periode payee commence quand meme apres l'essai.
        if (!debut.isAfter(jour) || etaitEssai) {
            mettreEnVigueur(a, p);
        }
        // Recu par e-mail aux administrateurs, envoye apres validation de la transaction.
        notificationsAbonnement.recu(p, entreprises.findById(p.getEntrepriseId()).map(Entreprise::getNom).orElse(null));
    }

    /**
     * Chaque nuit (et au demarrage), les paiements valides dont la periode
     * commence prennent effet : formule, periodicite et modules payes.
     */
    public int basculerPeriodes() {
        LocalDate jour = LocalDate.now();
        Map<Long, PaiementAbonnement> enVigueur = new HashMap<>();
        for (PaiementAbonnement p : paiements.findByStatutAndPeriodeDebutLessThanEqualOrderByPeriodeDebutDescIdDesc(
                StatutPaiementAbonnement.VALIDE, jour)) {
            enVigueur.putIfAbsent(p.getEntrepriseId(), p);
        }
        int n = 0;
        for (PaiementAbonnement p : enVigueur.values()) {
            Abonnement a = abonnements.findByEntrepriseId(p.getEntrepriseId()).orElse(null);
            if (a == null || a.isEssai()) {
                continue;
            }
            boolean memeFormule = a.getFormule() != null && p.getFormule() != null
                    && a.getFormule().getId().equals(p.getFormule().getId());
            if (!memeFormule || a.getPeriodicite() != p.getPeriodicite()
                    || !a.modulesPayes().equals(p.modulesListe())) {
                mettreEnVigueur(a, p);
                n++;
            }
        }
        return n;
    }

    private void mettreEnVigueur(Abonnement a, PaiementAbonnement p) {
        a.setFormule(p.getFormule());
        a.setPeriodicite(p.getPeriodicite());
        a.setModules(p.getModules());

        Set<ModuleApplicatif> payes = p.modulesListe();
        for (ModuleApplicatif m : payes) {
            moduleService.activer(p.getEntrepriseId(), m);
        }
        for (ModuleApplicatif m : moduleService.actifs(p.getEntrepriseId())) {
            if (!payes.contains(m)) {
                moduleService.desactiver(p.getEntrepriseId(), m);
            }
        }
    }
}
