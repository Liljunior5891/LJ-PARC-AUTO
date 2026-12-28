package tg.parcauto.api.pointdevente.depense;

import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.parc.document.StockageFichierService;
import tg.parcauto.api.security.UtilisateurPrincipal;

/**
 * Justificatif d'une depense du point de vente.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class JustificatifDepensePdvService {

    private static final long TAILLE_MAX_JUSTIFICATIF = 15L * 1024 * 1024;

    private final StockageFichierService stockage;
    private final DepensePdvService depenses;

    public DepensePdvService.Reponse joindre(Long id, MultipartFile fichier, UtilisateurPrincipal u) {
        DepensePdv d = depenses.charger(id);
        if (d.getStatut() == DepensePdv.Statut.VALIDE) {
            DepensePdvService.exigerAdminSiFonds(d, u, "changer le justificatif d'");
        }
        if (fichier == null || fichier.isEmpty()) {
            throw new BusinessException("Fichier vide");
        }
        if (fichier.getSize() > TAILLE_MAX_JUSTIFICATIF) {
            throw new BusinessException("Le justificatif depasse 15 Mo");
        }
        String ancien = d.getJustificatifChemin();
        d.setJustificatifChemin(stockage.enregistrer(fichier, "pdv-depenses/" + d.getId()));
        d.setJustificatifNom(fichier.getOriginalFilename() == null ? "justificatif" : fichier.getOriginalFilename());
        d.setJustificatifType(fichier.getContentType());
        stockage.supprimer(ancien);
        return DepensePdvService.Reponse.de(d);
    }

    @Transactional(readOnly = true)
    public Resource justificatif(Long id) {
        DepensePdv d = depenses.charger(id);
        if (d.getJustificatifChemin() == null) {
            throw new ResourceNotFoundException("Aucun justificatif pour la depense " + d.getNumero());
        }
        return stockage.charger(d.getJustificatifChemin());
    }

    public DepensePdvService.Reponse retirerJustificatif(Long id, UtilisateurPrincipal u) {
        DepensePdv d = depenses.charger(id);
        if (d.getStatut() == DepensePdv.Statut.VALIDE) {
            DepensePdvService.exigerAdminSiFonds(d, u, "retirer le justificatif d'");
        }
        stockage.supprimer(d.getJustificatifChemin());
        d.setJustificatifChemin(null);
        d.setJustificatifNom(null);
        d.setJustificatifType(null);
        return DepensePdvService.Reponse.de(d);
    }

    private static String vide(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
