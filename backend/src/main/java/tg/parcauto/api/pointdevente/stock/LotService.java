package tg.parcauto.api.pointdevente.stock;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.pointdevente.catalogue.Article;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;

/**
 * Cout d'achat par lot, premier entre premier sorti.
 * <p>
 * Les lots portent le cout du stock pas encore vendu (stock actuel moins
 * reserve). Une vente les consomme des l'encaissement, part a remettre plus
 * tard comprise : son cout, donc sa marge, est fige a sa date et ne bouge plus
 * a la livraison. Les remises, transferts et deplacements de reservation ne
 * touchent pas aux lots ; une annulation remet chaque quantite dans son lot.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class LotService {

    private final LotStockRepository lots;
    private final SortieLotRepository sorties;

    /** Une entree ouvre un lot ; elle couvre d'abord ce qui a ete vendu avant d'arriver. */
    public void entrer(Article article, BigDecimal quantite, BigDecimal coutUnitaire,
                       LotStock.Origine origine, String reference) {
        if (quantite == null || quantite.signum() <= 0) {
            return;
        }
        LotStock lot = new LotStock();
        lot.setArticle(article);
        lot.setDateEntree(Instant.now());
        lot.setOrigine(origine);
        lot.setReference(reference == null || reference.isBlank() ? null
                : reference.length() > 255 ? reference.substring(0, 255) : reference.trim());
        lot.setCoutUnitaire(coutUnitaire != null ? coutUnitaire : article.getPrixAchat());
        lot.setQuantiteInitiale(quantite);
        lot.setQuantiteRestante(quantite);
        lots.save(lot);

        BigDecimal reste = quantite;
        for (SortieLot attente : sorties.aCouvrir(article.getId())) {
            if (reste.signum() <= 0) {
                break;
            }
            BigDecimal pris = attente.getQuantite().min(reste);
            if (pris.compareTo(attente.getQuantite()) < 0) {
                // Couverte en partie : la part couverte devient sa propre sortie, rattachee au lot.
                attente.setQuantite(attente.getQuantite().subtract(pris));
                SortieLot couverte = copie(attente, pris);
                couverte.setLot(lot);
                sorties.save(couverte);
            } else {
                attente.setLot(lot);
            }
            reste = reste.subtract(pris);
        }
        lot.setQuantiteRestante(reste);
    }

    /**
     * Prend {@code quantite} aux lots les plus anciens et renvoie son cout total.
     * Au-dela des lots, le reste est compte au dernier cout connu ; {@code aCouvrir}
     * vrai s'il sera couvert par une entree a venir (vente sur arrivage), faux s'il
     * ne le sera pas (vente hors ligne au-dela du stock, dont le manque est signale au gerant).
     */
    public BigDecimal consommer(Article article, BigDecimal quantite, SortieLot.Source source, Long sourceId,
                                boolean aCouvrir) {
        BigDecimal cout = BigDecimal.ZERO;
        if (quantite == null || quantite.signum() <= 0) {
            return cout;
        }
        BigDecimal reste = quantite;
        Instant maintenant = Instant.now();
        for (LotStock lot : lots.ouverts(article.getId())) {
            if (reste.signum() <= 0) {
                break;
            }
            BigDecimal pris = lot.getQuantiteRestante().min(reste);
            lot.setQuantiteRestante(lot.getQuantiteRestante().subtract(pris));
            SortieLot s = sortie(article, lot, source, sourceId, pris, lot.getCoutUnitaire(), false, maintenant);
            cout = cout.add(s.cout());
            reste = reste.subtract(pris);
        }
        if (reste.signum() > 0) {
            SortieLot s = sortie(article, null, source, sourceId, reste, article.getPrixAchat(), aCouvrir, maintenant);
            cout = cout.add(s.cout());
        }
        return cout;
    }

    /**
     * Remet {@code quantite} de ce qu'une source a pris, en commencant par ses
     * sorties les plus recentes. Ce qu'aucune sortie ne couvre (ligne scindee,
     * vente anterieure aux lots) ouvre un lot de retour a {@code coutSiInconnu}.
     */
    public void restituer(Article article, BigDecimal quantite, SortieLot.Source source, Long sourceId,
                          BigDecimal coutSiInconnu) {
        if (quantite == null || quantite.signum() <= 0) {
            return;
        }
        BigDecimal reste = quantite;
        for (SortieLot s : sorties.deLaSource(source, sourceId, article.getId())) {
            if (reste.signum() <= 0) {
                break;
            }
            BigDecimal pris = s.getQuantite().min(reste);
            rendre(s, pris);
            reste = reste.subtract(pris);
        }
        if (reste.signum() > 0) {
            entrer(article, reste, coutSiInconnu, LotStock.Origine.RETOUR, "Retour");
        }
    }

    /** Annulation d'une vente entiere : tout ce qu'elle a pris revient dans ses lots. */
    public void restituerTout(SortieLot.Source source, Long sourceId) {
        for (SortieLot s : sorties.deLaSource(source, sourceId, null)) {
            rendre(s, s.getQuantite());
        }
    }

    public record Lot(Long id, Instant dateEntree, LotStock.Origine origine, String reference,
                      BigDecimal coutUnitaire, BigDecimal quantiteInitiale, BigDecimal quantiteRestante) {
        static Lot de(LotStock l) {
            return new Lot(l.getId(), l.getDateEntree(), l.getOrigine(), l.getReference(), l.getCoutUnitaire(),
                    l.getQuantiteInitiale(), l.getQuantiteRestante());
        }
    }

    /**
     * Lots d'un article : les plus recents d'abord, la quantite et la valeur du
     * stock encore a vendre, le cout de la prochaine unite vendue et ce qui a ete
     * vendu au-dela du stock en attendant une reception.
     */
    public record LotsArticle(Long articleId, BigDecimal quantite, BigDecimal valeur, BigDecimal coutProchaineVente,
                              BigDecimal aCouvrir, List<Lot> lots) {
    }

    @Transactional(readOnly = true)
    public LotsArticle lotsDe(Long articleId) {
        List<LotStock> ouverts = lots.ouverts(articleId);
        BigDecimal quantite = BigDecimal.ZERO;
        BigDecimal valeur = BigDecimal.ZERO;
        for (LotStock l : ouverts) {
            quantite = quantite.add(l.getQuantiteRestante());
            if (l.getCoutUnitaire() != null) {
                valeur = valeur.add(l.getCoutUnitaire().multiply(l.getQuantiteRestante()));
            }
        }
        BigDecimal aCouvrir = sorties.aCouvrir(articleId).stream()
                .map(SortieLot::getQuantite).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new LotsArticle(articleId, quantite, valeur.setScale(2, RoundingMode.HALF_UP),
                ouverts.isEmpty() ? null : ouverts.get(0).getCoutUnitaire(), aCouvrir,
                lots.findTop100ByArticleIdOrderByDateEntreeDescIdDesc(articleId).stream().map(Lot::de).toList());
    }

    /** Cout unitaire d'une ligne a partir de son cout total ; nul si la ligne est vide. */
    public static BigDecimal unitaire(BigDecimal coutTotal, BigDecimal quantite) {
        if (coutTotal == null || quantite == null || quantite.signum() == 0) {
            return null;
        }
        return coutTotal.divide(quantite, 6, RoundingMode.HALF_UP);
    }

    private void rendre(SortieLot s, BigDecimal pris) {
        if (s.getLot() != null) {
            s.getLot().setQuantiteRestante(s.getLot().getQuantiteRestante().add(pris));
        }
        // Sans lot : la vente au-dela du stock est simplement effacee.
        if (pris.compareTo(s.getQuantite()) >= 0) {
            sorties.delete(s);
        } else {
            s.setQuantite(s.getQuantite().subtract(pris));
        }
    }

    private SortieLot sortie(Article article, LotStock lot, SortieLot.Source source, Long sourceId,
                             BigDecimal quantite, BigDecimal cout, boolean aCouvrir, Instant date) {
        SortieLot s = new SortieLot();
        s.setArticle(article);
        s.setLot(lot);
        s.setSource(source);
        s.setSourceId(sourceId);
        s.setQuantite(quantite);
        s.setCoutUnitaire(cout);
        s.setACouvrir(aCouvrir);
        s.setDateSortie(date);
        return sorties.save(s);
    }

    private static SortieLot copie(SortieLot modele, BigDecimal quantite) {
        SortieLot s = new SortieLot();
        s.setArticle(modele.getArticle());
        s.setSource(modele.getSource());
        s.setSourceId(modele.getSourceId());
        s.setQuantite(quantite);
        s.setCoutUnitaire(modele.getCoutUnitaire());
        s.setACouvrir(modele.isACouvrir());
        s.setDateSortie(modele.getDateSortie());
        return s;
    }
}
