package tg.parcauto.api.hotel;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Ce que la caisse du restaurant voit de l'hotel : les sejours en cours, sur
 * lesquels une vente peut etre mise quand l'hotel regle tout au depart.
 */
@Component
@RequiredArgsConstructor
public class NoteDeChambre {

    private final ModuleService modules;
    private final ConfigurationHotelService config;
    private final ReservationHotelRepository reservations;
    private final ChambreRepository chambres;

    public record SejourOuvert(Long id, String chambre, String client, LocalDate depart) {
    }

    public record Etat(boolean actif, List<SejourOuvert> sejours) {
    }

    @Transactional(readOnly = true)
    public boolean active() {
        return hotelActif() && config.noteDeChambre();
    }

    public boolean hotelActif() {
        return modules.estActif(ContexteEntreprise.exiger(), ModuleApplicatif.HOTEL);
    }

    /** Client en sejour dans cette chambre, s'il y en a un. */
    @Transactional(readOnly = true)
    public java.util.Optional<SejourOuvert> sejourDe(Chambre c) {
        return reservations.findFirstByChambreIdAndStatut(c.getId(), "EN_COURS")
                .map(r -> new SejourOuvert(r.getId(), c.getNumero(), r.getClientNom(), r.getDepart()));
    }

    /** Verrou jusqu'a la fin de la commande : un depart simultane attend, et la voit. Faux si le client est parti. */
    public boolean verrouillerSejour(Long sejourId) {
        return reservations.verrouiller(sejourId).filter(r -> "EN_COURS".equals(r.getStatut())).isPresent();
    }

    @Transactional(readOnly = true)
    public Etat etat() {
        if (!active()) {
            return new Etat(false, List.of());
        }
        Map<Long, String> numeros = chambres.findAll().stream().collect(Collectors.toMap(Chambre::getId, Chambre::getNumero));
        return new Etat(true, reservations.findByStatutOrderByArriveeAsc("EN_COURS").stream()
                .map(r -> new SejourOuvert(r.getId(), numeros.get(r.getChambreId()), r.getClientNom(), r.getDepart()))
                .sorted(java.util.Comparator.comparing(SejourOuvert::chambre)).toList());
    }

    /** Vente mise sur la chambre : le sejour doit etre en cours ; renvoie le nom porte sur le ticket. */
    public String exiger(Long sejourId) {
        if (!active()) {
            throw new BusinessException("La note de chambre n'est pas proposee par l'hotel");
        }
        if (sejourId == null) {
            throw new BusinessException("Choisissez la chambre du client");
        }
        // Verrou jusqu'a la fin de la vente : un depart simultane attend, et voit la vente sur la note.
        ReservationHotel r = reservations.verrouiller(sejourId).orElseThrow(() -> new BusinessException("Sejour introuvable"));
        if (!"EN_COURS".equals(r.getStatut())) {
            throw new BusinessException("Ce client n'est plus en sejour : encaissez autrement");
        }
        return r.getClientNom() + " - ch. " + chambres.findById(r.getChambreId()).map(Chambre::getNumero).orElse("?");
    }

    /** Une vente sur une note deja soldee (client parti) ne s'annule plus. */
    public void exigerNoteOuverte(Long sejourId) {
        reservations.verrouiller(sejourId).filter(r -> !"EN_COURS".equals(r.getStatut())).ifPresent(r -> {
            throw new BusinessException("La note du sejour " + r.getNumero() + " est close : la vente ne peut plus etre annulee");
        });
    }
}
