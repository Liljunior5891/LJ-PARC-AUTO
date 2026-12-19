package tg.parcauto.api.pointdevente.vente;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Ventes et agregats de caisse. Les requetes JPQL sont cloisonnees par
 * Hibernate : chaque total ne porte que sur l'entreprise courante.
 */
public interface VenteRepository extends JpaRepository<Vente, Long> {

    @EntityGraph(attributePaths = {"lignes", "session"})
    @Query("select v from Vente v where v.id = :id")
    Optional<Vente> detail(@Param("id") Long id);

    Optional<Vente> findFirstByCleHorsLigne(String cleHorsLigne);

    @Query("""
            select v from Vente v
            where v.dateVente >= :debut and v.dateVente < :fin
            order by v.dateVente desc
            """)
    Page<Vente> periode(@Param("debut") Instant debut, @Param("fin") Instant fin, Pageable pageable);

    /** [id de la vente, remises faites sur ses produits], hors remise du ticket ; ventes sans remise absentes. */
    @Query("""
            select l.vente.id, sum(l.remise) from LigneVente l
            where l.vente.dateVente >= :debut and l.vente.dateVente < :fin and l.remise > 0
            group by l.vente.id
            """)
    List<Object[]> remisesDesLignes(@Param("debut") Instant debut, @Param("fin") Instant fin);

    /** Ventes d'une periode, en ligne (Marketplace) ou au comptoir. */
    @Query("""
            select v from Vente v
            where v.dateVente >= :debut and v.dateVente < :fin and v.enLigne = :enLigne
            order by v.dateVente desc
            """)
    Page<Vente> periodeParCanal(@Param("debut") Instant debut, @Param("fin") Instant fin,
                                @Param("enLigne") boolean enLigne, Pageable pageable);

    /** Ventes d'une periode enregistrees sur l'une des caisses donnees (ce que voit un caissier). */
    @Query("""
            select v from Vente v
            where v.dateVente >= :debut and v.dateVente < :fin and v.session.caisse.id in :caisses
            order by v.dateVente desc
            """)
    Page<Vente> periodeDesCaisses(@Param("debut") Instant debut, @Param("fin") Instant fin,
                                  @Param("caisses") java.util.Collection<Long> caisses, Pageable pageable);

    @Query("""
            select v from Vente v
            where v.dateVente >= :debut and v.dateVente < :fin and v.enLigne = :enLigne
              and v.session.caisse.id in :caisses
            order by v.dateVente desc
            """)
    Page<Vente> periodeParCanalDesCaisses(@Param("debut") Instant debut, @Param("fin") Instant fin,
                                          @Param("enLigne") boolean enLigne,
                                          @Param("caisses") java.util.Collection<Long> caisses, Pageable pageable);

    Page<Vente> findBySessionIdOrderByDateVenteDesc(Long sessionId, Pageable pageable);

