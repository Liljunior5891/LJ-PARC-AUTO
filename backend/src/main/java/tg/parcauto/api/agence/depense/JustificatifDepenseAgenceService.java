package tg.parcauto.api.agence.depense;

import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.agence.Agence;
import tg.parcauto.api.agence.AuditAgenceService;
import tg.parcauto.api.agence.PerimetreAgence;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.parc.document.StockageFichierService;

import java.util.Set;
import java.util.stream.Collectors;

/**
 * Justificatif d'une depense d'agence.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class JustificatifDepenseAgenceService {

    private final PerimetreAgence perimetre;
    private final StockageFichierService stockage;
    private final AuditAgenceService audit;
    private final DepenseAgenceService depenses;

    public DepenseAgenceService.DepenseDto joindre(Long id, MultipartFile fichier) {
        DepenseAgence d = depenses.charger(id);
        perimetre.exiger(d.getAgenceId());
        if (fichier == null || fichier.isEmpty()) {
            throw new BusinessException("Choisissez un fichier");
        }
        if (fichier.getSize() > 15L * 1024 * 1024) {
            throw new BusinessException("Le justificatif dépasse 15 Mo");
        }
        // Justificatif d'une depense validee, refusee ou annulee : fige (preuve de la decision).
        if (d.getJustificatifChemin() != null && d.getStatut() != DepenseAgence.Statut.ATTENTE_SUPERVISEUR
                && d.getStatut() != DepenseAgence.Statut.ATTENTE_ADMIN) {
            throw new BusinessException("Le justificatif de " + d.getNumero() + " a servi à la décision :"
                    + " il ne se remplace plus");
        }
        String ancien = d.getJustificatifChemin();
        d.setJustificatifChemin(stockage.enregistrer(fichier, "agences-depenses/" + d.getId()));
        d.setJustificatifNom(fichier.getOriginalFilename() == null ? "justificatif" : fichier.getOriginalFilename());
        d.setJustificatifType(fichier.getContentType());
        // L'ancienne piece reste sur le disque ; le remplacement est trace.
        audit.tracer(d.getAgenceId(), "PIECE", "DEPENSE", d.getId(), "Justificatif de " + d.getNumero()
                + (ancien == null ? " joint" : " remplace") + " : " + d.getJustificatifNom(), null, null);
        return DepenseAgenceService.versDto(d, depenses.contexte());
    }

    @Transactional(readOnly = true)
    public Resource justificatif(Long id) {
        DepenseAgence d = depenses.charger(id);
        perimetre.exiger(d.getAgenceId());
        if (d.getJustificatifChemin() == null) {
            throw new ResourceNotFoundException("Aucun justificatif pour la dépense " + d.getNumero());
        }
        return stockage.charger(d.getJustificatifChemin());
    }

    private Set<Long> agences(Long agenceId) {
        return agenceId != null ? Set.of(perimetre.exiger(agenceId).getId())
                : perimetre.visibles().stream().map(Agence::getId).collect(Collectors.toSet());
    }
}
