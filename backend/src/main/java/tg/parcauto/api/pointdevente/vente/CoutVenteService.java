package tg.parcauto.api.pointdevente.vente;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.pointdevente.stock.SortieLot;
import tg.parcauto.api.pointdevente.stock.SortieLotRepository;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Cout d'achat d'une vente, ligne par ligne, tel que le FIFO l'a fige a l'encaissement :
 * cout unitaire, marge, et lots d'achat d'ou la marchandise est sortie.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CoutVenteService {

    private final VenteService ventes;
    private final SortieLotRepository sorties;

    /** Quantite prise a un lot (en unite de base de l'article), a son cout d'achat. */
    public record Lot(Instant dateEntree, String reference, BigDecimal quantite, BigDecimal coutUnitaire,
                      BigDecimal coutTotal,
                      /** Vendu au-dela du stock : compte au dernier cout connu, en attente d'un arrivage. */
                      boolean horsStock) {
    }

    /** Une ligne du ticket, dans le meme ordre. Cout nul : article sans prix d'achat connu. */
    public record Ligne(Long articleId, String libelle, BigDecimal quantite, BigDecimal total,
                        BigDecimal coutUnitaire, BigDecimal coutTotal, BigDecimal marge,
                        /** Le prix d'achat a change entre les lots vendus. */
                        boolean plusieursCouts, List<Lot> lots) {
    }

    public record Couts(BigDecimal total, BigDecimal coutTotal, BigDecimal marge, BigDecimal tauxMarge,
                        boolean coutIncomplet, List<Ligne> lignes) {
    }

    public Couts couts(Long venteId, UtilisateurPrincipal utilisateur) {
        Vente vente = ventes.detail(venteId, utilisateur);
        List<SortieLot> prises = new ArrayList<>(sorties.deLaSource(SortieLot.Source.VENTE, venteId, null));
        prises.sort(Comparator.comparing(SortieLot::getDateSortie).thenComparing(SortieLot::getId));

        List<Ligne> lignes = new ArrayList<>();
        Set<Long> articlesVus = new HashSet<>();
        BigDecimal coutTotal = BigDecimal.ZERO;
        boolean incomplet = false;
        // Memes lignes que le ticket : une ligne entierement soldee n'est plus vendue.
        for (LigneVente l : vente.getLignes()) {
            if (l.getQuantite().signum() <= 0) {
                continue;
            }
            Long articleId = l.getArticle().getId();
            BigDecimal cout = l.getPrixAchat() == null ? null
                    : l.getPrixAchat().multiply(l.getQuantite()).setScale(0, RoundingMode.HALF_UP);
            if (cout == null) {
                incomplet = true;
            } else {
                coutTotal = coutTotal.add(cout);
            }
            // Les lots sont suivis par article : deux lignes du meme article les partagent, montres une fois.
            List<Lot> lots = articlesVus.add(articleId)
                    ? prises.stream().filter(s -> s.getArticle().getId().equals(articleId)).map(CoutVenteService::lot).toList()
                    : List.of();
            boolean plusieurs = lots.stream().map(Lot::coutUnitaire).filter(c -> c != null)
                    .map(BigDecimal::stripTrailingZeros).distinct().count() > 1;
            lignes.add(new Ligne(articleId, l.getLibelle(), l.getQuantite(), l.getTotal(),
                    l.getPrixAchat(), cout, cout == null ? null : l.getTotal().subtract(cout), plusieurs, lots));
        }
        BigDecimal marge = vente.getTotal().subtract(coutTotal);
        BigDecimal taux = vente.getTotal().signum() == 0 ? null
                : marge.multiply(BigDecimal.valueOf(100)).divide(vente.getTotal(), 1, RoundingMode.HALF_UP);
        return new Couts(vente.getTotal(), coutTotal, marge, taux, incomplet, lignes);
    }

    private static Lot lot(SortieLot s) {
        BigDecimal cout = s.getCoutUnitaire() == null ? null
                : s.getCoutUnitaire().multiply(s.getQuantite()).setScale(0, RoundingMode.HALF_UP);
        return new Lot(s.getLot() == null ? null : s.getLot().getDateEntree(),
                s.getLot() == null ? null : s.getLot().getReference(),
                s.getQuantite(), s.getCoutUnitaire(), cout, s.getLot() == null);
    }
}
