package tg.parcauto.api.paie;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TrancheIrppRepository extends JpaRepository<TrancheIrpp, Long> {

    List<TrancheIrpp> findAllByOrderBySeuilAsc();
}
