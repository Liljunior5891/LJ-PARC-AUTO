package tg.parcauto.api.ecole;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.structure.Classe;
import tg.parcauto.api.examen.structure.ClasseRepository;
import tg.parcauto.api.examen.structure.Etablissement;
import tg.parcauto.api.examen.structure.EtablissementRepository;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Le lien entre un parent et ses enfants, par le numero de telephone de leur fiche :
 * un parent ne voit que les siens.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class EnfantsParentService {

    private final ParentEleveRepository parents;
    private final EleveRepository eleves;
    private final ClasseRepository classes;
    private final EtablissementRepository etablissements;

    public record Profil(String telephone, String nom, boolean motDePasseAChanger, List<Enfant> enfants) {
    }

    public record Enfant(Long id, String matricule, String nom, String classe, Long classeId, String etablissement) {
    }

    @Transactional(readOnly = true)
    public Profil profil(Long parentId) {
        ParentEleve p = parent(parentId);
        Map<Long, String> nomsClasses = classes.findAll().stream().collect(Collectors.toMap(Classe::getId, Classe::getNom));
        Map<Long, String> nomsEtab = etablissements.findAll().stream().collect(Collectors.toMap(Etablissement::getId, Etablissement::getNom));
        List<Enfant> enfants = enfantsDe(p.getTelephone()).stream()
                .map(e -> new Enfant(e.getId(), e.getMatricule(), e.nomComplet(), e.getClasseId() == null ? null : nomsClasses.get(e.getClasseId()),
                        e.getClasseId(), nomsEtab.get(e.getEtablissementId())))
                .toList();
        return new Profil(p.getTelephone(), p.getNom(), p.isMotDePasseAChanger(), enfants);
    }

    /** Verifie que l'enfant est bien celui du parent, et rend le profil du parent. */
    @Transactional(readOnly = true)
    public Profil exigerEnfant(Long parentId, Long eleveId) {
        enfant(parentId, eleveId);
        return profil(parentId);
    }

    Eleve enfant(Long parentId, Long eleveId) {
        ParentEleve p = parent(parentId);
        Eleve e = eleves.findById(eleveId).orElseThrow(() -> new ResourceNotFoundException("Enfant introuvable"));
        if (!e.isActif() || !p.getTelephone().equals(ParentEleve.normaliser(e.getTelephoneParent()))) {
            throw new ResourceNotFoundException("Enfant introuvable");
        }
        return e;
    }

    List<Eleve> enfantsDe(String telephone) {
        if (telephone == null) {
            return List.of();
        }
        return eleves.findAll().stream().filter(Eleve::isActif)
                .filter(e -> telephone.equals(ParentEleve.normaliser(e.getTelephoneParent()))).toList();
    }

    ParentEleve parent(Long id) {
        return parents.findById(id).orElseThrow(() -> new ResourceNotFoundException("Compte introuvable"));
    }
}
