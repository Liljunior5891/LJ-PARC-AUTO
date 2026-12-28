package tg.parcauto.api.pointdevente.financement;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.pointdevente.catalogue.Article;
import tg.parcauto.api.pointdevente.catalogue.ArticleRepository;
import tg.parcauto.api.pointdevente.catalogue.Categorie;
import tg.parcauto.api.pointdevente.catalogue.CategorieRepository;
import tg.parcauto.api.pointdevente.reglage.ReglagePdvService;

import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Creer, renommer, fermer ou rouvrir un compte de produits finances.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class GestionCompteSpecialService {

    private final CompteSpecialRepository comptes;
    private final PerimetreCompteRepository perimetres;
    private final ArticleRepository articles;
    private final CategorieRepository categories;
    private final ReglagePdvService reglages;
    private final AlerteCompteService alertesComptes;
    private final CalculCompteSpecialService calculs;
    private final CompteSpecialService comptesSpeciaux;

    public record CompteRequete(@NotBlank @Size(max = 120) String nom, @Size(max = 500) String note) {
    }

    /** Ce que les formulaires proposent : associes, produits et categories libres ou deja dans ce compte. */
    public record Formulaire(List<CompteSpecialService.Choix> associes, List<CompteSpecialService.Choix> articles, List<CompteSpecialService.Choix> categories) {
    }

    @Transactional(readOnly = true)
    public Formulaire formulaire(Long compteId) {
        reglages.exigerAssocies();
        List<PerimetreCompte> ouvertes = perimetres.toutes().stream().filter(p -> p.getRetireLe() == null).toList();
        Set<Long> articlesPris = new HashSet<>();
        Set<Long> categoriesPrises = new HashSet<>();
        for (PerimetreCompte p : ouvertes) {
            if (p.getCompte().getId().equals(compteId)) {
                continue;
            }
            if (p.getArticle() != null) {
                articlesPris.add(p.getArticle().getId());
            } else {
                categoriesPrises.add(p.getCategorie().getId());
            }
        }
        return new Formulaire(
                comptesSpeciaux.comptesAssocies().stream().map(u -> new CompteSpecialService.Choix(u.getId(), u.nomComplet())).toList(),
                articles.findAll().stream().filter(a -> !articlesPris.contains(a.getId()))
                        .sorted(Comparator.comparing(Article::getNom, String.CASE_INSENSITIVE_ORDER))
                        .map(a -> new CompteSpecialService.Choix(a.getId(), a.getNom())).toList(),
                categories.findAll().stream().filter(c -> !categoriesPrises.contains(c.getId()))
                        .sorted(Comparator.comparing(Categorie::getNom, String.CASE_INSENSITIVE_ORDER))
                        .map(c -> new CompteSpecialService.Choix(c.getId(), c.getNom())).toList());
    }

    public CompteSpecialService.Resume creer(CompteRequete r) {
        reglages.exigerAssocies();
        String nom = r.nom().trim();
        if (comptes.existsByNomIgnoreCase(nom)) {
            throw new BusinessException("Un compte special porte deja le nom " + nom);
        }
        CompteSpecial c = new CompteSpecial();
        c.setNom(nom);
        c.setNote(vide(r.note()));
        c.setOuvertLe(Instant.now());
        comptes.save(c);
        CalculCompteSpecialService.Contexte ctx = calculs.contexte();
        return comptesSpeciaux.resume(c, ctx, calculs.calculer(c, ctx));
    }

    public CompteSpecialService.Resume modifier(Long id, CompteRequete r) {
        reglages.exigerAssocies();
        CompteSpecial c = comptesSpeciaux.charger(id);
        String nom = r.nom().trim();
        if (comptes.existsByNomIgnoreCaseAndIdNot(nom, id)) {
            throw new BusinessException("Un compte special porte deja le nom " + nom);
        }
        c.setNom(nom);
        c.setNote(vide(r.note()));
        CalculCompteSpecialService.Contexte ctx = calculs.contexte();
        return comptesSpeciaux.resume(c, ctx, calculs.calculer(c, ctx));
    }

    /** Ferme ou rouvre le compte ; ferme, il refuse les apports et les modifications de produits. */
    public CompteSpecialService.Resume activer(Long id, boolean actif) {
        alertesComptes.oublierAlertes();
        reglages.exigerAssocies();
        CompteSpecial c = comptesSpeciaux.charger(id);
        if (!actif && perimetres.toutes().stream()
                .anyMatch(p -> p.getCompte().getId().equals(id) && p.getRetireLe() == null)) {
            throw new BusinessException("Retirez d'abord les produits et categories du compte avant de le fermer");
        }
        c.setActif(actif);
        CalculCompteSpecialService.Contexte ctx = calculs.contexte();
        return comptesSpeciaux.resume(c, ctx, calculs.calculer(c, ctx));
    }

    private static String vide(String texte) {
        return texte == null || texte.isBlank() ? null : texte.trim();
    }
}
