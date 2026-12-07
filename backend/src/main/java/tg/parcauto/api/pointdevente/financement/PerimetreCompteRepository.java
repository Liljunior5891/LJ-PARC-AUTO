package tg.parcauto.api.pointdevente.financement;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface PerimetreCompteRepository extends JpaRepository<PerimetreCompte, Long> {

    /** Toutes les lignes, ouvertes ou fermees, de tous les comptes : la resolution d'un produit a une date. */
    @Query("select p from PerimetreCompte p join fetch p.compte left join fetch p.article left join fetch p.categorie order by p.id")
    List<PerimetreCompte> toutes();
}
