package tg.parcauto.api.hotel;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Etat des chambres, menage et maintenance. Une tache de menage faite rend la
 * chambre propre ; une panne qui la bloque la met hors service jusqu'a sa reparation.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class MenageService {

    private final ChambreRepository chambres;
    private final TypeChambreRepository types;
    private final TacheHotelRepository taches;
    private final ReservationHotelRepository reservations;

    public record EtatChambre(Long id, String numero, String typeNom, String etage, String etat, String note,
                              String occupant, LocalDate departPrevu, LocalDate prochaineArrivee, String prochainClient,
                              long tachesOuvertes) {
    }

    @Transactional(readOnly = true)
    public List<EtatChambre> tableau() {
        LocalDate jour = SejoursService.aujourdhui();
        Map<Long, String> ty = types.findAll().stream().collect(Collectors.toMap(TypeChambre::getId, TypeChambre::getNom));
        List<ReservationHotel> ouvertes = reservations.findByStatutInOrderByArriveeAsc(List.of("CONFIRMEE", "EN_COURS"));
        Map<Long, ReservationHotel> occupants = ouvertes.stream().filter(r -> "EN_COURS".equals(r.getStatut()))
                .collect(Collectors.toMap(ReservationHotel::getChambreId, Function.identity(), (a, b) -> a));
        Map<Long, ReservationHotel> prochaines = ouvertes.stream().filter(r -> "CONFIRMEE".equals(r.getStatut())
                        && !r.getArrivee().isBefore(jour.minusDays(1)))
                .collect(Collectors.toMap(ReservationHotel::getChambreId, Function.identity(),
                        (a, b) -> a.getArrivee().isAfter(b.getArrivee()) ? b : a));
        Map<Long, Long> ouvertesParChambre = taches.findByStatutNotOrderByIdAsc("FAITE").stream()
                .collect(Collectors.groupingBy(TacheHotel::getChambreId, Collectors.counting()));
        return chambres.findAllByOrderByNumeroAsc().stream().filter(Chambre::isActif).map(c -> {
            ReservationHotel o = occupants.get(c.getId());
            ReservationHotel p = prochaines.get(c.getId());
            return new EtatChambre(c.getId(), c.getNumero(), ty.get(c.getTypeId()), c.getEtage(), c.getEtat(), c.getNote(),
                    o == null ? null : o.getClientNom(), o == null ? null : o.getDepart(),
                    p == null ? null : p.getArrivee(), p == null ? null : p.getClientNom(),
                    ouvertesParChambre.getOrDefault(c.getId(), 0L));
        }).toList();
    }

    public void changerEtat(Long chambreId, String etat, String auteur) {
        if (!List.of("PROPRE", "SALE", "EN_NETTOYAGE", "HORS_SERVICE").contains(etat)) {
            throw new BusinessException("Etat inconnu");
        }
        Chambre c = chambres.findById(chambreId).orElseThrow(() -> new ResourceNotFoundException("Chambre introuvable"));
        c.setEtat(etat);
        if ("PROPRE".equals(etat)) {
            // Menage fait sans passer par sa tache : la tache est close aussi.
            taches.findByStatutNotOrderByIdAsc("FAITE").stream()
                    .filter(t -> t.getChambreId().equals(chambreId) && "MENAGE".equals(t.getType()))
                    .forEach(t -> terminer(t, auteur));
        }
    }

    public record TacheRequete(@NotNull Long chambreId, @NotNull @Pattern(regexp = "MENAGE|MAINTENANCE") String type,
                               @Size(max = 500) String description, @Size(max = 150) String assignee,
                               /** Panne qui empeche de louer la chambre. */
                               boolean horsService) {
    }

    public record TacheVue(Long id, Long chambreId, String chambre, String type, String description, String statut,
                           String assignee, Instant creeLe, String creePar, Instant faiteLe, String faitePar) {
    }

    @Transactional(readOnly = true)
    public List<TacheVue> taches(boolean faites) {
        Map<Long, String> numeros = chambres.findAll().stream().collect(Collectors.toMap(Chambre::getId, Chambre::getNumero));
        List<TacheHotel> l = faites ? taches.findTop200ByStatutOrderByFaiteLeDesc("FAITE")
                : taches.findByStatutNotOrderByIdAsc("FAITE");
        return l.stream().sorted(faites ? Comparator.comparing(TacheHotel::getFaiteLe, Comparator.nullsLast(Comparator.reverseOrder()))
                        : Comparator.comparing(TacheHotel::getId))
                .map(t -> new TacheVue(t.getId(), t.getChambreId(), numeros.get(t.getChambreId()), t.getType(),
                        t.getDescription(), t.getStatut(), t.getAssignee(), t.getCreeLe(), t.getCreePar(), t.getFaiteLe(),
                        t.getFaitePar())).toList();
    }

    public void creer(TacheRequete r) {
        Chambre c = chambres.findById(r.chambreId()).orElseThrow(() -> new ResourceNotFoundException("Chambre introuvable"));
        TacheHotel t = new TacheHotel();
        t.setChambreId(c.getId());
        t.setType(r.type());
        t.setDescription(ConfigurationHotelService.vide(r.description()));
        t.setAssignee(ConfigurationHotelService.vide(r.assignee()));
        taches.save(t);
        if ("MAINTENANCE".equals(r.type()) && r.horsService()) {
            c.setEtat("HORS_SERVICE");
        } else if ("MENAGE".equals(r.type()) && "PROPRE".equals(c.getEtat())) {
            c.setEtat("SALE");
        }
    }

    public void avancer(Long id, String statut, String assignee, String auteur) {
        TacheHotel t = taches.findById(id).orElseThrow(() -> new ResourceNotFoundException("Tache introuvable"));
        if ("FAITE".equals(t.getStatut())) {
            throw new BusinessException("Cette tache est deja faite");
        }
        if (assignee != null) {
            t.setAssignee(ConfigurationHotelService.vide(assignee));
        }
        Chambre c = chambres.findById(t.getChambreId()).orElseThrow();
        switch (statut) {
            case "EN_COURS" -> {
                t.setStatut("EN_COURS");
                if ("MENAGE".equals(t.getType()) && !"HORS_SERVICE".equals(c.getEtat())) {
                    c.setEtat("EN_NETTOYAGE");
                }
            }
            case "FAITE" -> {
                terminer(t, auteur);
                if ("MENAGE".equals(t.getType()) && !"HORS_SERVICE".equals(c.getEtat())) {
                    c.setEtat("PROPRE");
                } else if ("MAINTENANCE".equals(t.getType()) && "HORS_SERVICE".equals(c.getEtat())) {
                    // Reparee : la chambre passe au menage avant d'etre louee.
                    c.setEtat("SALE");
                }
            }
            case "A_FAIRE" -> t.setStatut("A_FAIRE");
            default -> throw new BusinessException("Statut inconnu");
        }
    }

    private static void terminer(TacheHotel t, String auteur) {
        t.setStatut("FAITE");
        t.setFaiteLe(Instant.now());
        t.setFaitePar(auteur);
    }
}
