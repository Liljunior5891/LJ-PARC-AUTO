package tg.parcauto.api.pointdevente.financement;

import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.catalogue.ArticleRepository;
import tg.parcauto.api.pointdevente.catalogue.Categorie;
import tg.parcauto.api.pointdevente.catalogue.CategorieRepository;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Produits et categories d'un compte ; le stock d'un produit qui change de compte le suit.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PerimetreCompteService {

    private final PerimetreCompteRepository perimetres;
    private final MouvementsFinancesRepository mouvements;
    private final ArticleRepository articles;
    private final CategorieRepository categories;
    private final ReglagePdvService reglages;
    private final AlerteCompteService alertesComptes;
    private final CompteSpecialService comptesSpeciaux;
    private final EcritureCompteService ecrituresComptes;

    /** Remplace les produits et categories du compte. */
    public record PerimetreRequete(@NotNull List<Long> articleIds, @NotNull List<Long> categorieIds) {
    }

    /**
     * Remplace les produits et categories du compte. Un produit qui change de compte
     * y entre avec son stock, au cout d'achat (stock repris) ; celui qui en sort est
     * rachete au cout par l'entreprise (stock rendu), ou repris par le compte de sa
     * categorie. Les lignes retirees sont fermees, jamais effacees.
     */
    public CompteSpecialService.Detail remplacerPerimetre(Long id, PerimetreRequete r, UtilisateurPrincipal auteur) {
        alertesComptes.oublierAlertes();
        reglages.exigerAssocies();
        CompteSpecial c = comptesSpeciaux.charger(id);
        if (!c.isActif()) {
            throw new BusinessException("Le compte special " + c.getNom() + " est ferme");
        }
        Set<Long> voulusArticles = new HashSet<>(r.articleIds().stream().filter(Objects::nonNull).toList());
        Set<Long> voulusCategories = new HashSet<>(r.categorieIds().stream().filter(Objects::nonNull).toList());
        List<PerimetreCompte> toutes = perimetres.toutes();
        List<PerimetreCompte> ouvertes = toutes.stream().filter(p -> p.getRetireLe() == null).toList();
        for (PerimetreCompte p : ouvertes) {
            if (p.getCompte().getId().equals(id)) {
                continue;
            }
            if (p.getArticle() != null && voulusArticles.contains(p.getArticle().getId())) {
                throw new BusinessException("Le produit " + p.getArticle().getNom() + " est deja finance par le compte "
                        + p.getCompte().getNom());
            }
            if (p.getCategorie() != null && voulusCategories.contains(p.getCategorie().getId())) {
                throw new BusinessException("La categorie " + p.getCategorie().getNom()
                        + " est deja financee par le compte " + p.getCompte().getNom());
            }
        }
        List<Article> catalogue = articles.findAll();
        Instant maintenant = Instant.now();
        Map<Long, Long> avant = CalculCompteSpecialService.affectation(ouvertes, catalogue, maintenant);

        List<PerimetreCompte> miennes = ouvertes.stream().filter(p -> p.getCompte().getId().equals(id)).toList();
        Set<Long> gardesArticles = new HashSet<>();
        Set<Long> gardesCategories = new HashSet<>();
        for (PerimetreCompte p : miennes) {
            boolean garde = p.getArticle() != null ? voulusArticles.contains(p.getArticle().getId())
                    : voulusCategories.contains(p.getCategorie().getId());
            if (garde) {
                (p.getArticle() != null ? gardesArticles : gardesCategories)
                        .add(p.getArticle() != null ? p.getArticle().getId() : p.getCategorie().getId());
            } else {
                p.setRetireLe(maintenant);
            }
        }
        perimetres.flush();
        List<PerimetreCompte> nouvelles = new ArrayList<>();
        for (Long articleId : voulusArticles) {
            if (!gardesArticles.contains(articleId)) {
                PerimetreCompte p = ligne(c, maintenant);
                p.setArticle(articles.findById(articleId).orElseThrow(() -> ResourceNotFoundException.of("Produit", articleId)));
                nouvelles.add(p);
            }
        }
        for (Long categorieId : voulusCategories) {
            if (!gardesCategories.contains(categorieId)) {
                PerimetreCompte p = ligne(c, maintenant);
                p.setCategorie(categories.findById(categorieId)
                        .orElseThrow(() -> ResourceNotFoundException.of("Categorie", categorieId)));
                nouvelles.add(p);
            }
        }
        perimetres.saveAll(nouvelles);
        perimetres.flush();

        List<PerimetreCompte> apres = perimetres.toutes().stream().filter(p -> p.getRetireLe() == null).toList();
        Map<Long, Long> ensuite = CalculCompteSpecialService.affectation(apres, catalogue, maintenant);
        transfererStock(avant, ensuite, catalogue, maintenant, auteur);
        return comptesSpeciaux.detail(id);
    }

    /**
     * Le stock d'un produit qui change de compte suit au cout d'achat : rendu par
     * l'ancien compte (credit), repris par le nouveau (debit).
     */
    private void transfererStock(Map<Long, Long> avant, Map<Long, Long> apres, List<Article> catalogue,
                                 Instant maintenant, UtilisateurPrincipal auteur) {
        Set<Long> changes = new HashSet<>();
        for (Article a : catalogue) {
            if (!Objects.equals(avant.get(a.getId()), apres.get(a.getId()))) {
                changes.add(a.getId());
            }
        }
        if (changes.isEmpty()) {
            return;
        }
        Map<Long, BigDecimal> valeurs = new HashMap<>();
        for (Object[] v : mouvements.valeurStock(changes)) {
            valeurs.put((Long) v[0], CalculCompte.arrondi((BigDecimal) v[1]));
        }
        Map<Long, String> noms = catalogue.stream().collect(Collectors.toMap(Article::getId, Article::getNom));
        // Une ecriture par compte et par sens, avec le detail des produits dans le libelle.
        Map<Long, List<Long>> rendus = new LinkedHashMap<>();
        Map<Long, List<Long>> repris = new LinkedHashMap<>();
        for (Long articleId : changes) {
            if (valeurs.getOrDefault(articleId, BigDecimal.ZERO).signum() == 0) {
                continue;
            }
            if (avant.get(articleId) != null) {
                rendus.computeIfAbsent(avant.get(articleId), k -> new ArrayList<>()).add(articleId);
            }
            if (apres.get(articleId) != null) {
                repris.computeIfAbsent(apres.get(articleId), k -> new ArrayList<>()).add(articleId);
            }
        }
        rendus.forEach((compteId, ids) -> ecrituresComptes.ecrireStock(compteId, EcritureCompte.Type.STOCK_RENDU, ids, valeurs, noms,
                maintenant, auteur));
        repris.forEach((compteId, ids) -> ecrituresComptes.ecrireStock(compteId, EcritureCompte.Type.STOCK_REPRIS, ids, valeurs, noms,
                maintenant, auteur));
    }

    private static PerimetreCompte ligne(CompteSpecial c, Instant maintenant) {
        PerimetreCompte p = new PerimetreCompte();
        p.setCompte(c);
        p.setAjouteLe(maintenant);
        return p;
    }
}
