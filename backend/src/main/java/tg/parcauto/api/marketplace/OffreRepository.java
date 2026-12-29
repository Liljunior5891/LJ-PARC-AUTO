package tg.parcauto.api.marketplace;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OffreRepository extends JpaRepository<Offre, Long> {

    List<Offre> findAllByOrderByMiseEnAvantDescOrdreAscTitreAsc();

    int countByPublieeTrue();

    List<Offre> findByPublieeTrueOrderByMiseEnAvantDescOrdreAscTitreAsc();

    boolean existsByArticleId(Long articleId);

    boolean existsByCamionId(Long camionId);

    /** Retire du stock si assez reste, en une operation : 0 ligne touchee = stock insuffisant. */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query(
            "update Offre o set o.stock = o.stock - :quantite where o.id = :id and o.stock >= :quantite")
    int retirerStock(@org.springframework.data.repository.query.Param("id") Long id,
                     @org.springframework.data.repository.query.Param("quantite") int quantite);

    /** Rend du stock en une operation : une vente simultanee n'est pas effacee. Une offre sans suivi n'est pas touchee. */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("update Offre o set o.stock = o.stock + :quantite where o.id = :id"
            + " and o.type = tg.parcauto.api.marketplace.Offre.Type.LIBRE and o.stock is not null")
    int rendreStock(@org.springframework.data.repository.query.Param("id") Long id,
                    @org.springframework.data.repository.query.Param("quantite") int quantite);
}
