package tg.parcauto.api.ecole;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SessionParentRepository extends JpaRepository<SessionParent, Long> {

    List<SessionParent> findByParentId(Long parentId);
}