    /**
     * Liste des ventes avec tous ses filtres, chacun facultatif : session (sinon la periode),
     * canal, moyen de paiement, caissier, caisses permises et recherche ({@code q} en minuscules,
     * vide = aucune). Un filtre absent vaut null, ou '' pour le texte.
     */
    @Query(value = """
            select v from Vente v left join v.client c
            where (:sessionId is null or v.session.id = :sessionId)
              and (:sessionId is not null or (v.dateVente >= :debut and v.dateVente < :fin))
              and (:enLigne is null or v.enLigne = :enLigne)
              and (:mode is null or v.modePaiement = :mode)
              and (:caissier = '' or v.caissierNom = :caissier)
              and (:toutesCaisses = true or v.session.caisse.id in :caisses)
              and (:q = '' or lower(v.numero) like concat('%', :q, '%')
                   or lower(coalesce(v.clientNom, '')) like concat('%', :q, '%')
                   or lower(coalesce(c.nom, '')) like concat('%', :q, '%')
                   or lower(coalesce(c.telephone, '')) like concat('%', :q, '%'))
            order by v.dateVente desc
            """, countQuery = """
            select count(v) from Vente v left join v.client c
            where (:sessionId is null or v.session.id = :sessionId)
              and (:sessionId is not null or (v.dateVente >= :debut and v.dateVente < :fin))
              and (:enLigne is null or v.enLigne = :enLigne)
              and (:mode is null or v.modePaiement = :mode)
              and (:caissier = '' or v.caissierNom = :caissier)
              and (:toutesCaisses = true or v.session.caisse.id in :caisses)
              and (:q = '' or lower(v.numero) like concat('%', :q, '%')
                   or lower(coalesce(v.clientNom, '')) like concat('%', :q, '%')
                   or lower(coalesce(c.nom, '')) like concat('%', :q, '%')
                   or lower(coalesce(c.telephone, '')) like concat('%', :q, '%'))
            """)
    Page<Vente> rechercher(@Param("sessionId") Long sessionId, @Param("debut") Instant debut, @Param("fin") Instant fin,
                       @Param("enLigne") Boolean enLigne, @Param("mode") ModePaiementPdv mode,
                       @Param("caissier") String caissier, @Param("toutesCaisses") boolean toutesCaisses,
                       @Param("caisses") java.util.Collection<Long> caisses, @Param("q") String q, Pageable pageable);

    /** Nombre de ventes validees, leur total et ce qui reste du, avec les memes filtres que {@link #rechercher}. */
    @Query("""
            select count(v), coalesce(sum(v.total), 0), coalesce(sum(v.resteDu), 0)
            from Vente v left join v.client c
            where (:sessionId is null or v.session.id = :sessionId)
              and (:sessionId is not null or (v.dateVente >= :debut and v.dateVente < :fin))
              and (:enLigne is null or v.enLigne = :enLigne)
              and (:mode is null or v.modePaiement = :mode)
              and (:caissier = '' or v.caissierNom = :caissier)
              and (:toutesCaisses = true or v.session.caisse.id in :caisses)
              and (:q = '' or lower(v.numero) like concat('%', :q, '%')
                   or lower(coalesce(v.clientNom, '')) like concat('%', :q, '%')
                   or lower(coalesce(c.nom, '')) like concat('%', :q, '%')
                   or lower(coalesce(c.telephone, '')) like concat('%', :q, '%'))
              and v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            """)
    java.util.List<Object[]> totaux(@Param("sessionId") Long sessionId, @Param("debut") Instant debut, @Param("fin") Instant fin,
                       @Param("enLigne") Boolean enLigne, @Param("mode") ModePaiementPdv mode,
                       @Param("caissier") String caissier, @Param("toutesCaisses") boolean toutesCaisses,
                       @Param("caisses") java.util.Collection<Long> caisses, @Param("q") String q);

    /** Caissiers ayant vendu sur la periode (ou la session), pour le filtre de la liste. */
    @Query("""
            select distinct v.caissierNom from Vente v
            where (:sessionId is null or v.session.id = :sessionId)
              and (:sessionId is not null or (v.dateVente >= :debut and v.dateVente < :fin))
              and (:toutesCaisses = true or v.session.caisse.id in :caisses)
            order by v.caissierNom
            """)
    java.util.List<String> caissiers(@Param("sessionId") Long sessionId, @Param("debut") Instant debut,
                                     @Param("fin") Instant fin, @Param("toutesCaisses") boolean toutesCaisses,
                                     @Param("caisses") java.util.Collection<Long> caisses);

    /** Ventes d'une session dont le numero ou le client contient {@code q} (deja en minuscules). */
    @Query("""
            select v from Vente v left join v.client c
            where v.session.id = :sessionId
              and (lower(v.numero) like concat('%', :q, '%')
                   or lower(coalesce(v.clientNom, '')) like concat('%', :q, '%')
                   or lower(coalesce(c.nom, '')) like concat('%', :q, '%')
                   or lower(coalesce(c.telephone, '')) like concat('%', :q, '%'))
            order by v.dateVente desc
            """)
    Page<Vente> deLaSession(@Param("sessionId") Long sessionId, @Param("q") String q, Pageable pageable);

