package tg.parcauto.api.agence.depense;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.time.LocalDate;
import java.util.List;

/** Depenses des agences, categories et charges recurrentes. */
@RestController
@ModuleRequis(ModuleApplicatif.AGENCES)
@RequestMapping("/api/agences/depenses")
@RequiredArgsConstructor
@Tag(name = "Agences - depenses")
public class DepenseAgenceController {

    private final CategorieDepenseAgenceService categoriesDepense;
    private final DepenseAgenceService depenses;
    private final SyntheseDepenseAgenceService syntheseDepenses;
    private final CompteDepenseAgenceService comptesDepense;
    private final ValidationDepenseAgenceService validations;
    private final JustificatifDepenseAgenceService justificatifs;
    private final ChargeRecurrenteService chargesRecurrentes;
    private final tg.parcauto.api.agence.horsligne.HorsLigneService horsLigne;

    public record Motif(@NotBlank @Size(max = 500) String motif) {
    }

    public record DemandeGeneration(@jakarta.validation.constraints.NotNull Long agenceId, String mois, Long compteId) {
    }

    @GetMapping("/categories")
    @Operation(summary = "Catégories de dépense (posées à la première lecture)")
    public List<CategorieDepenseAgenceService.CategorieDto> categories() {
        return categoriesDepense.categories();
    }

    @PostMapping("/categories")
    @PreAuthorize("@droitsAgence.a('PARAMETRAGE')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Ajoute une catégorie")
    public CategorieDepenseAgenceService.CategorieDto creerCategorie(@Valid @RequestBody CategorieDepenseAgenceService.CategorieRequete r) {
        return categoriesDepense.enregistrerCategorie(null, r);
    }

    @PutMapping("/categories/{id}")
    @PreAuthorize("@droitsAgence.a('PARAMETRAGE')")
    @Operation(summary = "Modifie une catégorie")
    public CategorieDepenseAgenceService.CategorieDto modifierCategorie(@PathVariable Long id, @Valid @RequestBody CategorieDepenseAgenceService.CategorieRequete r) {
        return categoriesDepense.enregistrerCategorie(id, r);
    }

