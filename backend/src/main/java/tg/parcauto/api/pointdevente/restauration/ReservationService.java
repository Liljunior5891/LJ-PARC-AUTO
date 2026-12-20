package tg.parcauto.api.pointdevente.restauration;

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

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/** Reservations de tables. Elles previennent sans bloquer : une table reservee peut toujours etre ouverte. */
@Service
@RequiredArgsConstructor
@Transactional
public class ReservationService {

    /** Temps qu'un client garde sa table : deux reservations plus proches se genent. */
    static final Duration ECART = Duration.ofHours(2);
    /** Le plan montre la reservation deux heures avant, et jusqu'a trois heures apres si personne n'a tranche. */
    static final Duration AVANT = Duration.ofHours(2);
    static final Duration APRES = Duration.ofHours(3);

    private final ReservationRepository repository;
    private final TableRestaurantRepository tables;

    public record Requete(
            @NotNull Long tableId,
            @NotBlank @Size(max = 80) String nom,
            @Size(max = 30) String telephone,
            @NotNull @Min(1) @Max(200) Integer couverts,
            @NotNull Instant dateHeure,
            @Size(max = 255) String note) {
    }

    public record Statut(@NotNull Reservation.Statut statut) {
    }

    public record Reponse(Long id, Long tableId, String tableNom, String nom, String telephone, int couverts,
                          Instant dateHeure, String note, Reservation.Statut statut) {

        static Reponse de(Reservation r) {
            return new Reponse(r.getId(), r.getTable().getId(), r.getTable().getNom(), r.getNom(), r.getTelephone(),
                    r.getCouverts(), r.getDateHeure(), r.getNote(), r.getStatut());
        }
    }

    /** Periode lue en une fois ; le personnel de salle ne remonte pas au-dela de la veille. */
    static final Duration PERIODE_MAX = Duration.ofDays(31);

    @Transactional(readOnly = true)
    public List<Reponse> lister(Instant debut, Instant fin, boolean gestionnaire) {
        if (!gestionnaire) {
            Instant veille = Instant.now().minus(Duration.ofDays(2));
            debut = debut.isBefore(veille) ? veille : debut;
        }
        if (!fin.isAfter(debut)) {
            return List.of();
        }
        if (Duration.between(debut, fin).compareTo(PERIODE_MAX) > 0) {
            throw new BusinessException("Choisissez une periode de " + PERIODE_MAX.toDays() + " jours au plus");
        }
        return repository.entre(debut, fin).stream().map(Reponse::de).toList();
    }

    public Reponse creer(Requete r) {
        Reservation reservation = new Reservation();
        appliquer(reservation, r);
        return Reponse.de(repository.save(reservation));
    }

    public Reponse modifier(Long id, Requete r) {
        Reservation reservation = charger(id);
        if (reservation.getStatut() != Reservation.Statut.PREVUE) {
            throw new BusinessException("Cette reservation est deja close");
        }
        appliquer(reservation, r);
        return Reponse.de(reservation);
    }

    /** Client absent, reservation annulee, ou retour en arriere apres une erreur. L'arrivee passe par l'ouverture de la table. */
    public Reponse changerStatut(Long id, Reservation.Statut statut) {
        Reservation reservation = charger(id);
        if (statut == Reservation.Statut.ARRIVEE || reservation.getStatut() == Reservation.Statut.ARRIVEE) {
            throw new BusinessException("L'arrivee du client se note en ouvrant sa table");
        }
        if (statut == Reservation.Statut.PREVUE && reservation.getStatut() != Reservation.Statut.PREVUE) {
            exigerLibre(reservation.getTable().getId(), reservation.getDateHeure(), id);
        }
        reservation.setStatut(statut);
        return Reponse.de(reservation);
    }

    private void appliquer(Reservation reservation, Requete r) {
        // Une date passee n'est refusee que si on la choisit : corriger le nom d'un client en retard reste possible.
        if (!r.dateHeure().equals(reservation.getDateHeure())
                && r.dateHeure().isBefore(Instant.now().minus(Duration.ofMinutes(5)))) {
            throw new BusinessException("Choisissez une heure a venir");
        }
        TableRestaurant table = exigerLibre(r.tableId(), r.dateHeure(), reservation.getId());
        if (!table.isActif()) {
            throw new BusinessException("La table " + table.getNom() + " n'est plus au plan");
        }
        reservation.setTable(table);
        reservation.setNom(r.nom().trim());
        reservation.setTelephone(vide(r.telephone()));
        reservation.setCouverts(r.couverts());
        reservation.setDateHeure(r.dateHeure());
        reservation.setNote(vide(r.note()));
    }

    /** Table verrouillee : deux prises de reservation simultanees ne se croisent pas. */
    private TableRestaurant exigerLibre(Long tableId, Instant date, Long saufId) {
        TableRestaurant table = tables.verrouiller(tableId)
                .orElseThrow(() -> ResourceNotFoundException.of("Table", tableId));
        repository.attendues(tableId, date.minus(ECART), date.plus(ECART)).stream()
                .filter(autre -> !Objects.equals(autre.getId(), saufId))
                .findFirst()
                .ifPresent(autre -> {
                    throw new BusinessException("La table " + table.getNom() + " est deja reservee par " + autre.getNom()
                            + " a moins de " + ECART.toHours() + " h de cette heure : choisissez une autre table ou une autre heure");
                });
        return table;
    }

    private Reservation charger(Long id) {
        return repository.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Reservation", id));
    }

    private static String vide(String valeur) {
        return valeur == null || valeur.isBlank() ? null : valeur.trim();
    }
}
