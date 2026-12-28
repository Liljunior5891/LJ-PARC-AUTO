package tg.parcauto.api.finance.depense;

import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.parc.document.StockageFichierService;

/**
 * Justificatif d'une depense du parc.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class JustificatifDepenseService {

    private static final long TAILLE_MAX_JUSTIFICATIF = 15L * 1024 * 1024;

    private final StockageFichierService stockage;
    private final DepenseService depenses;

    /**
     * Avec la validation, le justificatif d'une depense deja decidee (validee, refusee,
     * annulee) ne change plus sans l'administrateur : il a decide au vu de cette piece.
     */
    private void exigerJustificatifModifiable(Depense d) {
        if (d.getStatut() != StatutDepense.ATTENTE_ADMIN && depenses.validationRequise()) {
            throw new BusinessException("Le justificatif de " + d.getNumero() + " a servi a la decision de"
                    + " l'administrateur : seul l'administrateur peut le remplacer");
        }
    }

    public DepenseDto.Reponse joindre(Long id, MultipartFile fichier) {
        Depense d = depenses.charger(id);
        exigerJustificatifModifiable(d);
        if (fichier == null || fichier.isEmpty()) {
            throw new BusinessException("Fichier vide");
        }
        if (fichier.getSize() > TAILLE_MAX_JUSTIFICATIF) {
            throw new BusinessException("Le justificatif depasse 15 Mo");
        }
        String ancien = d.getJustificatifChemin();
        d.setJustificatifChemin(stockage.enregistrer(fichier, "parc-depenses/" + d.getId()));
        d.setJustificatifNom(fichier.getOriginalFilename() == null ? "justificatif" : fichier.getOriginalFilename());
        d.setJustificatifType(fichier.getContentType());
        // L'ancienne piece (ancien) reste sur le disque : la preuve vue par l'administrateur n'est jamais detruite.
        return depenses.reponse(d);
    }

    @Transactional(readOnly = true)
    public Resource justificatif(Long id) {
        Depense d = depenses.charger(id);
        if (d.getJustificatifChemin() == null) {
            throw new ResourceNotFoundException("Aucun justificatif pour la depense " + d.getNumero());
        }
        return stockage.charger(d.getJustificatifChemin());
    }

    @Transactional(readOnly = true)
    public String typeJustificatif(Long id) {
        return depenses.charger(id).getJustificatifType();
    }

    @Transactional(readOnly = true)
    public String nomJustificatif(Long id) {
        return depenses.charger(id).getJustificatifNom();
    }

    public DepenseDto.Reponse retirerJustificatif(Long id) {
        Depense d = depenses.charger(id);
        exigerJustificatifModifiable(d);
        // La piece reste sur le disque (preuve conservee) ; seule la depense ne la reference plus.
        d.setJustificatifChemin(null);
        d.setJustificatifNom(null);
        d.setJustificatifType(null);
        return depenses.reponse(d);
    }

    private static String vide(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
