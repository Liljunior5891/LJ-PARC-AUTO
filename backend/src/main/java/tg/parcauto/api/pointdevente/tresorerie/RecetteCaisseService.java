package tg.parcauto.api.pointdevente.tresorerie;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.pointdevente.caisse.SessionCaisse;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;
import tg.parcauto.api.security.Role;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Recettes des caisses fermees sans remise : a verser, ou a ecarter.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class RecetteCaisseService {

    private final RemiseCaisseRepository remises;
    private final tg.parcauto.api.pointdevente.caisse.SessionCaisseRepository sessions;
    private final ReglagePdvService reglages;
    private final NumerotationService numerotation;
    private final RemiseCaisseService remisesCaisse;

    /** Caisse fermee dont la recette (especes comptees moins le fond) n'est pas encore versee. */
    public record Recette(Long sessionId, String sessionNumero, String caisseNom, String fermeeParNom, Instant fermeeLe,
                          BigDecimal ecart, String justification, BigDecimal montant) {
    }

    @Transactional(readOnly = true)
    public List<Recette> recettesAVerser() {
        reglages.exigerCircuit();
        return sessions.findByRecetteAVerserNotNullOrderByFermeeLe().stream()
                .map(s -> new Recette(s.getId(), s.getNumero(), s.getCaisse().getNom(), s.getFermeeParNom(), s.getFermeeLe(),
                        s.getEcart(), s.getJustificationEcart(), s.getRecetteAVerser())).toList();
    }

    /**
     * Verse la recette d'une caisse fermee : au coffre du gerant qui valide, ou au compte de
     * l'entreprise si c'est l'administrateur. La session close garde ses chiffres.
     */
    public RemiseCaisseService.RemiseDto verserRecette(Long sessionId, UtilisateurPrincipal valideur) {
        RemiseCaisse r = solderRecette(sessionId, valideur);
        r.setMontantValide(r.getMontantDeclare());
        r.setStatut(RemiseCaisse.Statut.VALIDEE);
        r.setCoffreId(estAdministrateur(valideur) ? null : valideur.getId());
        r.setCommentaire("Recette de la fermeture de la caisse");
        return remisesCaisse.remiseDto(remises.save(r));
    }

    /** Especes deja versees autrement : la recette quitte la liste sans rien ajouter aux comptes. */
    public RemiseCaisseService.RemiseDto ecarterRecette(Long sessionId, UtilisateurPrincipal admin) {
        RemiseCaisse r = solderRecette(sessionId, admin);
        r.setStatut(RemiseCaisse.Statut.REFUSEE);
        r.setCommentaire("Recette de la fermeture ecartee : especes deja versees autrement");
        return remisesCaisse.remiseDto(remises.save(r));
    }

    private RemiseCaisse solderRecette(Long sessionId, UtilisateurPrincipal auteur) {
        reglages.exigerCircuit();
        // Verrou : deux validations simultanees ne versent pas deux fois la meme recette.
        SessionCaisse s = sessions.verrouiller(sessionId)
                .orElseThrow(() -> ResourceNotFoundException.of("Session de caisse", sessionId));
        BigDecimal recette = s.getRecetteAVerser();
        if (recette == null) {
            throw new BusinessException("La recette de la session " + s.getNumero() + " a deja ete traitee");
        }
        s.setRecetteAVerser(null);
        RemiseCaisse r = new RemiseCaisse();
        r.setNumero(numerotation.prochainNumero("REM"));
        r.setSession(s);
        r.setCaissierId(s.getFermeeParId());
        r.setCaissierNom(s.getFermeeParNom());
        r.setMontantAttendu(recette.subtract(s.getEcart()));
        r.setMontantDeclare(recette);
        r.setJustification(s.getJustificationEcart());
        r.setEnvoyeeLe(s.getFermeeLe());
        r.setTraiteeParId(auteur.getId());
        r.setTraiteeParNom(auteur.getNomComplet());
        r.setTraiteeLe(Instant.now());
        return r;
    }

    private static boolean estAdministrateur(UtilisateurPrincipal u) {
        return u.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals(Role.ADMIN.authority()));
    }
}
