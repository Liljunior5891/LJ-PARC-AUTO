package tg.parcauto.api.pointdevente.financement;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import tg.parcauto.api.pointdevente.vente.LigneVente;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

/** Lectures des ventes, reglements et lots dont se nourrissent les comptes speciaux. */
public interface MouvementsFinancesRepository extends Repository<LigneVente, Long> {

    /**
     * [articleId, venteId, numero, dateVente, cout d'achat de la ligne, total du ticket, reste du]
     * des lignes de ventes validees des produits donnes, depuis une date.
     */
    @Query("""
            select l.article.id, v.id, v.numero, v.dateVente, l.quantite * coalesce(l.prixAchat, 0), v.total, v.resteDu
            from LigneVente l join l.vente v
            where l.article.id in :articles and v.dateVente >= :depuis
              and v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            order by v.dateVente, v.id
            """)
    List<Object[]> lignesVendues(@Param("articles") Collection<Long> articles, @Param("depuis") Instant depuis);

    /** [articleId, venteId, date, total de la ligne, total du ticket] des ventes validees d'une session de caisse. */
    @Query("""
            select l.article.id, v.id, v.dateVente, coalesce(l.total, 0), v.total
            from LigneVente l join l.vente v
            where v.session.id = :sessionId
              and v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            """)
    List<Object[]> lignesDeSession(@Param("sessionId") Long sessionId);

    /** [articleId, quantite vendue, chiffre d'affaires, cout d'achat] des ventes validees d'une periode. */
    @Query("""
            select l.article.id, sum(l.quantite), sum(coalesce(l.total, 0)), sum(l.quantite * coalesce(l.prixAchat, 0))
            from LigneVente l join l.vente v
            where l.article.id in :articles and v.dateVente >= :debut and v.dateVente < :fin
              and v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            group by l.article.id
            """)
    List<Object[]> ventesParArticle(@Param("articles") Collection<Long> articles, @Param("debut") Instant debut,
                                    @Param("fin") Instant fin);

    /** [venteId, date, montant] des reglements valides des ventes donnees (ventes a credit). */
    @Query("""
            select r.vente.id, r.dateReglement, r.montant from ReglementClient r
            where r.vente.id in :ventes
              and r.statut = tg.parcauto.api.pointdevente.materiaux.ReglementClient.Statut.VALIDE
            """)
    List<Object[]> reglements(@Param("ventes") Collection<Long> ventes);

    /** [articleId, valeur au cout] du stock pas encore vendu des produits donnes. */
    @Query("""
            select l.article.id, sum(l.quantiteRestante * coalesce(l.coutUnitaire, 0)) from LotStock l
            where l.article.id in :articles and l.quantiteRestante > 0
            group by l.article.id
            """)
    List<Object[]> valeurStock(@Param("articles") Collection<Long> articles);

    /**
     * [articleId, date, origine, reference, valeur] des lots ouverts par une entree
     * (reception, entree manuelle) ou un surplus d'inventaire, depuis une date.
     */
    @Query("""
            select l.article.id, l.dateEntree, l.origine, l.reference, l.quantiteInitiale * coalesce(l.coutUnitaire, 0)
            from LotStock l
            where l.article.id in :articles and l.dateEntree >= :depuis
              and l.origine in (tg.parcauto.api.pointdevente.stock.LotStock.Origine.ENTREE,
                                tg.parcauto.api.pointdevente.stock.LotStock.Origine.INVENTAIRE)
            """)
    List<Object[]> entrees(@Param("articles") Collection<Long> articles, @Param("depuis") Instant depuis);

    /**
     * [articleId, date, type, motif, quantite (negative), cout unitaire] des sorties hors vente :
     * pertes et casse (rendus abimes compris), sorties, manques d'inventaire.
     */
    @Query("""
            select m.article.id, m.dateMouvement, m.type, m.motif, m.quantite, m.coutUnitaire from MouvementStock m
            where m.article.id in :articles and m.dateMouvement >= :depuis and m.quantite < 0
              and m.type in (tg.parcauto.api.pointdevente.stock.TypeMouvementStock.PERTE,
                             tg.parcauto.api.pointdevente.stock.TypeMouvementStock.SORTIE,
                             tg.parcauto.api.pointdevente.stock.TypeMouvementStock.INVENTAIRE)
            """)
    List<Object[]> sortiesHorsVente(@Param("articles") Collection<Long> articles, @Param("depuis") Instant depuis);

    /** [articleId, valeur] des pertes nettes de la periode (sorties hors vente au cout), tous produits. */
    @Query("""
            select m.article.id, sum(-m.quantite * coalesce(m.coutUnitaire, 0)) from MouvementStock m
            where m.dateMouvement >= :debut and m.dateMouvement < :fin and m.quantite < 0
              and m.type in (tg.parcauto.api.pointdevente.stock.TypeMouvementStock.PERTE,
                             tg.parcauto.api.pointdevente.stock.TypeMouvementStock.SORTIE,
                             tg.parcauto.api.pointdevente.stock.TypeMouvementStock.INVENTAIRE)
            group by m.article.id
            """)
    List<Object[]> pertesParArticle(@Param("debut") Instant debut, @Param("fin") Instant fin);

    /** [articleId, valeur] des surplus d'inventaire de la periode, tous produits. */
    @Query("""
            select l.article.id, sum(l.quantiteInitiale * coalesce(l.coutUnitaire, 0)) from LotStock l
            where l.dateEntree >= :debut and l.dateEntree < :fin
              and l.origine = tg.parcauto.api.pointdevente.stock.LotStock.Origine.INVENTAIRE
            group by l.article.id
            """)
    List<Object[]> surplusParArticle(@Param("debut") Instant debut, @Param("fin") Instant fin);

    /** [articleId, numero, valeur restant a recevoir] des commandes fournisseurs en cours. */
    @Query("""
            select l.article.id, c.numero, (l.quantite - coalesce(l.quantiteRecue, 0)) * coalesce(l.coutUnitaire, 0)
            from LigneCommandeFournisseur l join l.commande c
            where l.article.id in :articles
              and c.statut in (tg.parcauto.api.pointdevente.approvisionnement.CommandeFournisseur.Statut.EN_COURS,
                               tg.parcauto.api.pointdevente.approvisionnement.CommandeFournisseur.Statut.PARTIELLE)
              and l.quantite > coalesce(l.quantiteRecue, 0)
            """)
    List<Object[]> commandesEnCours(@Param("articles") Collection<Long> articles);
}
