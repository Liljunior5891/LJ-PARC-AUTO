package tg.parcauto.api.comptabilite;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Plan de comptes de l'entreprise.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PlanComptableService {

    private final MoteurComptable moteur;
    private final CompteComptableRepository comptes;

    public record CompteReponse(Long id, String numero, String libelle, boolean actif) {
    }

    public record CompteRequete(@NotBlank @Pattern(regexp = "[1-9][0-9]{1,11}", message = "Numero de 2 a 12 chiffres") String numero,
                                @NotBlank @Size(max = 150) String libelle, boolean actif) {
    }

    public List<CompteReponse> plan() {
        moteur.reglage();
        return comptes.findAllByOrderByNumeroAsc().stream()
                .map(c -> new CompteReponse(c.getId(), c.getNumero(), c.getLibelle(), c.isActif())).toList();
    }

    public CompteReponse creerCompte(CompteRequete r) {
        moteur.reglage();
        if (comptes.existsByNumero(r.numero())) {
            throw new BusinessException("Le compte " + r.numero() + " existe deja");
        }
        CompteComptable c = new CompteComptable();
        c.setNumero(r.numero());
        c.setLibelle(r.libelle().trim());
        c.setActif(true);
        c = comptes.save(c);
        return new CompteReponse(c.getId(), c.getNumero(), c.getLibelle(), c.isActif());
    }

    public CompteReponse modifierCompte(Long id, CompteRequete r) {
        CompteComptable c = comptes.findById(id).orElseThrow(() -> new ResourceNotFoundException("Compte introuvable"));
        c.setLibelle(r.libelle().trim());
        c.setActif(r.actif());
        return new CompteReponse(c.getId(), c.getNumero(), c.getLibelle(), c.isActif());
    }

    /** Libelles des comptes (y compris ceux utilises sans etre au plan). */
    Map<String, String> libelles() {
        return comptes.findAll().stream().collect(Collectors.toMap(CompteComptable::getNumero, CompteComptable::getLibelle));
    }
}