    /** Ventes validees dont il reste a remettre, les plus anciennes d'abord ; {@code clientId} nul : tous. */
    @Query("""
            select distinct v from Vente v join v.lignes l
            where v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
              and l.quantiteLivree < l.quantite
              and (:clientId is null or v.client.id = :clientId)
              and (:q = '' or lower(v.numero) like concat('%', :q, '%')
                   or lower(coalesce(v.clientNom, '')) like concat('%', :q, '%'))
            order by v.dateVente
            """)
    Page<Vente> aLivrer(@Param("q") String q, @Param("clientId") Long clientId, Pageable pageable);

    /** Ventes qui ont un bon de livraison ou un solde, les plus recentes d'abord : leurs documents restent accessibles. */
    @Query("""
            select v from Vente v
            where (exists (select b.id from tg.parcauto.api.pointdevente.materiaux.BonLivraison b where b.vente = v)
                   or exists (select s.id from tg.parcauto.api.pointdevente.materiaux.SoldeReste s where s.vente = v))
              and (:clientId is null or v.client.id = :clientId)
              and (:q = '' or lower(v.numero) like concat('%', :q, '%')
                   or lower(coalesce(v.clientNom, '')) like concat('%', :q, '%'))
            order by v.dateVente desc
            """)
    Page<Vente> avecDocuments(@Param("q") String q, @Param("clientId") Long clientId, Pageable pageable);

    /** {@link #aLivrer}, limite aux ventes des caisses donnees. */
    @Query("""
            select distinct v from Vente v join v.lignes l
            where v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
              and l.quantiteLivree < l.quantite
              and v.session.caisse.id in :caisses
              and (:clientId is null or v.client.id = :clientId)
              and (:q = '' or lower(v.numero) like concat('%', :q, '%')
                   or lower(coalesce(v.clientNom, '')) like concat('%', :q, '%'))
            order by v.dateVente
            """)
    Page<Vente> aLivrerDesCaisses(@Param("q") String q, @Param("clientId") Long clientId,
                                  @Param("caisses") java.util.Collection<Long> caisses, Pageable pageable);

    /** {@link #avecDocuments}, limite aux ventes des caisses donnees. */
    @Query("""
            select v from Vente v
            where (exists (select b.id from tg.parcauto.api.pointdevente.materiaux.BonLivraison b where b.vente = v)
                   or exists (select s.id from tg.parcauto.api.pointdevente.materiaux.SoldeReste s where s.vente = v))
              and v.session.caisse.id in :caisses
              and (:clientId is null or v.client.id = :clientId)
              and (:q = '' or lower(v.numero) like concat('%', :q, '%')
                   or lower(coalesce(v.clientNom, '')) like concat('%', :q, '%'))
            order by v.dateVente desc
            """)
    Page<Vente> avecDocumentsDesCaisses(@Param("q") String q, @Param("clientId") Long clientId,
                                        @Param("caisses") java.util.Collection<Long> caisses, Pageable pageable);

    /**
     * [mode, encaisse, nombre] des ventes validees d'une session : ce qui est
     * entre dans la caisse a la vente (le total, ou l'acompte d'une vente a credit).
     */
    @Query("""
            select v.modePaiement, coalesce(sum(v.montantPaye), 0), count(v) from Vente v
            where v.session.id = :sessionId and v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            group by v.modePaiement
            """)
    List<Object[]> totauxSession(@Param("sessionId") Long sessionId);

    /**
     * [chiffre d'affaires, credit accorde] des ventes validees d'une session. La part payee
     * avec le depot du client n'est pas du credit : elle est deduite comme l'encaisse.
     */
    @Query("""
            select coalesce(sum(v.total), 0),
                   coalesce(sum(case when v.total > v.montantPaye + v.payeParDepot
                                     then v.total - v.montantPaye - v.payeParDepot else 0 end), 0) from Vente v
            where v.session.id = :sessionId and v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            """)
    List<Object[]> chiffreSession(@Param("sessionId") Long sessionId);

