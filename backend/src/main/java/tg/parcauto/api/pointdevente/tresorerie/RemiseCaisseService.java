package tg.parcauto.api.pointdevente.tresorerie;

import jakarta.validation.Valid;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.pointdevente.caisse.CaisseService;
import tg.parcauto.api.pointdevente.caisse.MouvementCaisse;
import tg.parcauto.api.pointdevente.caisse.SessionCaisse;
import tg.parcauto.api.pointdevente.personnel.PersonnelService;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Remise du caissier : il envoie sa recette comptee, le gerant la recompte et la valide.
 * <p>
 * Circuit des especes, quand l'option est activee : le caissier remet sa recette
 * au gerant (billettage), le gerant la recompte et la valide, l'argent passe du
 * tiroir a son coffre ; le gerant degage ensuite son coffre vers
 * l'administrateur, qui recompte et valide : l'argent arrive sur le compte de
 * l'entreprise. Seules les especes suivent ce circuit.
 * <p>
 * Une seule somme circule a chaque etape : celle recomptee par qui la recoit.
 * Ce qu'il manquerait par rapport a la declaration reste donc a la charge de
 * l'etape precedente (le tiroir, puis le coffre), ou il apparait en ecart.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class RemiseCaisseService {

    private final RemiseCaisseRepository remises;
    private final CaisseService caisseService;
    private final ReglagePdvService reglages;
    private final NumerotationService numerotation;
    private final ComptageTresorerieService comptages;

    public record Envoi(List<ComptageTresorerieService.@Valid Ligne> billettage, @Size(max = 2000) String justification,
                        @PositiveOrZero BigDecimal montant) {
    }

    public record Validation(List<ComptageTresorerieService.@Valid Ligne> billettage, @Size(max = 2000) String commentaire,
                             @PositiveOrZero BigDecimal montant) {
    }

    public record RemiseDto(Long id, String numero, Long sessionId, String sessionNumero, String caisseNom,
                            Long caissierId, String caissierNom, BigDecimal montantAttendu, BigDecimal montantDeclare,
                            BigDecimal montantValide, BigDecimal ecartDeclare, BigDecimal ecartVerification,
                            String justification, RemiseCaisse.Statut statut, Instant envoyeeLe, String traiteeParNom,
                            Instant traiteeLe, String commentaire, String destination,
                            List<ComptageTresorerieService.CoupureDto> declare, List<ComptageTresorerieService.CoupureDto> verifie) {
    }

    /** Ce que voit le caissier sur sa session : la somme a remettre et sa remise en cours. */
    public record EtatSession(Long sessionId, String sessionNumero, String caisseNom, BigDecimal fondInitial,
                              BigDecimal especesTiroir, BigDecimal aRemettre, RemiseDto enAttente,
                              List<RemiseDto> remises) {
    }

    @Transactional(readOnly = true)
    public EtatSession etatSession(Long sessionId, UtilisateurPrincipal utilisateur) {
        reglages.exigerCircuit();
        SessionCaisse session = sessionAutorisee(sessionId, utilisateur);
        BigDecimal tiroir = caisseService.especesDuTiroir(sessionId);
        List<RemiseDto> liste = remises.deLaSession(sessionId).stream().map(this::remiseDto).toList();
        return new EtatSession(session.getId(), session.getNumero(), session.getCaisse().getNom(),
                session.getFondInitial(), tiroir, aRemettre(session, tiroir),
                liste.stream().filter(r -> r.statut() == RemiseCaisse.Statut.EN_ATTENTE).findFirst().orElse(null),
                liste);
    }

    /** Le caissier envoie le billettage de sa recette au gerant ; rien ne bouge avant la validation. */
    public RemiseDto envoyerRemise(Long sessionId, Envoi envoi, UtilisateurPrincipal caissier) {
        reglages.exigerCircuit();
        SessionCaisse session = sessionAutorisee(sessionId, caissier);
        if (remises.existsBySessionIdAndStatut(sessionId, RemiseCaisse.Statut.EN_ATTENTE)) {
            throw new BusinessException("Une remise de " + session.getCaisse().getNom()
                    + " attend deja la validation du gerant");
        }
        ComptageTresorerieService.Comptage compte = comptages.compter(envoi.billettage(), envoi.montant(), CoupureTresorerie.Moment.DECLARE);
        BigDecimal declare = compte.total();
        if (declare.signum() <= 0) {
            throw new BusinessException("Comptez les especes a remettre");
        }
        BigDecimal attendu = aRemettre(session, caisseService.especesDuTiroir(sessionId));
        String justification = comptages.exigerJustification(declare.subtract(attendu), envoi.justification(),
                "Ecart avec la somme attendue : justifiez-le");
        RemiseCaisse r = new RemiseCaisse();
        r.setNumero(numerotation.prochainNumero("REM"));
        r.setSession(session);
        r.setCaissierId(caissier.getId());
        r.setCaissierNom(caissier.getNomComplet());
        r.setMontantAttendu(attendu);
        r.setMontantDeclare(declare);
        r.setJustification(justification);
        r.setEnvoyeeLe(Instant.now());
        r.getBillettage().addAll(compte.coupures());
        return remiseDto(remises.save(r));
    }

    @Transactional(readOnly = true)
    public List<RemiseDto> remisesEnAttente() {
        reglages.exigerCircuit();
        return remises.parStatut(RemiseCaisse.Statut.EN_ATTENTE).stream().map(this::remiseDto).toList();
    }

    @Transactional(readOnly = true)
    public Page<RemiseDto> historiqueRemises(int page) {
        return remises.historique(PageRequest.of(page, 30)).map(this::remiseDto);
    }

    /**
     * Le gerant recompte et valide : la somme recomptee quitte le tiroir et entre
     * dans son coffre. Validee par l'administrateur, elle va au compte de l'entreprise.
     */
    public RemiseDto validerRemise(Long id, Validation validation, UtilisateurPrincipal valideur) {
        reglages.exigerCircuit();
        RemiseCaisse r = remiseEnAttente(id);
        // Separation des taches : on ne valide pas sa propre remise (l'administrateur excepte).
        if (!estAdministrateur(valideur) && valideur.getId().equals(r.getCaissierId())) {
            throw new BusinessException("Vous ne pouvez pas valider votre propre remise : elle revient a un autre"
                    + " gerant ou a l'administrateur");
        }
        ComptageTresorerieService.Comptage verifie = comptages.compter(validation.billettage(), validation.montant(), CoupureTresorerie.Moment.VERIFIE);
        BigDecimal valide = verifie.total();
        if (valide.signum() <= 0) {
            throw new BusinessException("Le recompte est vide : refusez plutot la remise");
        }
        String commentaire = comptages.exigerJustification(valide.subtract(r.getMontantDeclare()), validation.commentaire(),
                "Le recompte differe du montant declare par le caissier : indiquez l'ecart constate");
        boolean entreprise = estAdministrateur(valideur);
        String destination = entreprise ? "compte de l'entreprise" : "coffre de " + valideur.getNomComplet();
        MouvementCaisse sortie = caisseService.retraitRemise(r.getSession().getId(), valide,
                "Remise " + r.getNumero() + " de " + r.getCaissierNom() + " vers le " + destination, valideur);
        r.getBillettage().addAll(verifie.coupures());
        r.setMontantValide(valide);
        r.setStatut(RemiseCaisse.Statut.VALIDEE);
        r.setTraiteeParId(valideur.getId());
        r.setTraiteeParNom(valideur.getNomComplet());
        r.setTraiteeLe(Instant.now());
        r.setCommentaire(commentaire);
        r.setCoffreId(entreprise ? null : valideur.getId());
        r.setMouvementCaisse(sortie);
        return remiseDto(r);
    }

    /** Refus : rien ne bouge, le caissier recompte et renvoie. */
    public RemiseDto refuserRemise(Long id, String motif, UtilisateurPrincipal valideur) {
        RemiseCaisse r = remiseEnAttente(id);
        r.setStatut(RemiseCaisse.Statut.REFUSEE);
        r.setTraiteeParId(valideur.getId());
        r.setTraiteeParNom(valideur.getNomComplet());
        r.setTraiteeLe(Instant.now());
        r.setCommentaire(motif.trim());
        return remiseDto(r);
    }

    /** A remettre : les especes du tiroir, le fond de caisse y restant. */
    private static BigDecimal aRemettre(SessionCaisse session, BigDecimal tiroir) {
        return tiroir.subtract(session.getFondInitial()).max(BigDecimal.ZERO);
    }

    private SessionCaisse sessionAutorisee(Long sessionId, UtilisateurPrincipal utilisateur) {
        SessionCaisse session = caisseService.sessionOuverte(sessionId);
        if (!PersonnelService.gestionnaire(utilisateur)
                && !session.getCaisse().getUtilisateurIds().contains(utilisateur.getId())) {
            throw new BusinessException("La caisse " + session.getCaisse().getNom() + " ne vous est pas affectee");
        }
        return session;
    }

    private RemiseCaisse remiseEnAttente(Long id) {
        RemiseCaisse r = remises.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Remise", id));
        if (r.getStatut() != RemiseCaisse.Statut.EN_ATTENTE) {
            throw new BusinessException("La remise " + r.getNumero() + " a deja ete traitee");
        }
        return r;
    }

    RemiseDto remiseDto(RemiseCaisse r) {
        String destination = r.getStatut() != RemiseCaisse.Statut.VALIDEE ? null
                : r.getCoffreId() == null ? "Compte de l'entreprise" : "Coffre de " + r.getTraiteeParNom();
        return new RemiseDto(r.getId(), r.getNumero(), r.getSession().getId(), r.getSession().getNumero(),
                r.getSession().getCaisse().getNom(), r.getCaissierId(), r.getCaissierNom(), r.getMontantAttendu(),
                r.getMontantDeclare(), r.getMontantValide(), r.getMontantDeclare().subtract(r.getMontantAttendu()),
                r.getMontantValide() == null ? null : r.getMontantValide().subtract(r.getMontantDeclare()),
                r.getJustification(), r.getStatut(), r.getEnvoyeeLe(), r.getTraiteeParNom(), r.getTraiteeLe(),
                r.getCommentaire(), destination, ComptageTresorerieService.coupuresDto(r.getBillettage(), CoupureTresorerie.Moment.DECLARE),
                ComptageTresorerieService.coupuresDto(r.getBillettage(), CoupureTresorerie.Moment.VERIFIE));
    }

    private static boolean estAdministrateur(UtilisateurPrincipal u) {
        return u.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals(Role.ADMIN.authority()));
    }
}
