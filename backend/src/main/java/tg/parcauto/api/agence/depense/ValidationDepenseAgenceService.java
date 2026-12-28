package tg.parcauto.api.agence.depense;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.agence.Agence;
import tg.parcauto.api.agence.AuditAgenceService;
import tg.parcauto.api.agence.DroitsAgence;
import tg.parcauto.api.agence.PerimetreAgence;
import tg.parcauto.api.agence.PermissionAgence;
import tg.parcauto.api.agence.caisse.SessionCaisseService;
import tg.parcauto.api.agence.tresorerie.CompteAgence;
import tg.parcauto.api.agence.tresorerie.CompteAgenceRepository;
import tg.parcauto.api.agence.tresorerie.RegistreService;
import tg.parcauto.api.agence.tresorerie.TypeCompte;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.security.UtilisateurPrincipal;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Validation des depenses d'agence : superviseur, puis administrateur ; rien ne sort avant.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ValidationDepenseAgenceService {

    private final DepenseAgenceRepository repository;
    private final CategorieDepenseAgenceRepository categories;
    private final PerimetreAgence perimetre;
    private final DroitsAgence droits;
    private final CompteAgenceRepository comptes;
    private final RegistreService registre;
    private final AuditAgenceService audit;
    private final tg.parcauto.api.agence.caisse.SessionCaisseAgenceRepository sessionsRepository;
    private final DepenseAgenceService depenses;

    /** Depenses qui attendent une validation de cet utilisateur : son visa (superviseur) ou toutes (administrateur). */
    @Transactional(readOnly = true)
    public List<DepenseAgenceService.DepenseDto> aValider(Long agenceId) {
        List<DepenseAgence.Statut> statuts = statutsValidables();
        Set<Long> agences = agences(agenceId);
        if (statuts.isEmpty() || agences.isEmpty()) {
            return List.of();
        }
        DepenseAgenceService.Contexte ctx = depenses.contexte();
        return repository.findByAgenceIdInAndStatutInOrderByDateDepenseAscIdAsc(agences, statuts).stream()
                .map(d -> DepenseAgenceService.versDto(d, ctx)).toList();
    }

    /** Nombre de depenses qui attendent une validation de cet utilisateur. */
    @Transactional(readOnly = true)
    public long nombreAValider(Set<Long> agences) {
        List<DepenseAgence.Statut> statuts = statutsValidables();
        return statuts.isEmpty() || agences.isEmpty() ? 0 : repository.countByAgenceIdInAndStatutIn(agences, statuts);
    }

    private List<DepenseAgence.Statut> statutsValidables() {
        if (DroitsAgence.estAdministrateur()) {
            return List.of(DepenseAgence.Statut.ATTENTE_SUPERVISEUR, DepenseAgence.Statut.ATTENTE_ADMIN);
        }
        return droits.courants().contains(PermissionAgence.DEPENSE_VALIDER)
                ? List.of(DepenseAgence.Statut.ATTENTE_SUPERVISEUR) : List.of();
    }

    /**
     * Validation : le superviseur vise ; l'administrateur approuve (a l'une ou l'autre
     * etape) et la depense s'ecrit au registre. Une depense de caissier dont la caisse
     * est fermee entre-temps sort de la caisse generale, ou ses especes ont ete remises.
     */
    public DepenseAgenceService.DepenseDto valider(Long id, UtilisateurPrincipal u) {
        DepenseAgence d = enAttente(id);
        Instant maintenant = Instant.now();
        if (!DroitsAgence.estAdministrateur()) {
            droits.exiger(PermissionAgence.DEPENSE_VALIDER);
            if (d.getStatut() != DepenseAgence.Statut.ATTENTE_SUPERVISEUR) {
                throw new BusinessException("La dépense " + d.getNumero() + " attend l'approbation de l'administrateur");
            }
            if (d.getAuteurId().equals(u.getId())) {
                throw new org.springframework.security.access.AccessDeniedException("Une dépense se vise par une autre personne que son auteur");
            }
            d.setStatut(DepenseAgence.Statut.ATTENTE_ADMIN);
            d.setViseeParNom(u.getNomComplet());
            d.setViseeLe(maintenant);
            audit.tracer(d.getAgenceId(), "VALIDATION", "DEPENSE", d.getId(), "Dépense " + d.getNumero() + " visée",
                    "ATTENTE_SUPERVISEUR", "ATTENTE_ADMIN");
            return DepenseAgenceService.versDto(d, depenses.contexte());
        }
        DepenseAgence.Statut avant = d.getStatut();
        if (d.getViseeParNom() == null) {
            d.setViseeParNom(u.getNomComplet());
            d.setViseeLe(maintenant);
        }
        CompteAgence compte = compteAApprouver(d);
        d.setCompteId(compte.getId());
        d.setJournee(registre.journee(maintenant));
        String categorie = categories.findById(d.getCategorieId()).map(CategorieDepenseAgence::getNom).orElse("Dépense");
        depenses.ecrire(d, compte.getId(), categorie);
        d.setStatut(DepenseAgence.Statut.VALIDEE);
        d.setApprouveeParNom(u.getNomComplet());
        d.setApprouveeLe(maintenant);
        audit.tracer(d.getAgenceId(), "VALIDATION", "DEPENSE", d.getId(), "Dépense " + d.getNumero() + " approuvée, "
                + RegistreService.francs(d.getMontant()) + " sortis de " + compte.getLibelle(), avant.name(), "VALIDEE");
        return DepenseAgenceService.versDto(d, depenses.contexte());
    }

    public DepenseAgenceService.DepenseDto refuser(Long id, String motif, UtilisateurPrincipal u) {
        DepenseAgence d = enAttente(id);
        if (motif == null || motif.isBlank()) {
            throw new BusinessException("Le motif du refus est obligatoire");
        }
        if (!DroitsAgence.estAdministrateur()) {
            droits.exiger(PermissionAgence.DEPENSE_VALIDER);
            if (d.getStatut() != DepenseAgence.Statut.ATTENTE_SUPERVISEUR) {
                throw new BusinessException("La dépense " + d.getNumero() + " attend la décision de l'administrateur");
            }
        }
        DepenseAgence.Statut avant = d.getStatut();
        d.setStatut(DepenseAgence.Statut.REFUSEE);
        d.setRefuseeParNom(u.getNomComplet());
        d.setRefuseeLe(Instant.now());
        d.setMotifRefus(motif.trim());
        audit.tracer(d.getAgenceId(), "REJET", "DEPENSE", d.getId(), "Dépense " + d.getNumero() + " refusée (" + motif.trim() + ")",
                avant.name(), "REFUSEE");
        return DepenseAgenceService.versDto(d, depenses.contexte());
    }

    /**
     * Compte debite a l'approbation : la caisse du caissier si sa caisse est encore
     * ouverte ; la caisse generale si elle est fermee (ses especes y ont ete remises) ;
     * refus si elle est comptee et en attente de la decision du superviseur.
     */
    private CompteAgence compteAApprouver(DepenseAgence d) {
        CompteAgence compte = comptes.findById(d.getCompteId()).orElseThrow(() -> ResourceNotFoundException.of("Compte", d.getCompteId()));
        if (compte.getType() != TypeCompte.CAISSE_CAISSIER || compte.getUtilisateurId() == null) {
            return compte;
        }
        var session = sessionsRepository.findFirstByCaissierIdAndStatutIn(compte.getUtilisateurId(), SessionCaisseService.EN_COURS)
                .filter(s -> s.getCompteId().equals(compte.getId()));
        if (session.isPresent()) {
            if (session.get().getStatut() == tg.parcauto.api.agence.caisse.SessionCaisseAgence.Statut.SOUMISE) {
                throw new BusinessException("La caisse de " + session.get().getCaissierNom()
                        + " est comptée et attend la décision du superviseur : approuvez après sa fermeture");
            }
            return compte;
        }
        return comptes.findByAgenceIdIn(List.of(d.getAgenceId())).stream()
                .filter(c -> c.getType() == TypeCompte.CAISSE_GENERALE).findFirst()
                .orElseThrow(() -> new BusinessException("L'agence n'a pas de caisse générale"));
    }

    private DepenseAgence enAttente(Long id) {
        DepenseAgence d = depenses.charger(id);
        perimetre.exiger(d.getAgenceId());
        if (!d.getStatut().enAttente()) {
            throw new BusinessException("La dépense " + d.getNumero() + " n'attend plus de validation");
        }
        return d;
    }

    private Set<Long> agences(Long agenceId) {
        return agenceId != null ? Set.of(perimetre.exiger(agenceId).getId())
                : perimetre.visibles().stream().map(Agence::getId).collect(Collectors.toSet());
    }
}
