package tg.parcauto.api.pointdevente.tresorerie;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Degagement : l'argent du coffre porte au compte de l'entreprise, avec sa piece.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class DegagementCoffreService {

    private static final long TAILLE_MAX_PIECE = 15L * 1024 * 1024;

    private final DegagementCoffreRepository degagements;
    private final ReglagePdvService reglages;
    private final NumerotationService numerotation;
    private final tg.parcauto.api.parc.document.StockageFichierService stockage;
    private final CoffreService soldesCoffre;
    private final ComptageTresorerieService comptages;

    /** Degagement du coffre = depot en banque : billettage du gerant et references du bordereau. */
    public record EnvoiDepot(List<ComptageTresorerieService.@Valid Ligne> billettage, @Size(max = 2000) String justification,
                             @Size(max = 100) String banque, @NotBlank @Size(max = 80) String referenceDepot,
                             @NotNull java.time.LocalDate dateDepot,
                             @jakarta.validation.constraints.PositiveOrZero BigDecimal montant) {
    }

    /** L'administrateur confirme le montant porte sur le bordereau, apres verification de la piece. */
    public record ValidationDepot(@NotNull @jakarta.validation.constraints.Positive BigDecimal montantValide,
                                  @Size(max = 2000) String commentaire) {
    }

    public record DegagementDto(Long id, String numero, Long gerantId, String gerantNom, BigDecimal montantAttendu,
                                BigDecimal montantDeclare, BigDecimal montantValide, BigDecimal ecartDeclare,
                                BigDecimal ecartVerification, String justification, DegagementCoffre.Statut statut,
                                Instant envoyeLe, String traiteParNom, Instant traiteLe, String commentaire,
                                List<ComptageTresorerieService.CoupureDto> declare, List<ComptageTresorerieService.CoupureDto> verifie, String banque,
                                String referenceDepot, java.time.LocalDate dateDepot, boolean piece, String pieceNom) {
    }

    /**
     * Le gerant depose les especes de son coffre en banque : son billettage, la
     * banque, la reference et la date du bordereau. La piece (bordereau ou releve)
     * se joint ensuite ; sans elle, l'administrateur ne peut pas valider.
     */
    public DegagementDto envoyerDegagement(EnvoiDepot envoi, UtilisateurPrincipal gerant) {
        reglages.exigerCircuit();
        if (estAdministrateur(gerant)) {
            throw new BusinessException("L'administrateur n'a pas de coffre a degager : ses remises vont au compte de l'entreprise");
        }
        if (degagements.findFirstByGerantIdAndStatut(gerant.getId(), DegagementCoffre.Statut.EN_ATTENTE).isPresent()) {
            throw new BusinessException("Un degagement attend deja la validation de l'administrateur");
        }
        if (envoi.dateDepot().isAfter(java.time.LocalDate.now(java.time.ZoneId.of("Africa/Lome")))) {
            throw new BusinessException("La date du depot ne peut pas etre dans le futur");
        }
        ComptageTresorerieService.Comptage compte = comptages.compter(envoi.billettage(), envoi.montant(), CoupureTresorerie.Moment.DECLARE);
        BigDecimal declare = compte.total();
        if (declare.signum() <= 0) {
            throw new BusinessException("Comptez les especes deposees en banque");
        }
        BigDecimal solde = soldesCoffre.solde(gerant.getId());
        if (declare.compareTo(solde) > 0) {
            throw new BusinessException("Le coffre ne contient que " + entier(solde) + " F");
        }
        String justification = comptages.exigerJustification(declare.subtract(solde), envoi.justification(),
                "Le depot differe du solde du coffre : justifiez l'ecart");
        DegagementCoffre d = new DegagementCoffre();
        d.setNumero(numerotation.prochainNumero("DEG"));
        d.setGerantId(gerant.getId());
        d.setGerantNom(gerant.getNomComplet());
        d.setMontantAttendu(solde);
        d.setMontantDeclare(declare);
        d.setJustification(justification);
        d.setBanque(envoi.banque() == null || envoi.banque().isBlank() ? null : envoi.banque().trim());
        d.setReferenceDepot(envoi.referenceDepot().trim());
        d.setDateDepot(envoi.dateDepot());
        d.setEnvoyeLe(Instant.now());
        d.getBillettage().addAll(compte.coupures());
        return degagementDto(degagements.save(d));
    }

    /** Bordereau de versement ou releve de banque, joint par le gerant tant que le degagement attend. */
    public DegagementDto joindrePiece(Long id, org.springframework.web.multipart.MultipartFile fichier,
                                      UtilisateurPrincipal gerant) {
        DegagementCoffre d = degagementEnAttente(id);
        if (!d.getGerantId().equals(gerant.getId()) && !estAdministrateur(gerant)) {
            throw new BusinessException("Seul le gerant qui a fait le depot peut joindre sa piece");
        }
        if (fichier == null || fichier.isEmpty()) {
            throw new BusinessException("Fichier vide");
        }
        if (fichier.getSize() > TAILLE_MAX_PIECE) {
            throw new BusinessException("La piece depasse 15 Mo");
        }
        String ancien = d.getPieceChemin();
        d.setPieceChemin(stockage.enregistrer(fichier, "pdv-degagements/" + d.getId()));
        d.setPieceNom(fichier.getOriginalFilename() == null ? "piece" : fichier.getOriginalFilename());
        d.setPieceType(fichier.getContentType());
        stockage.supprimer(ancien);
        return degagementDto(d);
    }

    @Transactional(readOnly = true)
    public DegagementCoffre degagementAvecPiece(Long id) {
        DegagementCoffre d = degagements.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Degagement", id));
        if (d.getPieceChemin() == null) {
            throw new ResourceNotFoundException("Aucune piece jointe au degagement " + d.getNumero());
        }
        return d;
    }

    @Transactional(readOnly = true)
    public org.springframework.core.io.Resource piece(DegagementCoffre d) {
        return stockage.charger(d.getPieceChemin());
    }

    @Transactional(readOnly = true)
    public List<DegagementDto> degagementsEnAttente() {
        reglages.exigerCircuit();
        return degagements.findByStatutOrderByEnvoyeLeAsc(DegagementCoffre.Statut.EN_ATTENTE).stream()
                .map(this::degagementDto).toList();
    }

    @Transactional(readOnly = true)
    public Page<DegagementDto> historiqueDegagements(int page) {
        return degagements.findAllByOrderByEnvoyeLeDesc(PageRequest.of(page, 30)).map(this::degagementDto);
    }

    /**
     * L'administrateur verifie le bordereau joint (banque, reference, date,
     * montant) et confirme le montant depose : il quitte le coffre du gerant et
     * arrive sur le compte de l'entreprise.
     */
    public DegagementDto validerDegagement(Long id, ValidationDepot validation, UtilisateurPrincipal admin) {
        reglages.exigerCircuit();
        DegagementCoffre d = degagementEnAttente(id);
        if (d.getPieceChemin() == null) {
            throw new BusinessException("Le bordereau ou le releve de banque n'est pas joint : impossible de valider le depot");
        }
        BigDecimal valide = validation.montantValide().setScale(2, RoundingMode.HALF_UP);
        String commentaire = comptages.exigerJustification(valide.subtract(d.getMontantDeclare()), validation.commentaire(),
                "Le montant du bordereau differe du depot declare : indiquez l'ecart constate");
        d.setMontantValide(valide);
        d.setStatut(DegagementCoffre.Statut.VALIDE);
        d.setTraiteParId(admin.getId());
        d.setTraiteParNom(admin.getNomComplet());
        d.setTraiteLe(Instant.now());
        d.setCommentaire(commentaire);
        return degagementDto(d);
    }

    public DegagementDto refuserDegagement(Long id, String motif, UtilisateurPrincipal admin) {
        DegagementCoffre d = degagementEnAttente(id);
        d.setStatut(DegagementCoffre.Statut.REFUSE);
        d.setTraiteParId(admin.getId());
        d.setTraiteParNom(admin.getNomComplet());
        d.setTraiteLe(Instant.now());
        d.setCommentaire(motif.trim());
        return degagementDto(d);
    }

    private DegagementCoffre degagementEnAttente(Long id) {
        DegagementCoffre d = degagements.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Degagement", id));
        if (d.getStatut() != DegagementCoffre.Statut.EN_ATTENTE) {
            throw new BusinessException("Le degagement " + d.getNumero() + " a deja ete traite");
        }
        return d;
    }

    DegagementDto degagementDto(DegagementCoffre d) {
        return new DegagementDto(d.getId(), d.getNumero(), d.getGerantId(), d.getGerantNom(), d.getMontantAttendu(),
                d.getMontantDeclare(), d.getMontantValide(), d.getMontantDeclare().subtract(d.getMontantAttendu()),
                d.getMontantValide() == null ? null : d.getMontantValide().subtract(d.getMontantDeclare()),
                d.getJustification(), d.getStatut(), d.getEnvoyeLe(), d.getTraiteParNom(), d.getTraiteLe(),
                d.getCommentaire(), ComptageTresorerieService.coupuresDto(d.getBillettage(), CoupureTresorerie.Moment.DECLARE),
                ComptageTresorerieService.coupuresDto(d.getBillettage(), CoupureTresorerie.Moment.VERIFIE), d.getBanque(), d.getReferenceDepot(),
                d.getDateDepot(), d.getPieceChemin() != null, d.getPieceNom());
    }

    private static String entier(BigDecimal v) {
        return String.format(Locale.FRANCE, "%,d", v.setScale(0, RoundingMode.HALF_UP).longValue()).replace(' ', ' ');
    }

    private static boolean estAdministrateur(UtilisateurPrincipal u) {
        return u.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals(Role.ADMIN.authority()));
    }
}
