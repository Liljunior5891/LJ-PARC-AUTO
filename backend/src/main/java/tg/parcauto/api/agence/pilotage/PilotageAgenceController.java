package tg.parcauto.api.agence.pilotage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleRequis;

import java.time.LocalDate;

/** Tableau de bord des agences et consultation du journal d'audit. */
@RestController
@ModuleRequis(ModuleApplicatif.AGENCES)
@RequestMapping("/api/agences")
@RequiredArgsConstructor
@Tag(name = "Agences - tableau de bord et audit")
public class PilotageAgenceController {

    private final TableauBordAgenceService tableauBord;
    private final ConsultationAuditAgenceService audits;

    @GetMapping("/tableau-bord")
    @PreAuthorize("@droitsAgence.a('TABLEAU_BORD') or @droitsAgence.a('SOLDES_CONSULTER')")
    @Operation(summary = "Trésorerie, activité, revenus et répartitions sur une période de journées de caisse")
    public TableauBordAgenceService.TableauBord tableauBord(
            @RequestParam(required = false) Long agenceId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
            @RequestParam(required = false) Long serviceId,
            @RequestParam(required = false) Long reseauId,
            @RequestParam(required = false) Long caissierId) {
        return tableauBord.calculer(new TableauBordAgenceService.Filtres(agenceId, du, au, serviceId, reseauId, caissierId));
    }

    @GetMapping("/audit")
    @PreAuthorize("@droitsAgence.a('AUDIT_CONSULTER')")
    @Operation(summary = "Journal d'audit : agences visibles et paramétrage commun, du plus récent au plus ancien")
    public Page<ConsultationAuditAgenceService.LigneAudit> audit(
            @RequestParam(required = false) Long agenceId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au,
            @RequestParam(required = false) String objet,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 40) Pageable pageable) {
        return audits.audit(agenceId, du, au, objet, q, pageable);
    }
}
