package tg.parcauto.api.plateforme.abonnement;

import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.parc.document.StockageFichierService;

/**
 * Preuve jointe a un paiement declare : un PDF ou une image.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PreuvePaiementService {

    private final StockageFichierService stockage;
    private final PaiementAbonnementService paiementsAbonnement;

    public PaiementAbonnementService.PaiementVue joindrePreuve(Long entrepriseId, Long id, MultipartFile fichier) {
        PaiementAbonnement p = paiementsAbonnement.paiementDe(entrepriseId, id);
        if (p.getStatut() != StatutPaiementAbonnement.EN_ATTENTE) {
            throw new BusinessException("La preuve se joint tant que le paiement est en attente");
        }
        if (fichier.getSize() > 15L * 1024 * 1024) {
            throw new BusinessException("La preuve depasse 15 Mo");
        }
        String nom = fichier.getOriginalFilename() == null ? "preuve" : fichier.getOriginalFilename();
        String type = typePreuve(nom);
        if (type == null) {
            throw new BusinessException("La preuve doit etre un PDF ou une image (JPG, PNG, WEBP)");
        }
        String ancien = p.getPreuveChemin();
        p.setPreuveChemin(stockage.enregistrer(fichier, "abonnements/" + entrepriseId));
        p.setPreuveNom(nom);
        p.setPreuveType(type);
        if (ancien != null) {
            stockage.supprimer(ancien);
        }
        return paiementsAbonnement.vue(p, paiementsAbonnement.nomEntreprise(entrepriseId));
    }

    /**
     * Type de la preuve tire de son extension, jamais de celui annonce par le
     * navigateur : seul un PDF ou une image peut s'afficher dans la console.
     */
    static String typePreuve(String nom) {
        String n = nom == null ? "" : nom.toLowerCase(java.util.Locale.ROOT);
        if (n.endsWith(".pdf")) {
            return "application/pdf";
        }
        if (n.endsWith(".png")) {
            return "image/png";
        }
        if (n.endsWith(".jpg") || n.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (n.endsWith(".webp")) {
            return "image/webp";
        }
        return null;
    }

    /** Preuve d'un paiement ; entreprise nulle pour le super-administrateur. */
    @Transactional(readOnly = true)
    public PaiementAbonnement paiementAvecPreuve(Long entrepriseId, Long id) {
        PaiementAbonnement p = entrepriseId == null ? paiementsAbonnement.paiement(id) : paiementsAbonnement.paiementDe(entrepriseId, id);
        if (p.getPreuveChemin() == null) {
            throw new ResourceNotFoundException("Aucune preuve jointe a ce paiement");
        }
        return p;
    }

    @Transactional(readOnly = true)
    public Resource preuve(PaiementAbonnement p) {
        return stockage.charger(p.getPreuveChemin());
    }
}
