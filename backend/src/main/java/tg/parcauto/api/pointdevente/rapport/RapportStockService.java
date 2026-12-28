package tg.parcauto.api.pointdevente.rapport;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.catalogue.ArticleRepository;
import tg.parcauto.api.pointdevente.stock.MouvementStock;
import tg.parcauto.api.pointdevente.stock.MouvementStockRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.DATE_HEURE;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.MONTANT;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.NOMBRE;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.POURCENT;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.TEXTE;

/**
 * Rapports du stock : etat, catalogue, fiche d'un produit, mouvements.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RapportStockService {

    private final ArticleRepository articleRepository;
    private final MouvementStockRepository mouvementRepository;
    private final tg.parcauto.api.pointdevente.catalogue.CategorieRepository categorieRepository;
    private final RapportRestaurantService rapportsRestaurant;

    Rapport stock(String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("STOCK", "Etat du stock", periode)
                .colonne("code", "Code", TEXTE)
                .colonne("produit", "Produit", TEXTE)
                .colonne("categorie", "Categorie", TEXTE)
                .colonne("unite", "Unite", TEXTE)
                .colonne("stock", "Stock", NOMBRE)
                .colonne("seuil", "Seuil d'alerte", NOMBRE)
                .colonne("prixAchat", "Cout d'achat", MONTANT)
                .colonne("prixVente", "Prix de vente", MONTANT)
                .colonne("valeurAchat", "Valeur au cout", MONTANT)
                .colonne("valeurVente", "Valeur a la vente", MONTANT)
                .colonne("etat", "Etat", TEXTE);
        BigDecimal valeurAchat = BigDecimal.ZERO;
        BigDecimal valeurVente = BigDecimal.ZERO;
        long ruptures = 0;
        long bas = 0;
        List<Article> articles = articleRepository.findAll().stream()
                .filter(a -> a.isActif() && a.isSuiviStock())
                .sorted(Comparator.comparing(a -> a.getNom().toLowerCase()))
                .toList();
        for (Article a : articles) {
            BigDecimal achat = a.getPrixAchat() == null ? BigDecimal.ZERO : a.getPrixAchat().multiply(a.getStockActuel());
            BigDecimal vente = a.getPrixVente().multiply(a.getStockActuel());
            String etat = a.getStockActuel().signum() <= 0 ? "Rupture" : a.stockBas() ? "Sous le seuil" : "Normal";
            if (a.getStockActuel().signum() <= 0) {
                ruptures++;
            } else if (a.stockBas()) {
                bas++;
            }
            r.ligne(a.getCode(), a.getNom(), a.getCategorie() == null ? "" : a.getCategorie().getNom(), a.getUnite(),
                    a.getStockActuel(), a.getSeuilAlerte(), a.getPrixAchat(), a.getPrixVente(), achat, vente, etat);
            valeurAchat = valeurAchat.add(achat);
            valeurVente = valeurVente.add(vente);
        }
        return r.total("valeurAchat", valeurAchat).total("valeurVente", valeurVente)
                .indicateur("Produits suivis", articles.size(), NOMBRE)
                .indicateur("Valeur du stock (cout)", valeurAchat, MONTANT)
                .indicateur("En rupture", ruptures, NOMBRE)
                .indicateur("Sous le seuil", bas, NOMBRE)
                .construire();
    }

    Rapport produits(String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("PRODUITS", "Liste des produits", periode)
                .colonne("code", "Code", TEXTE)
                .colonne("produit", "Produit", TEXTE)
                .colonne("categorie", "Categorie", TEXTE)
                .colonne("codeBarres", "Code-barres", TEXTE)
                .colonne("unite", "Unite", TEXTE)
                .colonne("prixAchat", "Cout d'achat", MONTANT)
                .colonne("prixVente", "Prix de vente", MONTANT)
                .colonne("marge", "Marge", MONTANT)
                .colonne("taux", "Taux de marge", POURCENT)
                .colonne("stock", "Stock", NOMBRE)
                .colonne("seuil", "Seuil d'alerte", NOMBRE)
                .colonne("statut", "Statut", TEXTE);
        List<Article> articles = articleRepository.findAll().stream()
                .sorted(Comparator.comparing((Article a) -> !a.isActif()).thenComparing(a -> a.getNom().toLowerCase()))
                .toList();
        long actifs = 0;
        long suivis = 0;
        for (Article a : articles) {
            BigDecimal marge = a.getPrixAchat() == null ? null : a.getPrixVente().subtract(a.getPrixAchat());
            BigDecimal taux = marge == null || a.getPrixVente().signum() == 0 ? null
                    : marge.multiply(BigDecimal.valueOf(100)).divide(a.getPrixVente(), 1, RoundingMode.HALF_UP);
            r.ligne(a.getCode(), a.getNom(), a.getCategorie() == null ? "" : a.getCategorie().getNom(), a.getCodeBarres(),
                    a.getUnite(), a.getPrixAchat(), a.getPrixVente(), marge, taux,
                    a.isSuiviStock() ? a.getStockActuel() : null, a.isSuiviStock() ? a.getSeuilAlerte() : null,
                    a.isActif() ? "Actif" : "Inactif");
            actifs += a.isActif() ? 1 : 0;
            suivis += a.isSuiviStock() ? 1 : 0;
        }
        return r.indicateur("Produits", articles.size(), NOMBRE)
                .indicateur("Actifs", actifs, NOMBRE)
                .indicateur("Suivis en stock", suivis, NOMBRE)
                .construire();
    }

    /** Categories du catalogue, dans l'ordre de la caisse, avec le nombre de produits de chacune. */
    Rapport categories(String periode) {
        boolean restauration = rapportsRestaurant.restauration();
        Rapport.Constructeur r = new Rapport.Constructeur("CATEGORIES", "Liste des categories", periode)
                .colonne("ordre", "Ordre", NOMBRE)
                .colonne("categorie", "Categorie", TEXTE)
                .colonne("icone", "Icone", TEXTE)
                .colonne("couleur", "Couleur", TEXTE);
        if (restauration) {
            r.colonne("poste", "Poste de preparation", TEXTE);
        }
        r.colonne("produits", "Produits", NOMBRE)
                .colonne("statut", "Statut", TEXTE);
        java.util.Map<Long, Long> parCategorie = articleRepository.findAll().stream()
                .filter(a -> a.getCategorie() != null)
                .collect(java.util.stream.Collectors.groupingBy(a -> a.getCategorie().getId(),
                        java.util.stream.Collectors.counting()));
        List<tg.parcauto.api.pointdevente.catalogue.Categorie> liste = categorieRepository.findAllByOrderByOrdreAscNomAsc();
        long actives = 0;
        for (tg.parcauto.api.pointdevente.catalogue.Categorie c : liste) {
            long produits = parCategorie.getOrDefault(c.getId(), 0L);
            if (restauration) {
                r.ligne(c.getOrdre(), c.getNom(), c.getIcone(), c.getCouleur(), c.getPoste().getLibelle(), produits,
                        c.isActif() ? "Active" : "Inactive");
            } else {
                r.ligne(c.getOrdre(), c.getNom(), c.getIcone(), c.getCouleur(), produits, c.isActif() ? "Active" : "Inactive");
            }
            actives += c.isActif() ? 1 : 0;
        }
        return r.indicateur("Categories", liste.size(), NOMBRE)
                .indicateur("Actives", actives, NOMBRE)
                .construire();
    }

    /**
     * Fiche de stock d'un produit : le stock au debut de la periode, chaque
     * entree et sortie avec le solde qui en resulte, puis le stock a la fin.
     */
    Rapport ficheStock(Long articleId, Instant debut, Instant fin, String periode) {
        if (articleId == null) {
            throw new BusinessException("Choisissez le produit de la fiche de stock");
        }
        Article a = articleRepository.findById(articleId)
                .orElseThrow(() -> new BusinessException("Produit introuvable"));
        List<MouvementStock> mouvements = mouvementRepository
                .findByArticleIdAndDateMouvementGreaterThanEqualAndDateMouvementLessThanOrderByDateMouvementAscIdAsc(
                        articleId, debut, fin);
        // Stock au debut : celui laisse par le dernier mouvement anterieur, a defaut celui d'avant le premier
        // mouvement de la periode, a defaut le stock actuel (aucun mouvement du tout).
        BigDecimal initial = mouvementRepository
                .findFirstByArticleIdAndDateMouvementLessThanOrderByDateMouvementDescIdDesc(articleId, debut)
                .map(MouvementStock::getStockApres)
                .orElseGet(() -> mouvements.isEmpty() ? a.getStockActuel()
                        : mouvements.get(0).getStockApres().subtract(mouvements.get(0).getQuantite()));
        String sousTitre = a.getCode() + (a.getUnite() == null ? "" : " · " + a.getUnite()) + " · " + periode;
        Rapport.Constructeur r = new Rapport.Constructeur("FICHE_STOCK", "Fiche de stock : " + a.getNom(), sousTitre)
                .colonne("date", "Date", DATE_HEURE)
                .colonne("operation", "Operation", TEXTE)
                .colonne("motif", "Motif / reference", TEXTE)
                .colonne("entree", "Entree", NOMBRE)
                .colonne("sortie", "Sortie", NOMBRE)
                .colonne("solde", "Stock", NOMBRE)
                .colonne("cout", "Cout unitaire", MONTANT)
                .colonne("auteur", "Par", TEXTE);
        r.ligne(debut, "Stock au debut", null, null, null, initial, null, null);
        BigDecimal entrees = BigDecimal.ZERO;
        BigDecimal sorties = BigDecimal.ZERO;
        BigDecimal solde = initial;
        for (MouvementStock m : mouvements) {
            boolean entree = m.getQuantite().signum() > 0;
            solde = m.getStockApres();
            r.ligne(m.getDateMouvement(), m.getType().getLibelle(), m.getMotif(),
                    entree ? m.getQuantite() : null, entree ? null : m.getQuantite().negate(),
                    solde, m.getCoutUnitaire(), m.getCreePar());
            if (entree) {
                entrees = entrees.add(m.getQuantite());
            } else {
                sorties = sorties.add(m.getQuantite().negate());
            }
        }
        BigDecimal valeur = a.getPrixAchat() == null ? BigDecimal.ZERO : a.getPrixAchat().multiply(solde);
        return r.total("entree", entrees).total("sortie", sorties).total("solde", solde)
                .indicateur("Stock au debut", initial, NOMBRE)
                .indicateur("Entrees", entrees, NOMBRE)
                .indicateur("Sorties", sorties, NOMBRE)
                .indicateur("Stock a la fin", solde, NOMBRE)
                .indicateur("Valeur au cout", valeur, MONTANT)
                .construire();
    }

    Rapport mouvements(Instant debut, Instant fin, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("MOUVEMENTS", "Mouvements de stock", periode)
                .colonne("date", "Date", DATE_HEURE)
                .colonne("code", "Code", TEXTE)
                .colonne("produit", "Produit", TEXTE)
                .colonne("type", "Mouvement", TEXTE)
                .colonne("quantite", "Quantite", NOMBRE)
                .colonne("stockApres", "Stock apres", NOMBRE)
                .colonne("cout", "Cout unitaire", MONTANT)
                .colonne("motif", "Motif", TEXTE)
                .colonne("auteur", "Par", TEXTE);
        BigDecimal entrees = BigDecimal.ZERO;
        BigDecimal sorties = BigDecimal.ZERO;
        List<MouvementStock> mouvements = mouvementRepository
                .findByDateMouvementGreaterThanEqualAndDateMouvementLessThanOrderByDateMouvementDescIdDesc(debut, fin);
        for (MouvementStock m : mouvements.stream().limit(Rapport.LIGNES_MAX).toList()) {
            r.ligne(m.getDateMouvement(), m.getArticle().getCode(), m.getArticle().getNom(), m.getType().getLibelle(),
                    m.getQuantite(), m.getStockApres(), m.getCoutUnitaire(), m.getMotif(), m.getCreePar());
            if (m.getQuantite().signum() > 0) {
                entrees = entrees.add(m.getQuantite());
            } else {
                sorties = sorties.add(m.getQuantite().negate());
            }
        }
        return r.indicateur("Mouvements", mouvements.size(), NOMBRE)
                .indicateur("Quantites entrees", entrees, NOMBRE)
                .indicateur("Quantites sorties", sorties, NOMBRE)
                .construire();
    }
}
