package tg.parcauto.api.pointdevente.recette;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.catalogue.ArticleRepository;
import tg.parcauto.api.pointdevente.lieu.LieuStock;
import tg.parcauto.api.pointdevente.stock.LotService;
import tg.parcauto.api.pointdevente.stock.SortieLot;
import tg.parcauto.api.pointdevente.stock.StockService;
import tg.parcauto.api.pointdevente.stock.TypeMouvementStock;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Recettes des plats. Vendre un plat sort ses ingredients du stock, au cout des
 * lots les plus anciens. Un ingredient manquant ne bloque jamais la vente : le
 * stock s'arrete a zero, et le manque est releve pour le gerant.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class RecettePlatService {

    private final IngredientPlatRepository recettes;
    private final ConsommationIngredientRepository consommations;
    private final ArticleRepository articles;
    private final StockService stockService;
    private final LotService lotsService;

    public record LigneRequete(@NotNull Long ingredientId,
                               @NotNull @DecimalMin("0.001") @Digits(integer = 11, fraction = 3) BigDecimal quantite) {
    }

    public record Requete(@NotNull @Size(max = 30) List<@NotNull @Valid LigneRequete> lignes) {
    }

    /** {@code coutUnitaire} : dernier cout d'achat connu de l'ingredient ; nul s'il n'en a pas. */
    public record Ligne(Long ingredientId, String nom, String unite, BigDecimal quantite, BigDecimal coutUnitaire) {
    }

    @Transactional(readOnly = true)
    public List<Ligne> lire(Long platId) {
        return recettes.desPlats(List.of(charger(platId).getId())).stream()
                .map(i -> new Ligne(i.getIngredient().getId(), i.getIngredient().getNom(), i.getIngredient().getUnite(),
                        i.getQuantite(), i.getIngredient().getPrixAchat()))
                .toList();
    }

    /** Remplace la recette du plat ; sans ligne, il n'en a plus. */
    public List<Ligne> enregistrer(Long platId, Requete requete) {
        Article plat = charger(platId);
        if (!requete.lignes().isEmpty()) {
            if (plat.isIngredient() || !recettes.platsAvec(platId).isEmpty()) {
                throw new BusinessException(plat.getNom() + " est un ingredient : il ne peut pas avoir sa propre recette");
            }
            if (plat.isSuiviStock()) {
                if (plat.getStockActuel().signum() != 0 || plat.getStockReserve().signum() != 0) {
                    throw new BusinessException(plat.getNom() + " a encore du stock : mettez-le a zero par un inventaire"
                            + " avant de lui donner une recette");
                }
                // Son stock devient celui de ses ingredients.
                plat.setSuiviStock(false);
            }
        }
        Set<Long> vus = new HashSet<>();
        List<IngredientPlat> lignes = new ArrayList<>();
        for (LigneRequete l : requete.lignes()) {
            Article ingredient = charger(l.ingredientId());
            if (!vus.add(ingredient.getId())) {
                throw new BusinessException(ingredient.getNom() + " figure deux fois dans la recette");
            }
            if (ingredient.getId().equals(platId) || recettes.existsByPlatId(ingredient.getId())) {
                throw new BusinessException(ingredient.getNom() + " a une recette : il ne peut pas servir d'ingredient");
            }
            if (!ingredient.isActif() || !ingredient.isSuiviStock()) {
                throw new BusinessException(ingredient.getNom() + " doit etre actif et suivi en stock pour entrer dans une recette");
            }
            lignes.add(new IngredientPlat(plat, ingredient, l.quantite()));
        }
        recettes.deleteAll(recettes.desPlats(List.of(platId)));
        recettes.flush();
        recettes.saveAllAndFlush(lignes);
        if (!lignes.isEmpty()) {
            // Le cout du plat est celui de sa recette : ecrit ici, il ne change que si elle est acceptee.
            plat.setPrixAchat(lignes.stream()
                    .filter(l -> l.getIngredient().getPrixAchat() != null)
                    .map(l -> l.getQuantite().multiply(l.getIngredient().getPrixAchat()))
                    .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(6, RoundingMode.HALF_UP));
        }
        return lire(platId);
    }

    /** Ingredients de ces articles, a verrouiller avant de les sortir : deux plats partagent souvent le meme riz. */
    @Transactional(readOnly = true)
    public List<Article> ingredientsDe(Collection<Article> vendus) {
        List<Long> plats = vendus.stream().filter(Article::isRecette).map(Article::getId).distinct().toList();
        return plats.isEmpty() ? List.of()
                : recettes.desPlats(plats).stream().map(IngredientPlat::getIngredient).distinct().toList();
    }

    /** Cout total des ingredients sortis, et ceux qui manquaient (« Riz : 0.3 kg »). */
    public record Sortie(BigDecimal cout, List<String> manques) {
    }

    /**
     * Sort les ingredients d'un plat ; nul si l'article n'a pas de recette.
     * {@code venteId} rattache les mouvements a une vente directe, pour son annulation.
     */
    public Sortie sortir(Article plat, BigDecimal quantite, LieuStock lieu, SortieLot.Source source, Long sourceId,
                         String motif, Long venteId) {
        if (!plat.isRecette()) {
            return null;
        }
        BigDecimal total = BigDecimal.ZERO;
        List<String> manques = new ArrayList<>();
        Instant maintenant = Instant.now();
        for (IngredientPlat i : recettes.desPlats(List.of(plat.getId()))) {
            Article ingredient = i.getIngredient();
            BigDecimal besoin = i.getQuantite().multiply(quantite).setScale(3, RoundingMode.HALF_UP);
            if (besoin.signum() <= 0) {
                continue;
            }
            BigDecimal cout = lotsService.consommer(ingredient, besoin, source, sourceId, false);
            BigDecimal manque = stockService.sortieConstatee(ingredient, lieu, besoin, court(plat.getNom() + " - " + motif), venteId);
            ConsommationIngredient c = new ConsommationIngredient();
            c.setPlat(plat);
            c.setIngredient(ingredient);
            c.setSource(source);
            c.setSourceId(sourceId);
            c.setLieu(lieu);
            c.setQuantite(besoin);
            c.setManque(manque);
            c.setCout(cout.setScale(2, RoundingMode.HALF_UP));
            c.setDateSortie(maintenant);
            consommations.save(c);
            total = total.add(cout);
            if (manque.signum() > 0) {
                manques.add(ingredient.getNom() + " : " + manque.stripTrailingZeros().toPlainString()
                        + " " + (ingredient.getUnite() == null ? "unite(s)" : ingredient.getUnite()));
            }
        }
        return new Sortie(total, manques);
    }

    /**
     * Une part de la ligne ({@code detachee} sur {@code avant}) est reglee a part : elle emporte
     * ses ingredients, pour qu'annuler le reste ne touche pas a ce qui est vendu.
     */
    public void partager(SortieLot.Source source, Long sourceId, Long partId, BigDecimal detachee, BigDecimal avant) {
        for (ConsommationIngredient c : consommations.utilisees(source, sourceId)) {
            ConsommationIngredient part = new ConsommationIngredient();
            part.setPlat(c.getPlat());
            part.setIngredient(c.getIngredient());
            part.setSource(source);
            part.setSourceId(partId);
            part.setLieu(c.getLieu());
            part.setDateSortie(c.getDateSortie());
            part.setQuantite(prorata(c.getQuantite(), detachee, avant));
            part.setManque(prorata(c.getManque(), detachee, avant));
            part.setCout(prorata(c.getCout(), detachee, avant));
            c.setQuantite(c.getQuantite().subtract(part.getQuantite()));
            c.setManque(c.getManque().subtract(part.getManque()));
            c.setCout(c.getCout().subtract(part.getCout()));
            consommations.save(part);
        }
    }

    private static BigDecimal prorata(BigDecimal valeur, BigDecimal detachee, BigDecimal avant) {
        return valeur.multiply(detachee).divide(avant, valeur.scale(), RoundingMode.HALF_UP);
    }

    /** Ingredients pris par ces lignes, a verrouiller d'un coup avant de toutes les annuler. */
    @Transactional(readOnly = true)
    public List<Article> ingredientsPris(SortieLot.Source source, Collection<Long> sourceIds) {
        return sourceIds.stream().flatMap(id -> consommations.utilisees(source, id).stream())
                .map(ConsommationIngredient::getIngredient).distinct().toList();
    }

    /**
     * Plat annule. Avant la preparation, ses ingredients reviennent en stock et
     * dans leurs lots ; ensuite ils sont perdus, au cout ou ils etaient sortis.
     */
    public void annuler(SortieLot.Source source, Long sourceId, boolean perdus, String motif) {
        List<ConsommationIngredient> prises = consommations.utilisees(source, sourceId);
        if (prises.isEmpty()) {
            return;
        }
        stockService.verrouiller(prises.stream().map(ConsommationIngredient::getIngredient).toList());
        for (ConsommationIngredient c : prises) {
            Article ingredient = c.getIngredient();
            BigDecimal sorti = c.getQuantite().subtract(c.getManque());
            String texte = court(c.getPlat().getNom() + " - " + motif);
            if (perdus) {
                if (sorti.signum() > 0) {
                    stockService.retourClientAbime(ingredient, c.getLieu(), sorti,
                            LotService.unitaire(c.getCout(), c.getQuantite()), texte, texte, null);
                }
                c.setEtat(ConsommationIngredient.Etat.PERDUE);
            } else {
                if (sorti.signum() > 0) {
                    stockService.appliquer(ingredient, c.getLieu(), TypeMouvementStock.RETOUR, sorti, null, texte, null);
                }
                lotsService.restituer(ingredient, c.getQuantite(), source, sourceId, ingredient.getPrixAchat());
                c.setEtat(ConsommationIngredient.Etat.RENDUE);
            }
        }
    }

    /** Vente directe annulee : la vente remet elle-meme stock et lots ; vrai si elle avait pris des ingredients. */
    public boolean rendreVente(Long venteId) {
        List<ConsommationIngredient> prises = consommations.utilisees(SortieLot.Source.VENTE, venteId);
        prises.forEach(c -> c.setEtat(ConsommationIngredient.Etat.RENDUE));
        return !prises.isEmpty();
    }

    private static String court(String texte) {
        return texte.length() > 255 ? texte.substring(0, 255) : texte;
    }

    private Article charger(Long id) {
        return articles.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Article", id));
    }
}
