package tg.parcauto.api.marketplace;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.pointdevente.restauration.Commande;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.catalogue.ArticleRepository;
import tg.parcauto.api.pointdevente.stock.StockService;
import tg.parcauto.api.pointdevente.stock.TypeMouvementStock;

import java.math.BigDecimal;

/**
 * Stock reserve par une commande en ligne, puis rendu si elle est annulee.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ReservationStockEnLigneService {

    private final OffreRepository offreRepository;
    private final OffreService offreService;
    private final ArticleRepository articleRepository;
    private final StockService stockService;
    private final tg.parcauto.api.pointdevente.stock.LotService lotsService;
    private final tg.parcauto.api.pointdevente.lieu.LieuStockService lieux;

    void reserver(Offre offre, LigneCommandeEnLigne ligne, String numero, boolean enCaisse) {
        int quantite = ligne.getQuantite();
        if (offre.getType() == Offre.Type.ARTICLE) {
            Article article = offreService.article(offre);
            if (article == null) {
                throw new BusinessException(offre.getTitre() + " n'est plus disponible");
            }
            ligne.setArticleId(article.getId());
            if (enCaisse) {
                // Le stock sortira avec le point de vente (envoi en cuisine ou encaissement) : on verifie seulement.
                BigDecimal disponible = lieux.disponibleEnLigne(article);
                if (article.isSuiviStock() && disponible.compareTo(BigDecimal.valueOf(quantite)) < 0) {
                    throw new BusinessException("Stock insuffisant pour " + offre.getTitre() + " : "
                            + disponible.max(BigDecimal.ZERO).stripTrailingZeros().toPlainString() + " disponible(s)");
                }
            } else if (article.isSuiviStock()) {
                var sortie = stockService.appliquer(article, lieux.lieuEnLigne(article, BigDecimal.valueOf(quantite)),
                        TypeMouvementStock.VENTE, BigDecimal.valueOf(quantite),
                        article.getPrixAchat(), "Commande en ligne " + numero, null);
                // Le cout suit les lots les plus anciens, comme une vente en caisse.
                lotsService.consommer(article, BigDecimal.valueOf(quantite),
                        tg.parcauto.api.pointdevente.stock.SortieLot.Source.MOUVEMENT, sortie.getId(), false);
            }
        } else if (offre.getStock() != null) {
            // Deux clients sur la derniere unite : un seul passe.
            if (offreRepository.retirerStock(offre.getId(), quantite) == 0) {
                Integer reste = offreRepository.findById(offre.getId()).map(Offre::getStock).orElse(0);
                throw new BusinessException("Stock insuffisant pour " + offre.getTitre() + " : "
                        + Math.max(0, reste == null ? 0 : reste) + " disponible(s)");
            }
        }
    }

    /** Annulation : ce qui avait ete reserve retourne en stock (rien n'a ete reserve pour la caisse). */
    void liberer(CommandeEnLigne commande) {
        if (commande.isEnCaisse()) {
            return;
        }
        for (LigneCommandeEnLigne ligne : commande.getLignes()) {
            if (ligne.getArticleId() != null) {
                articleRepository.findById(ligne.getArticleId())
                        .filter(Article::isSuiviStock)
                        .ifPresent(article -> {
                            var sortie = stockService.mouvementDuMotif(article, "Commande en ligne " + commande.getNumero());
                            BigDecimal quantite = BigDecimal.valueOf(ligne.getQuantite());
                            stockService.appliquer(article, sortie == null ? null : sortie.getLieu(),
                                    TypeMouvementStock.RETOUR, quantite, article.getPrixAchat(),
                                    "Annulation de la commande en ligne " + commande.getNumero(), null);
                            // Ce qui revient retrouve le lot d'ou il etait sorti.
                            lotsService.restituer(article, quantite, tg.parcauto.api.pointdevente.stock.SortieLot.Source.MOUVEMENT,
                                    sortie == null ? -1L : sortie.getId(), article.getPrixAchat());
                        });
            } else if (ligne.getOffreId() != null) {
                offreRepository.findById(ligne.getOffreId())
                        .filter(o -> o.getType() == Offre.Type.LIBRE && o.getStock() != null)
                        .ifPresent(o -> o.setStock(o.getStock() + ligne.getQuantite()));
            }
        }
    }
}
