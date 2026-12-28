package tg.parcauto.api.agence.pilotage;

import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.agence.Agence;
import tg.parcauto.api.agence.DroitsAgence;
import tg.parcauto.api.agence.JournalAudit;
import tg.parcauto.api.agence.JournalAuditRepository;
import tg.parcauto.api.agence.PerimetreAgence;
import tg.parcauto.api.agence.tresorerie.JourneeCaisse;
import tg.parcauto.api.common.SpecificationUtils;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Journal d'audit des agences visibles et du parametrage commun, du plus recent au plus ancien.
 */
@Service
@RequiredArgsConstructor
public class ConsultationAuditAgenceService {

    private final JournalAuditRepository journal;
    private final PerimetreAgence perimetre;

    public record LigneAudit(Long id, Instant date, Long agenceId, String agenceNom, String auteurNom, String action,
                             String objet, Long objetId, String description, String avant, String apres) {
    }

    @Transactional(readOnly = true)
    public Page<LigneAudit> audit(Long agenceId, LocalDate du, LocalDate au,
                                  String objet, String q, Pageable pageable) {
        List<Agence> visibles = perimetre.visibles();
        Map<Long, String> noms = visibles.stream().collect(Collectors.toMap(Agence::getId, Agence::getNom));
        Set<Long> agences = agenceId != null ? Set.of(perimetre.exiger(agenceId).getId()) : noms.keySet();
        boolean admin = DroitsAgence.estAdministrateur();
        Specification<JournalAudit> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (agenceId != null) {
                p.add(cb.equal(root.get("agenceId"), agenceId));
            } else if (!admin) {
                // Le superviseur voit ses agences et le parametrage commun, pas les autres agences.
                p.add(agences.isEmpty() ? cb.isNull(root.get("agenceId"))
                        : cb.or(cb.isNull(root.get("agenceId")), root.get("agenceId").in(agences)));
            }
            if (du != null) {
                p.add(cb.greaterThanOrEqualTo(root.get("dateAction"), du.atStartOfDay(JourneeCaisse.FUSEAU).toInstant()));
            }
            if (au != null) {
                p.add(cb.lessThan(root.get("dateAction"), au.plusDays(1).atStartOfDay(JourneeCaisse.FUSEAU).toInstant()));
            }
            if (SpecificationUtils.renseigne(objet)) {
                p.add(cb.equal(root.get("objet"), objet.trim()));
            }
            if (SpecificationUtils.renseigne(q)) {
                String motif = SpecificationUtils.motif(q);
                p.add(cb.or(cb.like(cb.lower(root.get("description")), motif),
                        cb.like(cb.lower(cb.coalesce(root.get("auteurNom"), "")), motif)));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
        Pageable trie = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by(Sort.Direction.DESC, "dateAction").and(Sort.by(Sort.Direction.DESC, "id")));
        return journal.findAll(spec, trie).map(l -> new LigneAudit(l.getId(), l.getDateAction(), l.getAgenceId(),
                l.getAgenceId() == null ? null : noms.get(l.getAgenceId()), l.getAuteurNom(), l.getAction(), l.getObjet(),
                l.getObjetId(), l.getDescription(), l.getAvant(), l.getApres()));
    }
}