    /** Ventes validees encore dues par un client, de la plus ancienne a la plus recente. */
    @Query("""
            select v from Vente v
            where v.client.id = :clientId and v.resteDu > 0
              and v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            order by v.dateVente, v.id
            """)
    List<Vente> duesDuClient(@Param("clientId") Long clientId);

    /** Ventes d'un client, les plus recentes d'abord. */
    Page<Vente> findByClientIdOrderByDateVenteDesc(Long clientId, Pageable pageable);

    @Query("""
            select count(v) from Vente v
            where v.session.id = :sessionId and v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.ANNULEE
            """)
    long annuleesSession(@Param("sessionId") Long sessionId);

    /** [produit, quantite, total, commandes] des ventes validees d'une session, du plus gros chiffre au plus petit. */
    @Query("""
            select l.libelle, sum(l.quantite), sum(case when coalesce(l.vente.totalBrut, 0) > 0 then l.total * l.vente.total / l.vente.totalBrut else l.total end), count(distinct v.id) from LigneVente l join l.vente v
            where v.session.id = :sessionId and v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            group by l.libelle order by sum(case when coalesce(l.vente.totalBrut, 0) > 0 then l.total * l.vente.total / l.vente.totalBrut else l.total end) desc
            """)
    List<Object[]> parProduitSession(@Param("sessionId") Long sessionId);

    /** [vendeur, total, nombre] des ventes validees d'une session, du plus gros chiffre au plus petit. */
    @Query("""
            select v.caissierNom, sum(v.total), count(v) from Vente v
            where v.session.id = :sessionId and v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            group by v.caissierNom order by sum(v.total) desc
            """)
    List<Object[]> parVendeurSession(@Param("sessionId") Long sessionId);

    /** [mode, total, nombre] des ventes validees sur une periode. */
    @Query("""
            select v.modePaiement, coalesce(sum(v.total), 0), count(v) from Vente v
            where v.dateVente >= :debut and v.dateVente < :fin
              and v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            group by v.modePaiement
            """)
    List<Object[]> totauxPeriode(@Param("debut") Instant debut, @Param("fin") Instant fin);

    /** [total, nombre] des ventes validees encaissees pour des commandes en ligne, sur une periode. */
    @Query("""
            select coalesce(sum(v.total), 0), count(v) from Vente v
            where v.dateVente >= :debut and v.dateVente < :fin and v.enLigne = true
              and v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            """)
    List<Object[]> totauxEnLigne(@Param("debut") Instant debut, @Param("fin") Instant fin);

    @Query("""
            select count(v) from Vente v
            where v.dateVente >= :debut and v.dateVente < :fin
              and v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.ANNULEE
            """)
    long annuleesPeriode(@Param("debut") Instant debut, @Param("fin") Instant fin);

    /**
     * [articleId, libelle, quantite, chiffre d'affaires, cout d'achat] des articles les plus vendus.
     * Ici comme dans les autres repartitions par produit ou categorie, le chiffre d'une ligne est net
     * de la remise faite sur tout le ticket, repartie au prorata des lignes.
     */
    @Query("""
            select l.article.id, l.libelle, sum(l.quantite), sum(case when coalesce(l.vente.totalBrut, 0) > 0 then l.total * l.vente.total / l.vente.totalBrut else l.total end),
                   coalesce(sum(l.quantite * coalesce(l.prixAchat, 0)), 0) from LigneVente l
            where l.vente.dateVente >= :debut and l.vente.dateVente < :fin
              and l.vente.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            group by l.article.id, l.libelle
            order by sum(case when coalesce(l.vente.totalBrut, 0) > 0 then l.total * l.vente.total / l.vente.totalBrut else l.total end) desc
            """)
    List<Object[]> meilleursArticles(@Param("debut") Instant debut, @Param("fin") Instant fin, Pageable pageable);

