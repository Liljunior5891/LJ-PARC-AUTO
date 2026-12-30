package tg.parcauto.api.pointdevente.materiaux;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RetourClientRepository extends JpaRepository<RetourClient, Long> {

    Optional<RetourClient> findByNumero(String numero);

    List<RetourClient> findByVenteIdOrderByDateRetourDescIdDesc(Long venteId);

    Page<RetourClient> findByStatutOrderByDateRetourDescIdDesc(RetourClient.Statut statut, Pageable pageable);

    Page<RetourClient> findAllByOrderByDateRetourDescIdDesc(Pageable pageable);

    /** Valeur des retours valides apres la fermeture de la session ou la vente a ete faite. */
    @org.springframework.data.jpa.repository.Query("""
            select coalesce(sum(r.montant), 0) from RetourClient r
            where r.vente.session.id = :sessionId and r.statut = tg.parcauto.api.pointdevente.materiaux.RetourClient.Statut.VALIDE
              and r.traiteLe > :fermeture""")
    java.math.BigDecimal valideesApres(@Param("sessionId") Long sessionId, @Param("fermeture") java.time.Instant fermeture);

    /** Part des retours valides apres la fermeture prise sur ce que le client devait (credit de la session). */
    @org.springframework.data.jpa.repository.Query("""
            select coalesce(sum(r.montantDeduit), 0) from RetourClient r
            where r.vente.session.id = :sessionId and r.statut = tg.parcauto.api.pointdevente.materiaux.RetourClient.Statut.VALIDE
              and r.traiteLe > :fermeture""")
    java.math.BigDecimal deduitsApres(@Param("sessionId") Long sessionId, @Param("fermeture") java.time.Instant fermeture);

    /** Retours des ventes faites sur les caisses donnees : ce que voit un caissier. */
    @org.springframework.data.jpa.repository.Query(value = """
            select r from RetourClient r join r.vente v join v.session s
            where s.caisse.id in :caisses and (:statut is null or r.statut = :statut)
            order by r.dateRetour desc, r.id desc""",
            countQuery = """
            select count(r) from RetourClient r join r.vente v join v.session s
            where s.caisse.id in :caisses and (:statut is null or r.statut = :statut)""")
    Page<RetourClient> parCaisses(@Param("caisses") Collection<Long> caisses,
                                  @Param("statut") RetourClient.Statut statut, Pageable pageable);

    List<RetourClient> findByStatutOrderByDateRetourAsc(RetourClient.Statut statut);

    List<RetourClient> findByClientIdAndStatutOrderByDateRetourDesc(Long clientId, RetourClient.Statut statut);

    boolean existsByVenteIdAndStatutIn(Long venteId, Collection<RetourClient.Statut> statuts);

    /** Vrai si de la marchandise deja livree a ete rendue ; un retour du reste a livrer ne compte pas. */
    @Query("""
            select count(l) > 0 from LigneRetourClient l
            where l.retour.vente.id = :venteId and l.nonLivre = false and l.retour.statut in :statuts
            """)
    boolean retourDeLivre(@Param("venteId") Long venteId, @Param("statuts") Collection<RetourClient.Statut> statuts);

    /** Quantite en attente de validation pour une ligne de vente, part livree ou part non livree. */
    @Query("""
            select coalesce(sum(l.quantite), 0) from LigneRetourClient l
            where l.ligneVente.id = :ligneId and l.nonLivre = :nonLivre
              and l.retour.statut = tg.parcauto.api.pointdevente.materiaux.RetourClient.Statut.EN_ATTENTE
            """)
    BigDecimal enAttentePourLigne(@Param("ligneId") Long ligneId, @Param("nonLivre") boolean nonLivre);

    /** [client, total des avoirs] des retours valides : ils creditent le compte du client. */
    @Query("""
            select r.client.id, coalesce(sum(r.montantAvoir), 0) from RetourClient r
            where r.client.id in :ids and r.statut = tg.parcauto.api.pointdevente.materiaux.RetourClient.Statut.VALIDE
            group by r.client.id
            """)
    List<Object[]> avoirsParClient(@Param("ids") Collection<Long> ids);

    /** [date de validation, avoir] des retours valides d'un client ayant laisse un avoir. */
    @Query("""
            select coalesce(r.traiteLe, r.dateRetour), r.montantAvoir from RetourClient r
            where r.client.id = :client and r.montantAvoir > 0
              and r.statut = tg.parcauto.api.pointdevente.materiaux.RetourClient.Statut.VALIDE
            """)
    List<Object[]> avoirsDates(@Param("client") Long clientId);
}