    @GetMapping
    @PreAuthorize("@droitsAgence.a('DEPENSE_SAISIR') or @droitsAgence.a('DEPENSE_ANNULER') or @droitsAgence.a('DEPENSE_VALIDER')")
    @Operation(summary = "Dépenses des agences visibles ; un caissier ne voit que les siennes")
    public Page<DepenseAgenceService.DepenseDto> lister(
            @RequestParam(required = false) Long agenceId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
            @RequestParam(required = false) Long categorieId,
            @RequestParam(required = false) DepenseAgence.Statut statut,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 30) Pageable pageable) {
        return depenses.lister(new DepenseAgenceService.Filtres(agenceId, du, au, categorieId, statut, q), pageable);
    }

    @GetMapping("/resume")
    @PreAuthorize("@droitsAgence.a('DEPENSE_SAISIR') or @droitsAgence.a('DEPENSE_ANNULER') or @droitsAgence.a('DEPENSE_VALIDER')")
    @Operation(summary = "Chiffres de la liste filtrée : total, répartition par catégorie, moyenne, annulées")
    public SyntheseDepenseAgenceService.Resume resume(
            @RequestParam(required = false) Long agenceId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
            @RequestParam(required = false) Long categorieId,
            @RequestParam(required = false) DepenseAgence.Statut statut,
            @RequestParam(required = false) String q) {
        return syntheseDepenses.resume(new DepenseAgenceService.Filtres(agenceId, du, au, categorieId, statut, q));
    }

    @GetMapping("/synthese")
    @PreAuthorize("@droitsAgence.a('SOLDES_CONSULTER')")
    @Operation(summary = "Suivi mensuel : total, par catégorie, comparaison avec les 5 mois précédents")
    public SyntheseDepenseAgenceService.Synthese synthese(@RequestParam(required = false) Long agenceId, @RequestParam(required = false) String mois) {
        return syntheseDepenses.synthese(agenceId, mois);
    }

    @GetMapping("/{id}")
    @PreAuthorize("@droitsAgence.a('DEPENSE_SAISIR') or @droitsAgence.a('DEPENSE_ANNULER') or @droitsAgence.a('DEPENSE_VALIDER')")
    @Operation(summary = "Détail d'une dépense")
    public DepenseAgenceService.DepenseDto detail(@PathVariable Long id) {
        return depenses.detail(id);
    }

    @PostMapping
    @PreAuthorize("@droitsAgence.a('DEPENSE_SAISIR')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Enregistre une dépense : le compte choisi (ou la caisse du caissier) est débité")
    public DepenseAgenceService.DepenseDto creer(@Valid @RequestBody DepenseAgenceService.Requete r,
                                                 @org.springframework.web.bind.annotation.RequestHeader(
                                                         value = "X-Cle-Operation", required = false) String cle,
                                                 @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return horsLigne.enLigne(cle, tg.parcauto.api.agence.horsligne.OperationHorsLigne.Type.DEPENSE, r, principal,
                () -> depenses.creer(r, principal), DepenseAgenceService.DepenseDto::numero);
    }

    @GetMapping("/petite-caisse")
    @PreAuthorize("@droitsAgence.a('DEPENSE_SAISIR')")
    @Operation(summary = "Ma petite caisse de dépenses dans l'agence (vide si aucune ne m'est affectée)")
    public CompteDepenseAgenceService.PetiteCaisse petiteCaisse(@RequestParam Long agenceId,
                                                                @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return comptesDepense.petiteCaisse(agenceId, principal);
    }

    @GetMapping("/a-valider")
    @PreAuthorize("@droitsAgence.a('DEPENSE_VALIDER')")
    @Operation(summary = "Dépenses payées par la caisse qui attendent ma validation (visa du superviseur, approbation de l'administrateur)")
    public java.util.List<DepenseAgenceService.DepenseDto> aValider(@RequestParam(required = false) Long agenceId) {
        return validations.aValider(agenceId);
    }

    @PostMapping("/{id}/validation")
    @PreAuthorize("@droitsAgence.a('DEPENSE_VALIDER')")
    @Operation(summary = "Vise (superviseur) ou approuve (administrateur) une dépense de caisse ; approuvée, elle s'écrit au registre")
    public DepenseAgenceService.DepenseDto valider(@PathVariable Long id, @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return validations.valider(id, principal);
    }

    @PostMapping("/{id}/refus")
    @PreAuthorize("@droitsAgence.a('DEPENSE_VALIDER')")
    @Operation(summary = "Refuse une dépense de caisse en attente, avec motif")
    public DepenseAgenceService.DepenseDto refuser(@PathVariable Long id, @Valid @RequestBody Motif motif,
                                                   @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return validations.refuser(id, motif.motif(), principal);
    }

    @PostMapping("/{id}/annulation")
    @PreAuthorize("@droitsAgence.a('DEPENSE_ANNULER')")
    @Operation(summary = "Annule une dépense par l'écriture inverse, avec motif")
    public DepenseAgenceService.DepenseDto annuler(@PathVariable Long id, @Valid @RequestBody Motif motif,
                                                   @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return depenses.annuler(id, motif.motif(), principal);
    }

    @PostMapping(value = "/{id}/justificatif", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("@droitsAgence.a('DEPENSE_SAISIR') or @droitsAgence.a('DEPENSE_ANNULER') or @droitsAgence.a('DEPENSE_VALIDER')")
    @Operation(summary = "Joint ou remplace le justificatif (photo ou PDF, 15 Mo au plus)")
    public DepenseAgenceService.DepenseDto joindre(@PathVariable Long id, @RequestPart("fichier") MultipartFile fichier) {
        return justificatifs.joindre(id, fichier);
    }

    @GetMapping("/{id}/justificatif")
    @PreAuthorize("@droitsAgence.a('DEPENSE_SAISIR') or @droitsAgence.a('DEPENSE_ANNULER') or @droitsAgence.a('DEPENSE_VALIDER')")
    @Operation(summary = "Télécharge le justificatif")
    public ResponseEntity<Resource> justificatif(@PathVariable Long id) {
        DepenseAgenceService.DepenseDto d = depenses.detail(id);
        String nom = d.justificatifNom() == null ? "justificatif-" + d.numero() : d.justificatifNom();
        return tg.parcauto.api.common.FichierServi.reponse(justificatifs.justificatif(id), nom, true);
    }

    @GetMapping("/recurrentes")
    @PreAuthorize("@droitsAgence.a('DEPENSE_SAISIR') or @droitsAgence.a('PARAMETRAGE')")
    @Operation(summary = "Charges récurrentes de l'agence et si elles sont réglées pour le mois")
    public List<ChargeRecurrenteService.RecurrenteDto> recurrentes(@RequestParam Long agenceId, @RequestParam(required = false) String mois) {
        return chargesRecurrentes.recurrentes(agenceId, mois);
    }

    @PostMapping("/recurrentes")
    @PreAuthorize("@droitsAgence.a('PARAMETRAGE')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Ajoute une charge récurrente")
    public ChargeRecurrenteService.RecurrenteDto creerRecurrente(@Valid @RequestBody ChargeRecurrenteService.RecurrenteRequete r) {
        return chargesRecurrentes.enregistrerRecurrente(null, r);
    }

    @PutMapping("/recurrentes/{id}")
    @PreAuthorize("@droitsAgence.a('PARAMETRAGE')")
    @Operation(summary = "Modifie une charge récurrente")
    public ChargeRecurrenteService.RecurrenteDto modifierRecurrente(@PathVariable Long id, @Valid @RequestBody ChargeRecurrenteService.RecurrenteRequete r) {
        return chargesRecurrentes.enregistrerRecurrente(id, r);
    }

    @PostMapping("/recurrentes/generation")
    @PreAuthorize("@droitsAgence.a('DEPENSE_SAISIR')")
    @Operation(summary = "Règle les charges récurrentes du mois qui ne le sont pas encore (jamais de doublon)")
    public ChargeRecurrenteService.Generation generer(@Valid @RequestBody DemandeGeneration d,
                                                      @AuthenticationPrincipal UtilisateurPrincipal principal) {
        return chargesRecurrentes.generer(d.agenceId(), d.mois(), d.compteId(), principal);
    }
}
