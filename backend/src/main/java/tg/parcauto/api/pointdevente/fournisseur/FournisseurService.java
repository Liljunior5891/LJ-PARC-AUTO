package tg.parcauto.api.pointdevente.fournisseur;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.NumerotationService;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.pointdevente.approvisionnement.CommandeFournisseurRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Fiches des fournisseurs du point de vente.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class FournisseurService {

    private final FournisseurRepository repository;
    private final CommandeFournisseurRepository commandeRepository;
    private final NumerotationService numerotation;
    private final AvanceFournisseurService avancesFournisseur;
    private final DetteFournisseurService dettesFournisseur;

    public record Requete(
            @NotBlank @Size(max = 150) String nom,
            @Size(max = 120) String personneContact,
            @Size(max = 40) String telephone,
            @Size(max = 40) String telephone2,
            @Email @Size(max = 150) String email,
            @Size(max = 255) String adresse,
            @Size(max = 80) String ville,
            @Size(max = 80) String pays,
            @Size(max = 60) String nif,
            @Size(max = 60) String rccm,
            @Min(0) Integer delaiPaiementJours,
            @Size(max = 4000) String conditions,
            @Size(max = 500) String note) {
    }

    public record Reponse(Long id, String code, String nom, String personneContact, String telephone,
                          String telephone2, String email, String adresse, String ville, String pays, String nif,
                          String rccm, Integer delaiPaiementJours, String conditions, String note, boolean actif,
                          long commandes, BigDecimal du, BigDecimal enRetard, LocalDate prochaineEcheance,
                          /** Avance versee et pas encore utilisee. */
                          BigDecimal avance) {
    }

    @Transactional(readOnly = true)
    public Page<Reponse> rechercher(String q, Boolean actif, boolean avecDette, int page, int size) {
        String motif = q == null || q.isBlank() ? null : tg.parcauto.api.common.SpecificationUtils.motif(q);
        Map<Long, BigDecimal[]> dettes = dettesFournisseur.dettesParFiche();
        Map<Long, LocalDate> echeances = dettesFournisseur.prochainesEcheances();
        Map<Long, Long> nombres = nombresDeCommandes();
        Map<Long, BigDecimal> avances = avancesFournisseur.avancesParFiche(null);
        List<Reponse> toutes = repository.rechercher(motif, actif).stream()
                .map(f -> reponse(f, dettes, echeances, nombres, avances))
                .filter(r -> !avecDette || r.du().signum() > 0)
                .sorted(avecDette ? Comparator.comparing(Reponse::enRetard).reversed()
                        .thenComparing(Comparator.comparing(Reponse::du).reversed())
                        : Comparator.comparing(r -> r.nom().toLowerCase(Locale.ROOT)))
                .toList();
        int taille = Math.max(1, Math.min(size, 200));
        int debut = Math.min(page * taille, toutes.size());
        return new PageImpl<>(toutes.subList(debut, Math.min(debut + taille, toutes.size())),
                PageRequest.of(page, taille), toutes.size());
    }

    /** Fournisseurs actifs, pour les listes de choix (commande, depense). */
    @Transactional(readOnly = true)
    public List<Reponse> actifs() {
        return repository.findByActifTrueOrderByNomAsc().stream()
                .map(f -> reponse(f, Map.of(), Map.of(), Map.of(), Map.of())).toList();
    }

    @Transactional(readOnly = true)
    public Reponse parId(Long id) {
        return reponse(charger(id));
    }

    public Reponse creer(Requete r) {
        if (!repository.parNom(r.nom()).isEmpty()) {
            throw new BusinessException("Un fournisseur porte deja le nom " + r.nom().trim());
        }
        Fournisseur f = new Fournisseur();
        f.setCode(numerotation.prochainNumero("FRS"));
        appliquer(f, r);
        return reponse(repository.saveAndFlush(f));
    }

    public Reponse modifier(Long id, Requete r) {
        Fournisseur f = charger(id);
        if (repository.parNom(r.nom()).stream().anyMatch(o -> !o.getId().equals(id))) {
            throw new BusinessException("Un autre fournisseur porte deja le nom " + r.nom().trim());
        }
        appliquer(f, r);
        repository.flush();
        return reponse(f);
    }

    /** Archivage logique : commandes et reglements restent consultables, la dette reste payable. */
    public Reponse archiver(Long id, boolean actif) {
        Fournisseur f = charger(id);
        f.setActif(actif);
        return reponse(f);
    }

    /**
     * Fiche correspondant au nom saisi sur une commande : la fiche de ce nom,
     * sinon une fiche creee a la volee (la saisie rapide reste possible).
     */
    public Fournisseur ficheDeCommande(Long fournisseurId, String nom) {
        if (fournisseurId != null) {
            Fournisseur f = charger(fournisseurId);
            if (!f.isActif()) {
                throw new BusinessException("Le fournisseur " + f.getNom() + " est archive");
            }
            return f;
        }
        return repository.premierParNom(nom).orElseGet(() -> {
            Fournisseur f = new Fournisseur();
            f.setCode(numerotation.prochainNumero("FRS"));
            f.setNom(nom.trim());
            return repository.saveAndFlush(f);
        });
    }

    private Map<Long, Long> nombresDeCommandes() {
        return commandeRepository.nombreParFiche().stream()
                .collect(Collectors.toMap(l -> (Long) l[0], l -> (Long) l[1]));
    }

    Reponse reponse(Fournisseur f) {
        return reponse(f, dettesFournisseur.dettesParFiche(), dettesFournisseur.prochainesEcheances(), nombresDeCommandes(), avancesFournisseur.avancesParFiche(f.getId()));
    }

    static Reponse reponse(Fournisseur f, Map<Long, BigDecimal[]> dettes, Map<Long, LocalDate> echeances,
                                   Map<Long, Long> nombres, Map<Long, BigDecimal> avances) {
        BigDecimal[] d = dettes.getOrDefault(f.getId(), new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
        return new Reponse(f.getId(), f.getCode(), f.getNom(), f.getPersonneContact(), f.getTelephone(),
                f.getTelephone2(), f.getEmail(), f.getAdresse(), f.getVille(), f.getPays(), f.getNif(), f.getRccm(),
                f.getDelaiPaiementJours(), f.getConditions(), f.getNote(), f.isActif(),
                nombres.getOrDefault(f.getId(), 0L), montant(d[0]), montant(d[1]), echeances.get(f.getId()),
                montant(avances.getOrDefault(f.getId(), BigDecimal.ZERO)));
    }

    private void appliquer(Fournisseur f, Requete r) {
        f.setNom(r.nom().trim());
        f.setPersonneContact(vide(r.personneContact()));
        f.setTelephone(vide(r.telephone()));
        f.setTelephone2(vide(r.telephone2()));
        f.setEmail(vide(r.email()));
        f.setAdresse(vide(r.adresse()));
        f.setVille(vide(r.ville()));
        f.setPays(vide(r.pays()));
        f.setNif(vide(r.nif()));
        f.setRccm(vide(r.rccm()));
        f.setDelaiPaiementJours(r.delaiPaiementJours());
        f.setConditions(vide(r.conditions()));
        f.setNote(vide(r.note()));
    }

    Fournisseur charger(Long id) {
        return repository.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Fournisseur", id));
    }

    private static String vide(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    private static BigDecimal montant(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }
}
