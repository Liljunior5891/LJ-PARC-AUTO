package tg.parcauto.api.ecole;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.structure.StructureService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Cantine, transport et autres services payants : leurs echeances s'ajoutent a la scolarite de l'eleve abonne. */
@Service
@RequiredArgsConstructor
@Transactional
public class ServicesEcoleService {

    private final ServiceEcoleRepository services;
    private final AbonnementEcoleRepository abonnements;
    private final InscriptionEcoleRepository inscriptions;
    private final ScolariteService scolarite;
    private final StructureService structure;

    public record ServiceRequete(@NotNull Long etablissementId, @NotNull @Pattern(regexp = "^(CANTINE|TRANSPORT|AUTRE)$") String type,
                                 @NotBlank @Size(max = 100) String nom, @Size(max = 500) String details,
                                 @NotNull @PositiveOrZero BigDecimal montant, boolean mensuel, @Positive Integer capacite, boolean actif) {
    }

    public record ServiceVue(Long id, String type, String nom, String details, BigDecimal montant, boolean mensuel, Integer capacite,
                             boolean actif, long abonnes) {
    }

    public record AbonnementRequete(@NotNull Long serviceId, @NotNull Long inscriptionId, @NotNull LocalDate debut, @NotNull LocalDate fin,
                                    @Size(max = 150) String arret) {
    }

    public record AbonnementVue(Long id, Long serviceId, Long inscriptionId, String eleve, String matricule, String classe, String telephoneParent,
                                LocalDate debut, LocalDate fin, BigDecimal montant, boolean mensuel, String arret, BigDecimal resteScolarite) {
    }

    @Transactional(readOnly = true)
    public List<ServiceVue> services(Long etablissementId) {
        List<ServiceEcole> liste = services.findByEtablissementIdOrderByTypeAscNomAsc(etablissementId);
        LocalDate auj = LocalDate.now(ScolariteService.FUSEAU);
        Map<Long, Long> abonnes = abonnements.findByServiceIdIn(liste.stream().map(ServiceEcole::getId).toList()).stream()
                .filter(a -> !a.getFin().isBefore(auj)).collect(Collectors.groupingBy(AbonnementEcole::getServiceId, Collectors.counting()));
        return liste.stream().map(s -> new ServiceVue(s.getId(), s.getType(), s.getNom(), s.getDetails(), s.getMontant(), s.isMensuel(),
                s.getCapacite(), s.isActif(), abonnes.getOrDefault(s.getId(), 0L))).toList();
    }

    public void enregistrer(Long id, ServiceRequete r) {
        ServiceEcole s = id == null ? new ServiceEcole() : service(id);
        if (id == null) {
            s.setEtablissementId(structure.etablissement(r.etablissementId()).getId());
        }
        s.setType(r.type());
        s.setNom(r.nom().trim());
        s.setDetails(ScolariteService.vide(r.details()) ? null : r.details().trim());
        s.setMontant(r.montant());
        s.setMensuel(r.mensuel());
        s.setCapacite(r.capacite());
        s.setActif(r.actif());
        services.save(s);
    }

    @Transactional(readOnly = true)
    public List<AbonnementVue> abonnes(Long serviceId) {
        service(serviceId);
        List<AbonnementEcole> liste = abonnements.findByServiceIdIn(List.of(serviceId));
        Map<Long, ScolariteService.InscriptionVue> parId = scolarite.vues(inscriptions.findAllById(
                        liste.stream().map(AbonnementEcole::getInscriptionId).toList())).stream()
                .collect(Collectors.toMap(ScolariteService.InscriptionVue::id, Function.identity()));
        return liste.stream().map(a -> {
            ScolariteService.InscriptionVue i = parId.get(a.getInscriptionId());
            return new AbonnementVue(a.getId(), a.getServiceId(), i.id(), i.eleve(), i.matricule(), i.classe(), i.telephoneParent(), a.getDebut(),
                    a.getFin(), a.getMontant(), a.isMensuel(), a.getArret(), i.situation().reste());
        }).sorted(java.util.Comparator.comparing(AbonnementVue::eleve)).toList();
    }

    /** Abonne l'eleve, ou change les dates et l'arret de son abonnement ; le tarif reste celui du premier jour. */
    public void abonner(Long id, AbonnementRequete r) {
        if (r.fin().isBefore(r.debut())) {
            throw new BusinessException("La fin doit suivre le debut");
        }
        if (r.debut().plusYears(2).isBefore(r.fin())) {
            throw new BusinessException("Un abonnement dure deux ans au plus");
        }
        // Service verrouille : deux abonnements simultanes ne prennent pas la derniere place.
        ServiceEcole s = services.verrouiller(r.serviceId()).orElseThrow(() -> new ResourceNotFoundException("Service introuvable"));
        InscriptionEcole i = scolarite.charger(r.inscriptionId());
        AbonnementEcole a;
        List<AbonnementEcole> duService = abonnements.findByServiceIdIn(List.of(s.getId()));
        if (id == null) {
            if (!s.isActif()) {
                throw new BusinessException("Ce service est arrete");
            }
            if (!"ACTIVE".equals(i.getStatut())
                    || !structure.classe(i.getClasseId()).getEtablissementId().equals(s.getEtablissementId())) {
                throw new BusinessException("Cet eleve n'est pas inscrit dans l'etablissement du service");
            }
            if (duService.stream().anyMatch(x -> x.getInscriptionId().equals(i.getId()))) {
                throw new BusinessException("Cet eleve est deja abonne : modifiez son abonnement");
            }
            a = new AbonnementEcole();
            a.setServiceId(s.getId());
            a.setInscriptionId(i.getId());
            a.setMontant(s.getMontant());
            a.setMensuel(s.isMensuel());
        } else {
            a = abonnement(id);
            if (!a.getServiceId().equals(s.getId()) || !a.getInscriptionId().equals(i.getId())) {
                throw new BusinessException("Le service et l'eleve d'un abonnement ne changent pas");
            }
        }
        long places = duService.stream().filter(x -> !x.getId().equals(id) && !x.getFin().isBefore(r.debut()) && !x.getDebut().isAfter(r.fin()))
                .count();
        if (s.getCapacite() != null && places >= s.getCapacite()) {
            throw new BusinessException("Plus de place : " + s.getNom() + " est limite a " + s.getCapacite() + " eleves");
        }
        a.setDebut(r.debut());
        a.setFin(r.fin());
        a.setArret(ScolariteService.vide(r.arret()) ? null : r.arret().trim());
        abonnements.save(a);
    }

    /** Erreur de saisie : ses echeances disparaissent. Pour un arret en cours d'annee, on avance la date de fin. */
    public void supprimer(Long id) {
        abonnements.delete(abonnement(id));
    }

    private ServiceEcole service(Long id) {
        return services.findById(id).orElseThrow(() -> new ResourceNotFoundException("Service introuvable"));
    }

    private AbonnementEcole abonnement(Long id) {
        return abonnements.findById(id).orElseThrow(() -> new ResourceNotFoundException("Abonnement introuvable"));
    }
}
