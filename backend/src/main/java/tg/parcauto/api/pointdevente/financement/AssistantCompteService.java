package tg.parcauto.api.pointdevente.financement;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.catalogue.ArticleRepository;
import tg.parcauto.api.pointdevente.catalogue.CategorieRepository;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Creation d'un compte en une fois : produits, financeurs, marges et stock en magasin.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class AssistantCompteService {

    private final CompteSpecialRepository comptes;
    private final PerimetreCompteRepository perimetres;
    private final FinanceurCompteRepository financeurs;
    private final MouvementsFinancesRepository mouvements;
    private final ArticleRepository articles;
    private final CategorieRepository categories;
    private final ReglagePdvService reglages;
    private final tg.parcauto.api.pointdevente.associe.AssocieService associesService;
    private final CompteSpecialService comptesSpeciaux;
    private final EcritureCompteService ecrituresComptes;
    private final FinanceurCompteService financeursComptes;
    private final GestionCompteSpecialService gestionComptes;
    private final PerimetreCompteService perimetresComptes;

    public record FinanceurAssistant(@NotNull Long associeId, @NotNull @Positive @DecimalMax("100") BigDecimal tauxFinancement,
                                     @DecimalMin("0") @DecimalMax("100") BigDecimal tauxMarge) {
    }

    /** Part du stock en magasin apportee par un financeur (nul = l'entreprise). */
    public record ApportStock(Long associeId, @NotNull @DecimalMin("0") BigDecimal montant) {
    }

    /**
     * Creation d'un compte en une fois : produits, financeurs (et leur part de marge),
     * stock en magasin reparti entre les financeurs.
     */
    public record Assistant(@Size(max = 120) String nom, @NotNull List<Long> articleIds, @NotNull List<Long> categorieIds,
                            @NotNull List<@Valid FinanceurAssistant> financeurs, boolean marges,
                            @NotNull List<@Valid ApportStock> apportsStock) {
    }

    /** Ce que l'assistant montre avant la creation : nom propose, produits et stock au cout. */
    public record Apercu(String nomPropose, int produits, BigDecimal valeurStock) {
    }

    @Transactional(readOnly = true)
    public Apercu apercu(PerimetreCompteService.PerimetreRequete r) {
        reglages.exigerAssocies();
        Set<Long> ids = produitsChoisis(r);
        BigDecimal valeur = BigDecimal.ZERO;
        if (!ids.isEmpty()) {
            for (Object[] v : mouvements.valeurStock(ids)) {
                valeur = valeur.add((BigDecimal) v[1]);
            }
        }
        return new Apercu(nomPropose(r), ids.size(), CalculCompte.arrondi(valeur));
    }

    /**
     * Cree le compte, ses produits, ses financeurs, leurs parts de marge et la
     * repartition du stock en magasin, le tout ou rien.
     */
    public CompteSpecialService.Detail assistant(Assistant a, UtilisateurPrincipal auteur) {
        reglages.exigerAssocies();
        if (a.articleIds().isEmpty() && a.categorieIds().isEmpty()) {
            throw new BusinessException("Choisissez au moins une categorie ou un produit");
        }
        if (a.marges()) {
            BigDecimal totalMarge = a.financeurs().stream().map(f -> tauxMarge(f)).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (totalMarge.compareTo(CalculCompte.CENT) > 0) {
                throw new BusinessException("Les parts de marge depassent 100 %");
            }
        }
        String nom = a.nom() == null || a.nom().isBlank() ? nomPropose(new PerimetreCompteService.PerimetreRequete(a.articleIds(), a.categorieIds())) : a.nom();
        Long id = gestionComptes.creer(new GestionCompteSpecialService.CompteRequete(nom, null)).id();
        perimetresComptes.remplacerPerimetre(id, new PerimetreCompteService.PerimetreRequete(a.articleIds(), a.categorieIds()), auteur);
        financeursComptes.remplacerFinanceurs(id, new FinanceurCompteService.FinanceursRequete(a.financeurs().stream()
                .map(f -> new FinanceurCompteService.FinanceurRequete(f.associeId(), f.tauxFinancement(), f.tauxMarge())).toList(), false));
        for (ApportStock s : a.apportsStock()) {
            if (s.montant().signum() > 0) {
                ecrituresComptes.ecrire(id, new EcritureCompteService.EcritureRequete(s.associeId() == null ? EcritureCompte.Type.AFFECTATION : EcritureCompte.Type.OUVERTURE,
                        s.associeId(), s.montant(), "Part du stock en magasin - "
                        + (s.associeId() == null ? "Entreprise" : comptesSpeciaux.nomAssocie(s.associeId()))), auteur);
            }
        }
        if (a.marges()) {
            for (FinanceurAssistant f : a.financeurs()) {
                associesService.fixerParts(f.associeId(), a.articleIds(), a.categorieIds(), BigDecimal.ZERO);
            }
            for (FinanceurAssistant f : a.financeurs()) {
                associesService.fixerParts(f.associeId(), a.articleIds(), a.categorieIds(), tauxMarge(f));
            }
        }
        return comptesSpeciaux.detail(id);
    }

    private static BigDecimal tauxMarge(FinanceurAssistant f) {
        return f.tauxMarge() == null ? f.tauxFinancement() : f.tauxMarge();
    }

    /** Produits que couvriraient ces lignes, sans ceux qu'un autre compte prend en direct. */
    private Set<Long> produitsChoisis(PerimetreCompteService.PerimetreRequete r) {
        Set<Long> pris = perimetres.toutes().stream().filter(p -> p.getRetireLe() == null && p.getArticle() != null)
                .map(p -> p.getArticle().getId()).collect(Collectors.toSet());
        Set<Long> categoriesVoulues = new HashSet<>(r.categorieIds());
        Set<Long> ids = new HashSet<>(r.articleIds());
        for (Article a : articles.findAll()) {
            if (a.getCategorie() != null && categoriesVoulues.contains(a.getCategorie().getId()) && !pris.contains(a.getId())) {
                ids.add(a.getId());
            }
        }
        return ids;
    }

    /** Nom tire des categories et produits choisis, rendu unique. */
    private String nomPropose(PerimetreCompteService.PerimetreRequete r) {
        List<String> noms = new ArrayList<>();
        categories.findAllById(r.categorieIds()).forEach(c -> noms.add(capitale(c.getNom())));
        articles.findAllById(r.articleIds()).forEach(a -> noms.add(a.getNom()));
        String base = noms.isEmpty() ? "Produits finances" : String.join(", ", noms);
        base = tronquer(base, 110);
        String nom = base;
        for (int i = 2; comptes.existsByNomIgnoreCase(nom); i++) {
            nom = base + " " + i;
        }
        return nom;
    }

    private static String capitale(String texte) {
        String t = texte.trim().toLowerCase(java.util.Locale.FRENCH);
        return t.isEmpty() ? t : Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    private static String tronquer(String texte, int max) {
        return texte.length() <= max ? texte : texte.substring(0, max - 1) + "…";
    }
}