    /** [date de vente, total] des ventes validees, agregees par jour cote service. */
    @Query("""
            select v.dateVente, v.total from Vente v
            where v.dateVente >= :debut and v.dateVente < :fin
              and v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            """)
    List<Object[]> montantsPeriode(@Param("debut") Instant debut, @Param("fin") Instant fin);

    /**
     * [date de vente, total, cout d'achat] de chaque ticket valide de la periode :
     * le service en tire l'evolution (par jour ou par mois) et l'affluence par heure.
     */
    @Query("""
            select v.dateVente, v.total, coalesce(sum(l.quantite * coalesce(l.prixAchat, 0)), 0)
            from Vente v left join v.lignes l
            where v.dateVente >= :debut and v.dateVente < :fin
              and v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            group by v.id, v.dateVente, v.total
            """)
    List<Object[]> ticketsAvecCout(@Param("debut") Instant debut, @Param("fin") Instant fin);

    /** [categorie, couleur, icone, chiffre d'affaires] : la repartition des ventes par categorie. */
    @Query("""
            select c.nom, c.couleur, c.icone, sum(case when coalesce(l.vente.totalBrut, 0) > 0 then l.total * l.vente.total / l.vente.totalBrut else l.total end) from LigneVente l
            left join l.article a left join a.categorie c
            where l.vente.dateVente >= :debut and l.vente.dateVente < :fin
              and l.vente.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            group by c.nom, c.couleur, c.icone
            order by sum(case when coalesce(l.vente.totalBrut, 0) > 0 then l.total * l.vente.total / l.vente.totalBrut else l.total end) desc
            """)
    List<Object[]> ventesParCategorie(@Param("debut") Instant debut, @Param("fin") Instant fin);

    /** [code, produit, categorie, quantite (unite de base), chiffre d'affaires, cout d'achat] par produit vendu. */
    @Query("""
            select a.code, a.nom, c.nom, sum(l.quantiteBase), sum(case when coalesce(l.vente.totalBrut, 0) > 0 then l.total * l.vente.total / l.vente.totalBrut else l.total end),
                   coalesce(sum(l.quantite * coalesce(l.prixAchat, 0)), 0)
            from LigneVente l join l.article a left join a.categorie c
            where l.vente.dateVente >= :debut and l.vente.dateVente < :fin
              and l.vente.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            group by a.code, a.nom, c.nom
            order by sum(case when coalesce(l.vente.totalBrut, 0) > 0 then l.total * l.vente.total / l.vente.totalBrut else l.total end) desc
            """)
    List<Object[]> ventesParProduit(@Param("debut") Instant debut, @Param("fin") Instant fin);

    /** [categorie, quantite, chiffre d'affaires, cout d'achat] par categorie. */
    @Query("""
            select c.nom, sum(l.quantiteBase), sum(case when coalesce(l.vente.totalBrut, 0) > 0 then l.total * l.vente.total / l.vente.totalBrut else l.total end), coalesce(sum(l.quantite * coalesce(l.prixAchat, 0)), 0)
            from LigneVente l left join l.article a left join a.categorie c
            where l.vente.dateVente >= :debut and l.vente.dateVente < :fin
              and l.vente.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            group by c.nom
            order by sum(case when coalesce(l.vente.totalBrut, 0) > 0 then l.total * l.vente.total / l.vente.totalBrut else l.total end) desc
            """)
    List<Object[]> ventesCategoriesAvecCout(@Param("debut") Instant debut, @Param("fin") Instant fin);

    /** [vendeur, commandes validees, chiffre d'affaires, commandes annulees] par caissier ou serveur. */
    @Query("""
            select v.caissierNom,
                   sum(case when v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE then 1 else 0 end),
                   coalesce(sum(case when v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE then v.total else 0 end), 0),
                   sum(case when v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.ANNULEE then 1 else 0 end)
            from Vente v
            where v.dateVente >= :debut and v.dateVente < :fin
            group by v.caissierNom
            order by 3 desc
            """)
    List<Object[]> ventesParVendeur(@Param("debut") Instant debut, @Param("fin") Instant fin);

