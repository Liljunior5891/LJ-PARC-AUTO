package tg.parcauto.api.ecole;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.examen.personne.Eleve;
import tg.parcauto.api.examen.personne.EleveRepository;
import tg.parcauto.api.examen.structure.StructureService;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Bibliotheque : livres, prets aux eleves (par leur badge), retours et rappels. */
@Service
@RequiredArgsConstructor
@Transactional
public class BibliothequeService {

    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final LivreEcoleRepository livres;
    private final EmpruntLivreRepository emprunts;
    private final EleveRepository eleves;
    private final StructureService structure;
    private final ScolariteService scolarite;
    private final ReglagesEcoleService reglages;

    public record LivreRequete(@NotNull Long etablissementId, @NotBlank @Size(max = 200) String titre, @Size(max = 150) String auteur,
                               @Size(max = 50) String reference, @Size(max = 80) String rayon, @Min(0) @Max(100000) int exemplaires, boolean actif) {
    }

    public record LivreVue(Long id, String titre, String auteur, String reference, String rayon, int exemplaires, long disponibles, boolean actif) {
    }

    /** L'eleve par son matricule : saisi, choisi dans la liste ou lu sur son badge. */
    public record PretRequete(@NotNull Long livreId, @NotBlank @Size(max = 40) String matricule, @NotNull LocalDate retourPrevu) {
    }

    public record EmpruntVue(Long id, Long livreId, String titre, String reference, String eleve, String matricule, String classe,
                             LocalDate emprunteLe, LocalDate retourPrevu, LocalDate renduLe, boolean perdu, boolean enRetard) {
    }

    @Transactional(readOnly = true)
    public List<LivreVue> livres(Long etablissementId) {
        List<LivreEcole> liste = livres.findByEtablissementIdOrderByTitreAsc(etablissementId);
        Map<Long, Long> sortis = emprunts.findByLivreIdInOrderByIdDesc(liste.stream().map(LivreEcole::getId).toList()).stream()
                .filter(e -> e.getRenduLe() == null).collect(Collectors.groupingBy(EmpruntLivre::getLivreId, Collectors.counting()));
        return liste.stream().map(l -> new LivreVue(l.getId(), l.getTitre(), l.getAuteur(), l.getReference(), l.getRayon(), l.getExemplaires(),
                l.getExemplaires() - sortis.getOrDefault(l.getId(), 0L), l.isActif())).toList();
    }

    public void enregistrer(Long id, LivreRequete r) {
        LivreEcole l = id == null ? new LivreEcole() : verrouiller(id);
        if (id == null) {
            l.setEtablissementId(structure.etablissement(r.etablissementId()).getId());
        } else if (r.exemplaires() < emprunts.countByLivreIdAndRenduLeIsNull(id)) {
            throw new BusinessException("Des exemplaires sont encore chez des eleves : enregistrez d'abord leur retour");
        }
        l.setTitre(r.titre().trim());
        l.setAuteur(net(r.auteur()));
        l.setReference(net(r.reference()));
        l.setRayon(net(r.rayon()));
        l.setExemplaires(r.exemplaires());
        l.setActif(r.actif());
        livres.save(l);
    }

    @Transactional(readOnly = true)
    public List<EmpruntVue> emprunts(Long etablissementId, boolean enCours) {
        Map<Long, LivreEcole> parLivre = livres.findByEtablissementIdOrderByTitreAsc(etablissementId).stream()
                .collect(Collectors.toMap(LivreEcole::getId, Function.identity()));
        List<EmpruntLivre> liste = emprunts.findByLivreIdInOrderByIdDesc(parLivre.keySet()).stream()
                .filter(e -> !enCours || e.getRenduLe() == null).limit(500).toList();
        Map<Long, Eleve> parEleve = eleves.findAllById(liste.stream().map(EmpruntLivre::getEleveId).distinct().toList()).stream()
                .collect(Collectors.toMap(Eleve::getId, Function.identity()));
        Map<Long, String> classes = scolarite.nomsClasses();
        LocalDate auj = LocalDate.now(ScolariteService.FUSEAU);
        return liste.stream().map(x -> {
            LivreEcole l = parLivre.get(x.getLivreId());
            Eleve e = parEleve.get(x.getEleveId());
            return new EmpruntVue(x.getId(), l.getId(), l.getTitre(), l.getReference(), e.nomComplet(), e.getMatricule(), classes.get(e.getClasseId()),
                    x.getEmprunteLe(), x.getRetourPrevu(), x.getRenduLe(), x.isPerdu(), x.getRenduLe() == null && x.getRetourPrevu().isBefore(auj));
        }).toList();
    }

    public void preter(PretRequete r) {
        LocalDate auj = LocalDate.now(ScolariteService.FUSEAU);
        if (r.retourPrevu().isBefore(auj)) {
            throw new BusinessException("Le retour prevu ne peut pas etre passe");
        }
        LivreEcole l = verrouiller(r.livreId());
        Eleve e = eleves.findByEtablissementIdAndMatriculeIgnoreCase(l.getEtablissementId(), r.matricule().trim()).filter(Eleve::isActif)
                .orElseThrow(() -> new ResourceNotFoundException("Aucun eleve n'a le matricule " + r.matricule().trim()));
        if (emprunts.existsByLivreIdAndEleveIdAndRenduLeIsNull(l.getId(), e.getId())) {
            throw new BusinessException(e.nomComplet() + " a deja ce livre");
        }
        if (!l.isActif() || emprunts.countByLivreIdAndRenduLeIsNull(l.getId()) >= l.getExemplaires()) {
            throw new BusinessException("Aucun exemplaire disponible de « " + l.getTitre() + " »");
        }
        EmpruntLivre x = new EmpruntLivre();
        x.setLivreId(l.getId());
        x.setEleveId(e.getId());
        x.setEmprunteLe(auj);
        x.setRetourPrevu(r.retourPrevu());
        emprunts.save(x);
    }

    /** Retour du livre ; perdu, son exemplaire sort du fonds. */
    public void rendre(Long id, boolean perdu) {
        EmpruntLivre x = emprunts.verrouiller(id).orElseThrow(() -> new ResourceNotFoundException("Pret introuvable"));
        if (x.getRenduLe() != null) {
            throw new BusinessException("Ce livre est deja rendu");
        }
        x.setRenduLe(LocalDate.now(ScolariteService.FUSEAU));
        x.setPerdu(perdu);
        if (perdu) {
            LivreEcole l = verrouiller(x.getLivreId());
            l.setExemplaires(Math.max(0, l.getExemplaires() - 1));
        }
    }

    /** Previent les parents des livres en retard ; renvoie le nombre de messages. */
    public int rappeler(Long etablissementId) {
        int n = 0;
        for (EmpruntVue v : emprunts(etablissementId, true)) {
            Eleve e = v.enRetard() ? eleves.findByEtablissementIdAndMatriculeIgnoreCase(etablissementId, v.matricule()).orElse(null) : null;
            if (e != null && !ScolariteService.vide(e.getTelephoneParent())) {
                reglages.prevenirParent(e, "Bibliotheque : " + e.nomComplet() + " devait rendre « " + v.titre() + " » le "
                        + v.retourPrevu().format(JOUR) + ". Merci de le rapporter.", "ECOLE_BIBLIOTHEQUE");
                n++;
            }
        }
        return n;
    }

    private LivreEcole verrouiller(Long id) {
        return livres.verrouiller(id).orElseThrow(() -> new ResourceNotFoundException("Livre introuvable"));
    }

    private static String net(String s) {
        return ScolariteService.vide(s) ? null : s.trim();
    }
}
