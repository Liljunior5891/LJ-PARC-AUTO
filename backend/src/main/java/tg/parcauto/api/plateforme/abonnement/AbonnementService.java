package tg.parcauto.api.plateforme.abonnement;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.plateforme.entreprise.Entreprise;
import tg.parcauto.api.plateforme.entreprise.EntrepriseRepository;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Abonnement de chaque entreprise : essai, echeance, grace puis lecture seule.
 * <p>
 * Toutes les tables d'abonnement appartiennent a la plateforme : elles ne sont
 * pas cloisonnees et chaque requete nomme l'entreprise.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class AbonnementService {

    /** Echeance d'une licence sans fin : jamais atteinte, donc ni rappel, ni grace, ni lecture seule. */
    public static final LocalDate FIN_INSTALLATION = LocalDate.of(2999, 12, 31);
    /** Installation privee : la licence s'annonce plus tot qu'un abonnement, le temps de la renouveler. */
    public static final int JOURS_RAPPEL_LICENCE = 30;

    private final AbonnementRepository abonnements;
    private final PaiementAbonnementRepository paiements;
    private final EntrepriseRepository entreprises;
    private final tg.parcauto.api.plateforme.installation.InstallationPrivee installation;
    private final LimiteFormuleService limites;
    private final ParametresAbonnementService parametresAbonnement;

    /** Etat resume, pour le bandeau de toutes les pages de l'entreprise. */
    public record EtatCourt(String etat, String etatLibelle, boolean essai, boolean lectureSeule, boolean rappel,
                            LocalDate fin, LocalDate finGrace, long joursRestants, String formuleNom) {
    }

    public record AbonnementVue(Long entrepriseId, String entrepriseNom, String etat, String etatLibelle,
                                boolean essai, boolean lectureSeule, boolean rappel,
                                LocalDate debut, LocalDate fin, LocalDate finGrace, long joursRestants,
                                Long formuleId, String formuleNom, String periodicite, String periodiciteLibelle,
                                List<String> modules, List<LimiteFormuleService.Usage> usages, boolean paiementEnAttente,
                                /** Somme mensuelle des modules payes, pour le revenu recurrent. */
                                BigDecimal mensualite) {
    }

    /** Ouvre l'essai gratuit d'une nouvelle entreprise ; jours nuls : la duree reglee. */
    public void ouvrirEssai(Long entrepriseId, Integer jours) {
        if (abonnements.findByEntrepriseId(entrepriseId).isPresent()) {
            return;
        }
        // Duree 0 : pas d'essai, l'entreprise entre directement dans la grace et doit payer.
        int duree = Math.max(0, jours == null ? parametresAbonnement.parametres().getDureeEssaiJours() : jours);
        Abonnement a = new Abonnement();
        a.setEntrepriseId(entrepriseId);
        a.setEssai(true);
        a.setDebut(LocalDate.now());
        a.setFin(LocalDate.now().plusDays(duree - 1L));
        abonnements.save(a);
    }

    /**
     * Installation privee : un abonnement sans essai ni formule (donc sans limite),
     * qui suit la licence : ses modules, et sa date de fin (nulle : sans fin).
     * Passe la fin, la grace puis la lecture seule s'appliquent comme a un abonnement.
     */
    public void appliquerLicence(Long entrepriseId, java.util.Set<ModuleApplicatif> modules, LocalDate fin) {
        Abonnement a = abonnement(entrepriseId);
        a.setEssai(false);
        a.setFormule(null);
        a.setFin(fin == null ? FIN_INSTALLATION : fin);
        a.definirModules(modules);
        abonnements.save(a);
    }

    /** Abonnement de l'entreprise ; une entreprise sans ligne recoit son essai. */
    public Abonnement abonnement(Long entrepriseId) {
        return abonnements.findByEntrepriseId(entrepriseId).orElseGet(() -> {
            ouvrirEssai(entrepriseId, null);
            return abonnements.findByEntrepriseId(entrepriseId).orElseThrow();
        });
    }

    public EtatAbonnement etat(Abonnement a, ParametresAbonnement p, LocalDate jour) {
        if (!jour.isAfter(a.getFin())) {
            if (a.isEssai()) {
                return EtatAbonnement.ESSAI;
            }
            return ChronoUnit.DAYS.between(jour, a.getFin()) < p.getJoursRappel()
                    ? EtatAbonnement.A_RENOUVELER : EtatAbonnement.ACTIF;
        }
        return jour.isAfter(a.getFin().plusDays(p.getJoursGrace())) ? EtatAbonnement.EXPIRE : EtatAbonnement.GRACE;
    }

    /** L'entreprise ne peut plus que consulter : grace epuisee. Sans abonnement connu : non. */
    @Transactional(readOnly = true)
    public boolean lectureSeule(Long entrepriseId) {
        return abonnements.findByEntrepriseId(entrepriseId)
                .map(a -> etat(a, parametresAbonnement.parametres(), LocalDate.now()) == EtatAbonnement.EXPIRE)
                .orElse(false);
    }

    public EtatCourt etatCourt(Long entrepriseId) {
        Abonnement a = abonnement(entrepriseId);
        ParametresAbonnement p = parametresAbonnement.parametres();
        LocalDate jour = LocalDate.now();
        EtatAbonnement etat = etat(a, p, jour);
        if (installation.active() && etat == EtatAbonnement.ACTIF
                && ChronoUnit.DAYS.between(jour, a.getFin()) < JOURS_RAPPEL_LICENCE) {
            etat = EtatAbonnement.A_RENOUVELER;
        }
        boolean rappel = etat == EtatAbonnement.A_RENOUVELER || etat == EtatAbonnement.GRACE
                || etat == EtatAbonnement.EXPIRE
                || (etat == EtatAbonnement.ESSAI && ChronoUnit.DAYS.between(jour, a.getFin()) < p.getJoursRappel());
        return new EtatCourt(etat.name(), etat.getLibelle(), a.isEssai(), etat == EtatAbonnement.EXPIRE, rappel,
                a.getFin(), a.getFin().plusDays(p.getJoursGrace()), ChronoUnit.DAYS.between(jour, a.getFin()),
                a.getFormule() == null ? null : a.getFormule().getNom());
    }

    public AbonnementVue vueAbonnement(Long entrepriseId) {
        Abonnement a = abonnement(entrepriseId);
        Map<Ressource, Long> utilises = new EnumMap<>(Ressource.class);
        for (Ressource r : Ressource.values()) {
            utilises.put(r, limites.compter(r, entrepriseId));
        }
        String nom = entreprises.findById(entrepriseId).map(Entreprise::getNom).orElse(null);
        return vue(a, nom, parametresAbonnement.parametres(), utilises,
                   paiements.existsByEntrepriseIdAndStatut(entrepriseId, StatutPaiementAbonnement.EN_ATTENTE),
                   paiementsEnVigueur().get(entrepriseId));
    }

    /** Abonnements de toutes les entreprises, pour la console (cinq requetes de comptage en tout). */
    public List<AbonnementVue> tousLesAbonnements() {
        List<Entreprise> liste = entreprises.findAll();
        Map<Long, Abonnement> parEntreprise = abonnements.findAll().stream()
                .collect(Collectors.toMap(Abonnement::getEntrepriseId, Function.identity()));
        Map<Ressource, Map<Long, Long>> comptes = new EnumMap<>(Ressource.class);
        for (Ressource r : Ressource.values()) {
            comptes.put(r, limites.compterParEntreprise(r));
        }
        Set<Long> enAttente = paiements.findAll().stream()
                .filter(p -> p.getStatut() == StatutPaiementAbonnement.EN_ATTENTE)
                .map(PaiementAbonnement::getEntrepriseId).collect(Collectors.toSet());
        ParametresAbonnement p = parametresAbonnement.parametres();
        Map<Long, PaiementAbonnement> enVigueur = paiementsEnVigueur();
        List<AbonnementVue> vues = new ArrayList<>();
        for (Entreprise e : liste) {
            Abonnement a = parEntreprise.get(e.getId());
            if (a == null) {
                a = abonnement(e.getId());
            }
            Map<Ressource, Long> utilises = new EnumMap<>(Ressource.class);
            for (Ressource r : Ressource.values()) {
                utilises.put(r, comptes.get(r).getOrDefault(e.getId(), 0L));
            }
            vues.add(vue(a, e.getNom(), p, utilises, enAttente.contains(e.getId()), enVigueur.get(e.getId())));
        }
        return vues;
    }

    /** Geste commercial : prolonge l'echeance (essai compris) sans paiement. */
    public AbonnementVue prolonger(Long entrepriseId, int jours) {
        if (jours < 1 || jours > 730) {
            throw new BusinessException("Prolongation de 1 a 730 jours");
        }
        Abonnement a = abonnement(entrepriseId);
        LocalDate base = a.getFin().isBefore(LocalDate.now()) ? LocalDate.now().minusDays(1) : a.getFin();
        a.setFin(base.plusDays(jours));
        return vueAbonnement(entrepriseId);
    }

    /** Dernier paiement valide dont la periode a commence, par entreprise. */
    private Map<Long, PaiementAbonnement> paiementsEnVigueur() {
        Map<Long, PaiementAbonnement> parEntreprise = new HashMap<>();
        for (PaiementAbonnement p : paiements.findByStatutAndPeriodeDebutLessThanEqualOrderByPeriodeDebutDescIdDesc(
                StatutPaiementAbonnement.VALIDE, LocalDate.now())) {
            parEntreprise.putIfAbsent(p.getEntrepriseId(), p);
        }
        return parEntreprise;
    }

    /**
     * Mensualite reellement payee : le montant du paiement en vigueur ramene au
     * mois (remise de periodicite et montant saisi compris). Changer le prix
     * d'une formule ne touche donc pas les abonnes avant leur renouvellement.
     * Sans paiement connu, le prix actuel des modules de la formule.
     */
    private BigDecimal mensualite(Abonnement a, PaiementAbonnement paye) {
        if (a.isEssai() || a.getFormule() == null) {
            return BigDecimal.ZERO;
        }
        if (paye != null && paye.getMontant() != null && paye.getPeriodicite() != null) {
            return paye.getMontant().divide(BigDecimal.valueOf(paye.dureeMois()), 0, RoundingMode.HALF_UP);
        }
        Formule f = a.getFormule();
        return a.modulesPayes().stream().map(f::prixDe).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private AbonnementVue vue(Abonnement a, String nom, ParametresAbonnement p, Map<Ressource, Long> utilises,
                              boolean enAttente, PaiementAbonnement paye) {
        LocalDate jour = LocalDate.now();
        EtatAbonnement etat = etat(a, p, jour);
        Formule f = a.getFormule();
        List<LimiteFormuleService.Usage> usages = Arrays.stream(Ressource.values())
                .map(r -> new LimiteFormuleService.Usage(r.name(), r.getLibelle(), utilises.getOrDefault(r, 0L),
                        a.isEssai() || f == null ? null : f.limite(r)))
                .toList();
        BigDecimal mensualite = mensualite(a, paye);
        if (installation.active() && etat == EtatAbonnement.ACTIF
                && ChronoUnit.DAYS.between(jour, a.getFin()) < JOURS_RAPPEL_LICENCE) {
            etat = EtatAbonnement.A_RENOUVELER;
        }
        boolean rappel = etat == EtatAbonnement.A_RENOUVELER || etat == EtatAbonnement.GRACE
                || etat == EtatAbonnement.EXPIRE
                || (etat == EtatAbonnement.ESSAI && ChronoUnit.DAYS.between(jour, a.getFin()) < p.getJoursRappel());
        return new AbonnementVue(a.getEntrepriseId(), nom, etat.name(), etat.getLibelle(), a.isEssai(),
                etat == EtatAbonnement.EXPIRE, rappel, a.getDebut(), a.getFin(),
                a.getFin().plusDays(p.getJoursGrace()), ChronoUnit.DAYS.between(jour, a.getFin()),
                f == null ? null : f.getId(), f == null ? null : f.getNom(),
                a.getPeriodicite() == null ? null : a.getPeriodicite().name(),
                a.getPeriodicite() == null ? null : a.getPeriodicite().getLibelle(),
                new ArrayList<>(new LinkedHashSet<>(a.modulesPayes().stream().map(Enum::name).toList())),
                usages, enAttente, mensualite);
    }
}