    /** Cout d'achat des articles vendus, pour la marge brute. */
    @Query("""
            select coalesce(sum(l.quantite * coalesce(l.prixAchat, 0)), 0) from LigneVente l
            where l.vente.dateVente >= :debut and l.vente.dateVente < :fin
              and l.vente.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            """)
    java.math.BigDecimal coutAchatPeriode(@Param("debut") Instant debut, @Param("fin") Instant fin);

    /**
     * [date, numero, caisse, caissier, mode, encaisse] de chaque vente validee qui a
     * fait entrer de l'argent (journaux de caisse et de banque).
     */
    @Query("""
            select v.dateVente, v.numero, c.nom, v.caissierNom, v.modePaiement, v.montantPaye from Vente v
            left join v.session s left join s.caisse c
            where v.dateVente >= :debut and v.dateVente < :fin and v.montantPaye > 0
              and v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            order by v.dateVente, v.id
            """)
    List<Object[]> encaissements(@Param("debut") Instant debut, @Param("fin") Instant fin);

    /**
     * [jour a Lome, chiffre d'affaires, cout d'achat] des ventes validees, jour par
     * jour (fonds de reserve). Requete native : l'entreprise est filtree ici.
     */
    @Query(nativeQuery = true, value = """
            select t.jour, coalesce(sum(t.total), 0), coalesce(sum(t.cout), 0) from (
                select cast(v.date_vente at time zone 'Africa/Lome' as date) as jour, v.total,
                       (select coalesce(sum(l.quantite * coalesce(l.prix_achat, 0)), 0)
                          from pdv_ligne_vente l where l.vente_id = v.id) as cout
                from pdv_vente v
                where v.entreprise_id = :entreprise and v.statut = 'VALIDEE'
                  and v.date_vente >= :debut and v.date_vente < :fin
            ) t
            group by t.jour
            order by t.jour
            """)
    List<Object[]> margeParJour(@Param("entreprise") Long entreprise, @Param("debut") Instant debut,
                                @Param("fin") Instant fin);

    /** Date de la premiere vente validee, ou nul : point de depart des parts mensuelles des associes. */
    @Query("select min(v.dateVente) from Vente v where v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE")
    Instant premiereVente();

    /** [clientId, total] des achats valides payes avec le depot de chaque client. */
    @Query("""
            select v.client.id, coalesce(sum(v.payeParDepot), 0) from Vente v
            where v.client.id in :ids and v.payeParDepot > 0
              and v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            group by v.client.id
            """)
    List<Object[]> payesParDepot(@Param("ids") java.util.Collection<Long> ids);

    /** Achats valides d'un client payes (en partie) avec son depot, les plus recents d'abord. */
    @Query("""
            select v from Vente v
            where v.client.id = :client and v.payeParDepot > 0
              and v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            order by v.dateVente desc
            """)
    List<Vente> achatsParDepot(@Param("client") Long clientId);

    /** Ventes recentes confirmees par le caissier sur le stock reserve ou au-dela du stock, pour le gerant. */
    List<Vente> findTop30ByStockForceIsNotNullAndStatutAndDateVenteAfterOrderByDateVenteDesc(Vente.Statut statut,
                                                                                            java.time.Instant depuis);

    /** Vente retrouvee par son numero (retour pour echange). */
    Optional<Vente> findByNumero(String numero);

    /** [date, part payee par le depot] des achats valides d'un client. */
    @Query("""
            select v.dateVente, v.payeParDepot from Vente v
            where v.client.id = :client and v.payeParDepot > 0
              and v.statut = tg.parcauto.api.pointdevente.vente.Vente.Statut.VALIDEE
            """)
    List<Object[]> payesParDepotDates(@Param("client") Long clientId);
}
