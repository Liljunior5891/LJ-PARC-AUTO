package tg.parcauto.api.ecole;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ParentEleveRepository extends JpaRepository<ParentEleve, Long> {

    Optional<ParentEleve> findByTelephone(String telephone);
    List<ParentEleve> findByTelephoneIn(Collection<String> telephones);
}
