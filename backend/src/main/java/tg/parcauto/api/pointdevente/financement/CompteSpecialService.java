package tg.parcauto.api.pointdevente.financement;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.pointdevente.catalogue.CategorieRepository;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.Utilisateur;
import tg.parcauto.api.security.UtilisateurRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Comptes speciaux des produits finances par des associes (option « associes ») : lecture.
 * <p>
 * Le compte est virtuel : il suit l'argent affecte a un groupe de produits.
 * Credit : apports des financeurs, capital d'ouverture, affectations de
 * l'entreprise, cout d'achat des ventes encaissees, stock rendu a l'entreprise.
 * Debit : stock repris a l'entree d'un produit (et, a l'etape suivante, les
 * achats). La marge n'y passe pas : elle reste partagee selon les parts de marge.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CompteSpecialService {

    private final CompteSpecialRepository comptes;
    private final FinanceurCompteRepository financeurs;
    private final CategorieRepository categories;
    private final UtilisateurRepository utilisateurs;
    private final ReglagePdvService reglages;
    private final RetraitCompteRepository retraits;
    private final CalculCompteSpecialService calculs;

    public record Choix(Long id, String libelle) {
    }

    public record FinanceurDto(Long associeId, String nom, BigDecimal tauxFinancement) {
    }

    public record PerimetreDto(Long id, Long articleId, String articleNom, Long categorieId, String categorieNom,
                               Instant ajouteLe, Instant retireLe) {

        static PerimetreDto de(PerimetreCompte p) {
            return new PerimetreDto(p.getId(),
                    p.getArticle() == null ? null : p.getArticle().getId(),
                    p.getArticle() == null ? null : p.getArticle().getNom(),
                    p.getCategorie() == null ? null : p.getCategorie().getId(),
                    p.getCategorie() == null ? null : p.getCategorie().getNom(), p.getAjouteLe(), p.getRetireLe());
        }
    }

    public record Resume(Long id, String nom, String note, Instant ouvertLe, boolean actif, List<FinanceurDto> financeurs,
                         int produits, int categories, CalculCompteSpecialService.Situation situation) {
    }

    public record Detail(Resume compte, List<PerimetreDto> perimetre, List<PerimetreDto> historique,
                         List<CalculCompte.Part> parts, List<CalculCompteSpecialService.Mouvement> releve, List<RetraitDto> retraits) {
    }

    public record RetraitDto(Long id, String numero, Long compteId, String compteNom, RetraitCompte.Type type,
                             String typeLibelle, Long associeId, String associeNom, BigDecimal montantDemande,
                             BigDecimal montant, BigDecimal montantCompte, BigDecimal montantRachat, String motif,
                             RetraitCompte.Statut statut, String demandeParNom, Instant demandeLe,
                             RetraitCompte.Source source, String coffreNom, String banque, String reference,
                             LocalDate dateVersement, String traiteParNom, Instant traiteLe, String motifRefus,
                             Instant annuleLe, String annuleParNom, String motifAnnulation) {
    }

    @Transactional(readOnly = true)
    public List<Resume> lister() {
        reglages.exigerAssocies();
        CalculCompteSpecialService.Contexte ctx = calculs.contexte();
        return comptes.findAllByOrderByNomAsc().stream().map(c -> resume(c, ctx, calculs.calculer(c, ctx))).toList();
    }

    @Transactional(readOnly = true)
    public Detail detail(Long id) {
        reglages.exigerAssocies();
        CompteSpecial c = charger(id);
        CalculCompteSpecialService.Contexte ctx = calculs.contexte();
        CalculCompteSpecialService.Calcul calcul = calculs.calculer(c, ctx);
        List<PerimetreCompte> lignes = ctx.lignes().stream().filter(p -> p.getCompte().getId().equals(id)).toList();
        Map<Long, BigDecimal> taux = new LinkedHashMap<>();
        Map<Long, String> noms = new HashMap<>();
        for (FinanceurCompte f : financeurs.findByCompteIdOrderById(id)) {
            taux.put(f.getAssocieId(), f.getTauxFinancement());
            noms.put(f.getAssocieId(), ctx.nom(f.getAssocieId()));
        }
        return new Detail(resume(c, ctx, calcul),
                lignes.stream().filter(p -> p.getRetireLe() == null).map(PerimetreDto::de).toList(),
                lignes.stream().filter(p -> p.getRetireLe() != null).map(PerimetreDto::de).toList(),
                CalculCompte.parts(taux, noms, calcul.apportsParFinanceur(), calcul.situation().capital()),
                calcul.releve(), retraits.findByCompteIdOrderByDemandeLeDescIdDesc(id).stream().map(this::dto).toList());
    }

    /** Comptes dont l'associe est financeur, pour le formulaire des apports. */
    @Transactional(readOnly = true)
    public List<Choix> comptesFinancesPar(Long associeId) {
        return financeurs.findByAssocieId(associeId).stream()
                .map(FinanceurCompte::getCompte).filter(CompteSpecial::isActif)
                .map(c -> new Choix(c.getId(), c.getNom())).toList();
    }

    /**
     * Refuse d'annuler un apport deja depense ou retire : le solde du compte ou
     * l'avoir de l'apporteur passerait sous zero alors que l'argent est sorti.
     */
    @Transactional(readOnly = true)
    public void exigerAnnulationApport(Long compteId, Long associeId, BigDecimal montant) {
        Detail d = detail(compteId);
        BigDecimal solde = d.compte().situation().solde();
        if (solde.subtract(montant).signum() < 0) {
            throw new BusinessException("Annulation impossible : le compte " + d.compte().nom() + " n'a plus que "
                    + entier(solde.max(BigDecimal.ZERO)) + " F, le reste de l'apport a deja servi");
        }
        BigDecimal avoir = d.parts().stream().filter(p -> associeId != null && associeId.equals(p.associeId()))
                .findFirst().map(CalculCompte.Part::avoir).orElse(BigDecimal.ZERO);
        if (avoir.subtract(montant).signum() < 0) {
            throw new BusinessException("Annulation impossible : l'avoir de l'apporteur dans le compte " + d.compte().nom()
                    + " n'est plus que de " + entier(avoir.max(BigDecimal.ZERO)) + " F (retraits deja verses)");
        }
    }

    /** Refuse un apport vers un compte dont l'apporteur n'est pas financeur. */
    @Transactional(readOnly = true)
    public void exigerFinanceur(Long compteId, Long associeId) {
        CompteSpecial c = charger(compteId);
        if (!c.isActif()) {
            throw new BusinessException("Le compte special " + c.getNom() + " est ferme");
        }
        if (associeId == null || financeurs.findByCompteIdOrderById(compteId).stream()
                .noneMatch(f -> f.getAssocieId().equals(associeId))) {
            throw new BusinessException("Seul un associe qui finance le compte " + c.getNom() + " peut y faire un apport");
        }
    }

    RetraitDto dto(RetraitCompte r) {
        String coffreNom = r.getCoffreId() == null ? null
                : utilisateurs.findById(r.getCoffreId()).map(Utilisateur::nomComplet).orElse(null);
        return new RetraitDto(r.getId(), r.getNumero(), r.getCompte().getId(), r.getCompte().getNom(), r.getType(),
                r.getType().getLibelle(), r.getAssocieId(), r.getAssocieNom(), r.getMontantDemande(), r.getMontant(),
                r.getMontantCompte(), r.getMontantRachat(), r.getMotif(), r.getStatut(), r.getDemandeParNom(),
                r.getDemandeLe(), r.getSource(), coffreNom, r.getBanque(), r.getReference(), r.getDateVersement(),
                r.getTraiteParNom(), r.getTraiteLe(), r.getMotifRefus(), r.getAnnuleLe(), r.getAnnuleParNom(),
                r.getMotifAnnulation());
    }

    String nomAssocie(Long id) {
        return utilisateurs.findById(id).map(Utilisateur::nomComplet).orElse("Cet associe");
    }

    static String entier(BigDecimal v) {
        return String.format(java.util.Locale.FRANCE, "%,d", v.setScale(0, RoundingMode.HALF_UP).longValue())
                .replace('\u202f', ' ').replace('\u00a0', ' ');
    }

    Resume resume(CompteSpecial c, CalculCompteSpecialService.Contexte ctx, CalculCompteSpecialService.Calcul calcul) {
        List<PerimetreCompte> ouvertes = ctx.lignes().stream()
                .filter(p -> p.getCompte().getId().equals(c.getId()) && p.getRetireLe() == null).toList();
        List<FinanceurDto> fins = financeurs.findByCompteIdOrderById(c.getId()).stream()
                .map(f -> new FinanceurDto(f.getAssocieId(), ctx.nom(f.getAssocieId()), f.getTauxFinancement())).toList();
        return new Resume(c.getId(), c.getNom(), c.getNote(), c.getOuvertLe(), c.isActif(), fins,
                (int) ouvertes.stream().filter(p -> p.getArticle() != null).count(),
                (int) ouvertes.stream().filter(p -> p.getCategorie() != null).count(), calcul.situation());
    }

    CompteSpecial charger(Long id) {
        return comptes.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Compte special", id));
    }

    List<Utilisateur> comptesAssocies() {
        return utilisateurs.findByEntrepriseIdOrderByNomAscPrenomAsc(ContexteEntreprise.exiger()).stream()
                .filter(u -> u.getRoles().contains(Role.ASSOCIE))
                .toList();
    }
}
