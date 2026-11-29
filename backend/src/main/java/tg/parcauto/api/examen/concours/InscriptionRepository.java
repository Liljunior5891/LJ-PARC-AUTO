package tg.parcauto.api.examen.concours;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface InscriptionRepository extends JpaRepository<Inscription, Long> {

    List<Inscription> findByExamenIdOrderByCreeLeDesc(Long examenId);

    List<Inscription> findByEleveIdAndStatut(Long eleveId, StatutInscription statut);

    Optional<Inscription> findByJetonEmpreinte(String empreinte);

    Optional<Inscription> findByPaygateIdentifiant(String identifiant);

    boolean existsByExamenIdAndEleveIdAndStatut(Long examenId, Long eleveId, StatutInscription statut);

    long countByExamenIdAndStatut(Long examenId, StatutInscription statut);

    boolean existsByExamenIdAndTelephoneAndStatut(Long examenId, String telephone, StatutInscription statut);

    /** Inscriptions qui tiennent une place : payees, ou en attente d'un paiement encore possible. */
    long countByExamenIdAndStatutIn(Long examenId, java.util.Collection<StatutInscription> statuts);

    boolean existsByExamenIdAndTelephoneAndStatutIn(Long examenId, String telephone,
                                                   java.util.Collection<StatutInscription> statuts);
}
