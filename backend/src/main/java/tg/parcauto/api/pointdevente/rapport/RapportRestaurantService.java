package tg.parcauto.api.pointdevente.rapport;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.catalogue.ArticleRepository;
import tg.parcauto.api.pointdevente.restauration.Commande;
import tg.parcauto.api.pointdevente.restauration.CommandeRepository;
import tg.parcauto.api.pointdevente.restauration.EcranPreparation;
import tg.parcauto.api.pointdevente.restauration.EcranPreparationRepository;
import tg.parcauto.api.pointdevente.restauration.LigneCommande;
import tg.parcauto.api.pointdevente.restauration.LigneCommandeRepository;
import tg.parcauto.api.pointdevente.restauration.RestaurationDto;
import tg.parcauto.api.pointdevente.stock.MouvementStock;
import tg.parcauto.api.pointdevente.stock.MouvementStockRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.DATE_HEURE;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.MONTANT;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.NOMBRE;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.TEXTE;

/**
 * Rapports reserves aux bars et restaurants : tables, ecrans de preparation, ingredients.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RapportRestaurantService {

    private final ArticleRepository articleRepository;
    private final MouvementStockRepository mouvementRepository;
    private final CommandeRepository commandeRepository;
    private final ModuleService moduleService;
    private final EcranPreparationRepository ecranRepository;
    private final LigneCommandeRepository ligneCommandeRepository;
    private final tg.parcauto.api.pointdevente.recette.ConsommationIngredientRepository consommations;

    /**
     * Ce que les plats vendus ont pris a chaque ingredient, face aux pertes
     * saisies (plats annules compris) et aux ecarts trouves a l'inventaire.
     */
    Rapport ingredients(Instant debut, Instant fin, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("INGREDIENTS", "Consommation des ingredients", periode)
                .colonne("ingredient", "Ingredient", TEXTE)
                .colonne("unite", "Unite", TEXTE)
                .colonne("utilise", "Dans les plats vendus", NOMBRE)
                .colonne("cout", "Cout", MONTANT)
                .colonne("manque", "Dont absent du stock", NOMBRE)
                .colonne("pertes", "Pertes et plats annules", NOMBRE)
                .colonne("coutPertes", "Cout des pertes", MONTANT)
                .colonne("ecart", "Ecart d'inventaire", NOMBRE)
                .colonne("coutEcart", "Valeur de l'ecart", MONTANT)
                .colonne("stock", "Stock actuel", NOMBRE);
        Map<Long, Object[]> utilises = consommations.parIngredient(debut, fin).stream()
                .collect(Collectors.toMap(l -> (Long) l[0], l -> l));
        BigDecimal zero = BigDecimal.ZERO;
        // Par article : quantite perdue, son cout, ecart d'inventaire signe, sa valeur.
        Map<Long, BigDecimal[]> autres = new TreeMap<>();
        for (MouvementStock m : mouvementRepository
                .findByDateMouvementGreaterThanEqualAndDateMouvementLessThanOrderByDateMouvementDescIdDesc(debut, fin)) {
            boolean perte = m.getType() == tg.parcauto.api.pointdevente.stock.TypeMouvementStock.PERTE;
            if (!perte && m.getType() != tg.parcauto.api.pointdevente.stock.TypeMouvementStock.INVENTAIRE) {
                continue;
            }
            BigDecimal cout = m.getCoutUnitaire() != null ? m.getCoutUnitaire() : m.getArticle().getPrixAchat();
            BigDecimal quantite = perte ? m.getQuantite().negate() : m.getQuantite();
            BigDecimal[] t = autres.computeIfAbsent(m.getArticle().getId(), cle -> new BigDecimal[]{zero, zero, zero, zero});
            int i = perte ? 0 : 2;
            t[i] = t[i].add(quantite);
            t[i + 1] = t[i + 1].add(cout == null ? zero : quantite.multiply(cout));
        }
        BigDecimal[] totaux = {zero, zero, zero};
        List<Article> liste = articleRepository.findAll().stream()
                .filter(a -> utilises.containsKey(a.getId()) || a.isIngredient() && (a.isActif() || autres.containsKey(a.getId())))
                .sorted(Comparator.comparing(a -> a.getNom().toLowerCase()))
                .toList();
        for (Article a : liste) {
            Object[] u = utilises.getOrDefault(a.getId(), new Object[]{a.getId(), zero, zero, zero});
            BigDecimal[] t = autres.getOrDefault(a.getId(), new BigDecimal[]{zero, zero, zero, zero});
            r.ligne(a.getNom(), a.getUnite(), u[1], u[3], u[2], t[0], t[1], t[2], t[3], a.getStockActuel());
            totaux[0] = totaux[0].add((BigDecimal) u[3]);
            totaux[1] = totaux[1].add(t[1]);
            totaux[2] = totaux[2].add(t[3]);
        }
        return r.total("cout", totaux[0]).total("coutPertes", totaux[1]).total("coutEcart", totaux[2])
                .indicateur("Ingredients", liste.size(), NOMBRE)
                .indicateur("Cout des plats vendus", totaux[0], MONTANT)
                .indicateur("Pertes", totaux[1], MONTANT)
                .indicateur("Ecart d'inventaire", totaux[2], MONTANT)
                .construire();
    }

    Rapport commandesTable(Instant debut, Instant fin, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("COMMANDES_TABLE", "Commandes de table", periode)
                .colonne("numero", "Commande", TEXTE)
                .colonne("table", "Table / client", TEXTE)
                .colonne("serveur", "Serveur", TEXTE)
                .colonne("couverts", "Couverts", NOMBRE)
                .colonne("ouverture", "Ouverture", DATE_HEURE)
                .colonne("fermeture", "Fermeture", DATE_HEURE)
                .colonne("duree", "Duree (min)", NOMBRE)
                .colonne("statut", "Statut", TEXTE)
                .colonne("total", "Total", MONTANT);
        BigDecimal total = BigDecimal.ZERO;
        long couverts = 0;
        long encaissees = 0;
        long dureeCumul = 0;
        for (Commande c : commandeRepository.periode(debut, fin)) {
            RestaurationDto.CommandeResume resume = RestaurationDto.CommandeResume.de(c);
            Long duree = c.getFermeeLe() == null ? null : Duration.between(c.getOuverteLe(), c.getFermeeLe()).toMinutes();
            String statut = switch (c.getStatut()) {
                case OUVERTE -> "En cours";
                case ENCAISSEE -> "Encaissee";
                case ANNULEE -> "Annulee";
            };
            r.ligne(c.getNumero(), c.repere(), c.getServeurNom(), c.getCouverts(), c.getOuverteLe(), c.getFermeeLe(),
                    duree, statut, resume.total());
            if (c.getStatut() == Commande.Statut.ENCAISSEE) {
                total = total.add(resume.total());
                couverts += c.getCouverts() == null ? 0 : c.getCouverts();
                encaissees++;
                dureeCumul += duree == null ? 0 : duree;
            }
        }
        return r.total("total", total).total("couverts", couverts)
                .indicateur("Commandes encaissees", encaissees, NOMBRE)
                .indicateur("Couverts", couverts, NOMBRE)
                .indicateur("Moyenne par couvert", couverts == 0 ? BigDecimal.ZERO : total.divide(BigDecimal.valueOf(couverts), 0, RoundingMode.HALF_UP), MONTANT)
                .indicateur("Duree moyenne a table (min)", encaissees == 0 ? 0 : dureeCumul / encaissees, NOMBRE)
                .construire();
    }

    EcranPreparation ecran(Long id) {
        if (id == null) {
            throw new BusinessException("Choisissez l'ecran de preparation");
        }
        return ecranRepository.findById(id).orElseThrow(() -> new BusinessException("Ecran de preparation introuvable"));
    }

    private List<LigneCommande> lignesEcran(EcranPreparation ecran, Instant debut, Instant fin) {
        Set<Long> categories = ecran.getCategories().stream().map(c -> c.getId()).collect(Collectors.toSet());
        return categories.isEmpty() ? List.of() : ligneCommandeRepository.envoyeesParCategories(categories, debut, fin);
    }

    /**
     * Bons d'un ecran : un bon par envoi d'une commande, avec son detail, le
     * temps mis a le preparer et ou il en est.
     */
    Rapport bonsEcran(EcranPreparation ecran, Instant debut, Instant fin, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("PREPARATION_BONS", "Bons · " + ecran.getNom(), periode)
                .colonne("envoye", "Envoye le", DATE_HEURE)
                .colonne("commande", "Commande", TEXTE)
                .colonne("table", "Table / client", TEXTE)
                .colonne("serveur", "Serveur", TEXTE)
                .colonne("articles", "Articles", NOMBRE)
                .colonne("detail", "Detail", TEXTE)
                .colonne("pret", "Pret le", DATE_HEURE)
                .colonne("delai", "Preparation (min)", NOMBRE)
                .colonne("statut", "Statut", TEXTE);
        Map<String, List<LigneCommande>> parBon = new java.util.LinkedHashMap<>();
        for (LigneCommande l : lignesEcran(ecran, debut, fin)) {
            parBon.computeIfAbsent(l.getCommande().getId() + "/" + l.getEnvoi(), cle -> new java.util.ArrayList<>()).add(l);
        }
        BigDecimal articles = BigDecimal.ZERO;
        long delais = 0;
        long prepares = 0;
        long plusLong = 0;
        for (List<LigneCommande> bon : parBon.values()) {
            LigneCommande premiere = bon.get(0);
            List<LigneCommande> actives = bon.stream().filter(l -> l.getStatut() != LigneCommande.Statut.ANNULEE).toList();
            BigDecimal quantite = actives.stream().map(LigneCommande::getQuantite).reduce(BigDecimal.ZERO, BigDecimal::add);
            Instant pret = actives.isEmpty() || actives.stream().anyMatch(l -> l.getPreteLe() == null) ? null
                    : actives.stream().map(LigneCommande::getPreteLe).max(Comparator.naturalOrder()).orElse(null);
            Long delai = pret == null ? null : Duration.between(premiere.getEnvoyeeLe(), pret).toMinutes();
            r.ligne(premiere.getEnvoyeeLe(), premiere.getCommande().getNumero(), premiere.getCommande().repere(),
                    premiere.getCommande().getServeurNom(), quantite,
                    bon.stream().map(l -> quantiteTexte(l.getQuantite()) + " " + l.getLibelle()
                            + (l.getStatut() == LigneCommande.Statut.ANNULEE ? " (annule)" : "")).collect(Collectors.joining(", ")),
                    pret, delai, statutBon(actives));
            articles = articles.add(quantite);
            if (delai != null) {
                delais += delai;
                prepares++;
                plusLong = Math.max(plusLong, delai);
            }
        }
        return r.total("articles", articles)
                .indicateur("Bons", parBon.size(), NOMBRE)
                .indicateur("Articles prepares", articles, NOMBRE)
                .indicateur("Preparation moyenne (min)", prepares == 0 ? 0 : Math.round((double) delais / prepares), NOMBRE)
                .indicateur("Plus long bon (min)", plusLong, NOMBRE)
                .construire();
    }

    /** Produits d'un ecran : quantites preparees, bons, temps moyen et ce qu'ils representent. */
    Rapport produitsEcran(EcranPreparation ecran, Instant debut, Instant fin, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("PREPARATION_PRODUITS", "Produits · " + ecran.getNom(), periode)
                .colonne("produit", "Produit", TEXTE)
                .colonne("quantite", "Quantite preparee", NOMBRE)
                .colonne("bons", "Bons", NOMBRE)
                .colonne("delai", "Preparation moyenne (min)", NOMBRE)
                .colonne("annules", "Annules", NOMBRE)
                .colonne("montant", "Montant", MONTANT);
        Map<String, List<LigneCommande>> parProduit = new java.util.TreeMap<>();
        for (LigneCommande l : lignesEcran(ecran, debut, fin)) {
            parProduit.computeIfAbsent(l.getLibelle(), cle -> new java.util.ArrayList<>()).add(l);
        }
        BigDecimal quantiteTotale = BigDecimal.ZERO;
        BigDecimal montantTotal = BigDecimal.ZERO;
        List<Object[]> lignes = new java.util.ArrayList<>();
        for (Map.Entry<String, List<LigneCommande>> e : parProduit.entrySet()) {
            List<LigneCommande> actives = e.getValue().stream().filter(l -> l.getStatut() != LigneCommande.Statut.ANNULEE).toList();
            BigDecimal quantite = actives.stream().map(LigneCommande::getQuantite).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal annules = e.getValue().stream().filter(l -> l.getStatut() == LigneCommande.Statut.ANNULEE)
                    .map(LigneCommande::getQuantite).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal montant = actives.stream().map(l -> l.getPrixUnitaire().multiply(l.getQuantite()))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            long bons = e.getValue().stream().map(l -> l.getCommande().getId() + "/" + l.getEnvoi()).distinct().count();
            List<Long> delais = actives.stream().filter(l -> l.getPreteLe() != null)
                    .map(l -> Duration.between(l.getEnvoyeeLe(), l.getPreteLe()).toMinutes()).toList();
            Long moyenne = delais.isEmpty() ? null : Math.round(delais.stream().mapToLong(Long::longValue).average().orElse(0));
            lignes.add(new Object[]{e.getKey(), quantite, bons, moyenne, annules, montant});
            quantiteTotale = quantiteTotale.add(quantite);
            montantTotal = montantTotal.add(montant);
        }
        lignes.sort((a, b) -> ((BigDecimal) b[1]).compareTo((BigDecimal) a[1]));
        lignes.forEach(r::ligne);
        return r.total("quantite", quantiteTotale).total("montant", montantTotal)
                .indicateur("Produits", lignes.size(), NOMBRE)
                .indicateur("Quantite preparee", quantiteTotale, NOMBRE)
                .indicateur("Montant", montantTotal, MONTANT)
                .construire();
    }

    /** Etat d'un bon, du moins avance au plus avance. */
    private static String statutBon(List<LigneCommande> actives) {
        if (actives.isEmpty()) {
            return "Annule";
        }
        if (actives.stream().anyMatch(l -> l.getStatut() == LigneCommande.Statut.A_PREPARER)) {
            return "A preparer";
        }
        if (actives.stream().anyMatch(l -> l.getStatut() == LigneCommande.Statut.EN_PREPARATION)) {
            return "En preparation";
        }
        return actives.stream().allMatch(l -> l.getStatut() == LigneCommande.Statut.SERVIE) ? "Servi" : "Pret";
    }

    private static String quantiteTexte(BigDecimal quantite) {
        return quantite.stripTrailingZeros().toPlainString() + " ×";
    }

    void exigerRestauration() {
        if (!restauration()) {
            throw new BusinessException("Ce rapport est reserve aux bars et restaurants");
        }
    }

    boolean restauration() {
        return "RESTAURATION".equals(moduleService.variante(ContexteEntreprise.exiger(), ModuleApplicatif.POINT_DE_VENTE));
    }
}
