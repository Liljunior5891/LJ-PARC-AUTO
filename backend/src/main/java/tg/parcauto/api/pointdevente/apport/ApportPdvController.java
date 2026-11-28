package tg.parcauto.api.pointdevente.apport;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;
import tg.parcauto.api.security.Autorisations;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.time.LocalDate;
import java.time.ZoneId;

/** Apports de fonds des associes au point de vente : reserves a l'administrateur. */
@RestController
@ModuleRequis(ModuleApplicatif.POINT_DE_VENTE)
@RequestMapping("/api/pdv/apports")
@RequiredArgsConstructor
@PreAuthorize(Autorisations.ADMINISTRATION)
@Tag(name = "Point de vente - apports de fonds")
public class ApportPdvController {

    private final ApportPdvService service;

    @GetMapping
    @Operation(summary = "Apports de la periode, totaux par destination et par apporteur")
    public ApportPdvService.Synthese lister(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au) {
        LocalDate aujourdhui = LocalDate.now(ZoneId.of("Africa/Lome"));
        return service.synthese(du == null ? LocalDate.of(2000, 1, 1) : du, au == null ? aujourdhui : au);
    }

    @GetMapping("/formulaire")
    @Operation(summary = "Associes, caisses ouvertes et coffres proposes a la saisie")
    public ApportPdvService.Formulaire formulaire() {
        return service.choix();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Enregistre un apport a la banque, en caisse ou au coffre d'un gerant")
    public ApportPdvService.ApportDto enregistrer(@Valid @RequestBody ApportPdvService.Saisie saisie,
                                                  @AuthenticationPrincipal UtilisateurPrincipal admin) {
        return service.enregistrer(saisie, admin);
    }

    @PostMapping("/{id}/annulation")
    @Operation(summary = "Annule un apport (l'argent doit encore etre la ou il a ete verse)")
    public ApportPdvService.ApportDto annuler(@PathVariable Long id, @Valid @RequestBody ApportPdvService.Annulation annulation,
                                              @AuthenticationPrincipal UtilisateurPrincipal admin) {
        return service.annuler(id, annulation.motif(), admin);
    }

    @PostMapping(value = "/{id}/piece", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Joint le bordereau, l'avis de virement ou le recu")
    public ApportPdvService.ApportDto joindrePiece(@PathVariable Long id, @RequestPart("fichier") MultipartFile fichier) {
        return service.joindrePiece(id, fichier);
    }

    @GetMapping("/{id}/piece")
    @Operation(summary = "Affiche la piece jointe de l'apport")
    public ResponseEntity<org.springframework.core.io.Resource> piece(@PathVariable Long id) {
        ApportPdv a = service.avecPiece(id);
        return tg.parcauto.api.common.FichierServi.reponse(service.piece(a), a.getPieceNom(), true);
    }
}
