package tg.parcauto.api.ecole;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.examen.structure.StructureService;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;

import java.util.List;
import java.util.Map;

/** Espace parent, sans compte Nova : code de l'etablissement, telephone et mot de passe. */
@RestController
@RequestMapping("/api/public/ecole")
@RequiredArgsConstructor
@ModuleRequis(value = ModuleApplicatif.ECOLE, publique = true)
@Tag(name = "Ecole - espace parent")
public class EspaceParentController {

    private final ConnexionParentService connexions;
    private final EnfantsParentService enfantsParent;
    private final SuiviEnfantService suiviEnfant;
    private final StructureService structure;
    private final PreinscriptionService preinscriptions;
    private final PaiementEcolePayGate enLigne;

    @GetMapping("/etablissements/{code}")
    public Map<String, Object> etablissement(@PathVariable String code, HttpServletRequest requete) {
        var e = structure.etablissement((Long) requete.getAttribute(ContexteParentInterceptor.ETABLISSEMENT));
        return Map.of("code", e.getCodePublic(), "nom", e.getNom(), "logo", e.getLogoBase64() != null);
    }

    @GetMapping("/etablissements/{code}/logo")
    public org.springframework.http.ResponseEntity<byte[]> logo(@PathVariable String code, HttpServletRequest requete) {
        return tg.parcauto.api.examen.structure.StructureController.image(
                structure.logo((Long) requete.getAttribute(ContexteParentInterceptor.ETABLISSEMENT)));
    }

    @PostMapping("/etablissements/{code}/connexion")
    public ConnexionParentService.Ouverture connecter(@PathVariable String code, @Valid @RequestBody ConnexionParentService.Connexion c,
                                             HttpServletRequest requete) {
        return connexions.connecter(c, requete.getRemoteAddr());
    }

    @GetMapping("/etablissements/{code}/preinscription")
    public PreinscriptionService.Page preinscription(@PathVariable String code, HttpServletRequest requete) {
        return preinscriptions.page((Long) requete.getAttribute(ContexteParentInterceptor.ETABLISSEMENT));
    }

    @PostMapping(value = "/etablissements/{code}/preinscription", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public PreinscriptionService.Recue deposer(@PathVariable String code, @Valid @RequestPart("demande") PreinscriptionService.Demande d,
                                               @RequestPart(value = "pieces", required = false) List<MultipartFile> pieces,
                                               HttpServletRequest requete) {
        return preinscriptions.deposer((Long) requete.getAttribute(ContexteParentInterceptor.ETABLISSEMENT), d, pieces, requete.getRemoteAddr());
    }

    @PostMapping("/parent/enfants/{id}/paiement-en-ligne")
    public EnLigneEcoleService.Etat payer(@PathVariable Long id, @Valid @RequestBody EnLigneEcoleService.Demande d, HttpServletRequest requete) {
        return enLigne.payer(parent(requete), id, d);
    }

    @GetMapping("/parent/paiements-en-ligne/{identifiant}")
    public EnLigneEcoleService.Etat suivrePaiement(@PathVariable String identifiant, HttpServletRequest requete) {
        return enLigne.suivre(parent(requete), identifiant);
    }

    @GetMapping("/parent/moi")
    public EnfantsParentService.Profil moi(HttpServletRequest requete) {
        return enfantsParent.profil(parent(requete));
    }

    @PostMapping("/parent/mot-de-passe")
    public EnfantsParentService.Profil changerMotDePasse(@Valid @RequestBody ConnexionParentService.ChangementMotDePasse r, HttpServletRequest requete) {
        return connexions.changerMotDePasse(parent(requete), (Long) requete.getAttribute(ContexteParentInterceptor.SESSION), r);
    }

    @PostMapping("/parent/deconnexion")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deconnecter(HttpServletRequest requete) {
        connexions.deconnecter((Long) requete.getAttribute(ContexteParentInterceptor.SESSION));
    }

    @GetMapping("/parent/enfants/{id}")
    public SuiviEnfantService.Suivi suivi(@PathVariable Long id, HttpServletRequest requete) {
        return suiviEnfant.suivi(parent(requete), id);
    }

    @GetMapping("/parent/enfants/{id}/bulletins/{periodeId}")
    public NotesService.Bulletin bulletin(@PathVariable Long id, @PathVariable Long periodeId, HttpServletRequest requete) {
        return suiviEnfant.bulletin(parent(requete), id, periodeId);
    }

    @GetMapping("/parent/enfants/{id}/paiements")
    public List<ScolariteService.PaiementVue> paiements(@PathVariable Long id, HttpServletRequest requete) {
        return suiviEnfant.paiements(parent(requete), id);
    }

    private static Long parent(HttpServletRequest requete) {
        return (Long) requete.getAttribute(ContexteParentInterceptor.PARENT);
    }
}
