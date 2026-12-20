package tg.parcauto.api.pointdevente.restauration;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.catalogue.Categorie;
import tg.parcauto.api.pointdevente.catalogue.CategorieRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Options des plats : leur reglage par le gerant, et le controle de ce qui est choisi pour une ligne. */
@Service
@RequiredArgsConstructor
@Transactional
public class OptionsPlatService {

    private final GroupeOptionsRepository repository;
    private final CategorieRepository categorieRepository;

    public record Choix(@NotBlank @Size(max = 40) String libelle,
                        @PositiveOrZero @DecimalMax("10000000") @Digits(integer = 8, fraction = 2) BigDecimal prix) {
    }

    public record Requete(@NotBlank @Size(max = 60) String nom, boolean choixUnique,
                          @NotEmpty Set<@NotNull Long> categorieIds,
                          @NotEmpty @Size(max = 20) List<@NotNull @Valid Choix> choix) {
    }

    public record Reponse(Long id, String nom, boolean choixUnique, List<Long> categorieIds, List<Choix> choix) {

        static Reponse de(GroupeOptions g) {
            return new Reponse(g.getId(), g.getNom(), g.isChoixUnique(),
                    g.getCategories().stream().map(Categorie::getId).sorted().toList(),
                    g.getChoix().stream().map(c -> new Choix(c.libelle(), c.prix())).toList());
        }
    }

    /** Choix fait pour une ligne : le prix vient toujours du reglage, jamais du poste ni du telephone du client. */
    public record Demande(@NotNull Long groupeId, @NotBlank @Size(max = 40) String libelle) {
    }

    @Transactional(readOnly = true)
    public List<Reponse> lister() {
        return repository.findAllByOrderByIdAsc().stream().map(Reponse::de).toList();
    }

    public Reponse creer(Requete r) {
        if (repository.existsByNomIgnoreCase(r.nom().trim())) {
            throw new BusinessException("Un groupe porte deja le nom " + r.nom().trim());
        }
        GroupeOptions groupe = new GroupeOptions();
        appliquer(groupe, r);
        return Reponse.de(repository.save(groupe));
    }

    public Reponse modifier(Long id, Requete r) {
        GroupeOptions groupe = charger(id);
        if (repository.existsByNomIgnoreCaseAndIdNot(r.nom().trim(), id)) {
            throw new BusinessException("Un groupe porte deja le nom " + r.nom().trim());
        }
        appliquer(groupe, r);
        return Reponse.de(groupe);
    }

    /** Les commandes deja prises gardent leurs choix, figes sur la ligne. */
    public void supprimer(Long id) {
        repository.delete(charger(id));
    }

    private void appliquer(GroupeOptions g, Requete r) {
        Set<String> noms = new HashSet<>();
        List<OptionChoisie> choix = new ArrayList<>();
        for (Choix c : r.choix()) {
            String libelle = c.libelle().trim();
            if (!noms.add(libelle.toLowerCase())) {
                throw new BusinessException("Le choix " + libelle + " figure deux fois");
            }
            choix.add(new OptionChoisie(null, libelle,
                    (c.prix() == null ? BigDecimal.ZERO : c.prix()).setScale(2, RoundingMode.HALF_UP)));
        }
        List<Categorie> categories = categorieRepository.findAllById(r.categorieIds());
        if (categories.size() != r.categorieIds().size()) {
            throw new BusinessException("Une des categories choisies n'existe pas");
        }
        g.setNom(r.nom().trim());
        g.setChoixUnique(r.choixUnique());
        g.setChoix(List.copyOf(choix));
        g.getCategories().clear();
        g.getCategories().addAll(categories);
    }

    /**
     * Options d'une ligne, au prix du moment. Un choix deja sur la ligne garde son
     * prix, meme si le gerant l'a change ou retire depuis.
     */
    @Transactional(readOnly = true)
    public List<OptionChoisie> choisir(Article article, List<Demande> demandes, List<OptionChoisie> actuelles) {
        if (demandes == null || demandes.isEmpty()) {
            return List.of();
        }
        List<GroupeOptions> groupes = repository.findAllByOrderByIdAsc();
        List<OptionChoisie> choisies = new ArrayList<>();
        for (Demande d : demandes) {
            String libelle = d.libelle().trim();
            if (choisies.stream().anyMatch(o -> o.memeChoix(d.groupeId(), libelle))) {
                continue;
            }
            GroupeOptions groupe = groupes.stream().filter(g -> g.getId().equals(d.groupeId())).findFirst().orElse(null);
            if (groupe != null && groupe.isChoixUnique()
                    && choisies.stream().anyMatch(o -> d.groupeId().equals(o.groupeId()))) {
                throw new BusinessException(groupe.getNom() + " : un seul choix possible");
            }
            choisies.add(actuelles.stream().filter(o -> o.memeChoix(d.groupeId(), libelle)).findFirst()
                    .orElseGet(() -> proposee(article, groupe, libelle)));
        }
        return List.copyOf(choisies);
    }

    private static OptionChoisie proposee(Article article, GroupeOptions groupe, String libelle) {
        Long categorie = article.getCategorie() == null ? null : article.getCategorie().getId();
        if (groupe == null || groupe.getCategories().stream().noneMatch(c -> c.getId().equals(categorie))) {
            throw new BusinessException(libelle + " n'est pas propose pour " + article.getNom());
        }
        return groupe.getChoix().stream().filter(c -> c.libelle().equalsIgnoreCase(libelle)).findFirst()
                .map(c -> new OptionChoisie(groupe.getId(), c.libelle(), c.prix()))
                .orElseThrow(() -> new BusinessException(libelle + " n'est plus propose pour " + article.getNom()));
    }

    private GroupeOptions charger(Long id) {
        return repository.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Groupe d'options", id));
    }
}
