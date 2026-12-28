package tg.parcauto.api.hotel;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.plateforme.module.ModuleApplicatif;
import tg.parcauto.api.plateforme.module.ModuleService;
import tg.parcauto.api.plateforme.tenant.ContexteEntreprise;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

/**
 * Extras d'un sejour : prestations de l'hotel et locations de vehicules.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ExtraSejourService {

    private final ExtraSejourRepository extras;
    private final PrestationRepository prestations;
    private final ConfigurationHotelService config;
    private final ModuleService modules;
    private final JdbcTemplate jdbc;
    private final ReservationHotelService reservationsHotel;

    public record ExtraRequete(Long prestationId, @Size(max = 150) String libelle, @NotNull @Positive BigDecimal quantite,
                               @DecimalMin("0") BigDecimal prixUnitaire, LocalDate date, Long locationId) {
    }

    public ExtraSejour ajouterExtra(Long reservationId, ExtraRequete r, String auteur) {
        ReservationHotel x = reservationsHotel.charger(reservationId);
        if (!Set.of("CONFIRMEE", "EN_COURS").contains(x.getStatut())) {
            throw new BusinessException("La note de ce sejour est close");
        }
        ExtraSejour e = new ExtraSejour();
        String libelle = ConfigurationHotelService.vide(r.libelle());
        BigDecimal prix = r.prixUnitaire();
        if (r.prestationId() != null) {
            Prestation p = prestations.findById(r.prestationId())
                    .orElseThrow(() -> new ResourceNotFoundException("Prestation introuvable"));
            libelle = libelle == null ? p.getNom() : libelle;
            prix = prix == null ? p.getPrix() : prix;
        }
        if (r.locationId() != null) {
            if (!config.noteDeChambre()) {
                throw new BusinessException("Les vehicules se reglent a part (reglage de l'hotel)");
            }
            LocationFlotte loc = locationsFlotte().stream().filter(l -> l.id().equals(r.locationId())).findFirst()
                    .orElseThrow(() -> new BusinessException("Location introuvable ou deja mise sur une chambre"));
            libelle = libelle == null ? "Véhicule " + loc.immatriculation() + " — location " + loc.numero() : libelle;
            prix = prix == null ? loc.montantPropose() : prix;
            e.setLocationId(loc.id());
        }
        if (libelle == null || prix == null) {
            throw new BusinessException("Indiquez la prestation et son prix");
        }
        LocalDate date = r.date() == null ? SejoursService.aujourdhui() : r.date();
        e.setReservationId(x.getId());
        e.setDateExtra(date);
        e.setLibelle(libelle.length() > 150 ? libelle.substring(0, 150) : libelle);
        e.setQuantite(r.quantite());
        e.setPrixUnitaire(prix);
        e.setMontant(prix.multiply(r.quantite()).setScale(0, java.math.RoundingMode.HALF_UP));
        e.setAuteur(auteur);
        return extras.save(e);
    }

    public void annulerExtra(Long extraId) {
        ExtraSejour e = extras.findById(extraId).orElseThrow(() -> new ResourceNotFoundException("Extra introuvable"));
        ReservationHotel x = reservationsHotel.charger(e.getReservationId());
        if (!Set.of("CONFIRMEE", "EN_COURS").contains(x.getStatut())) {
            throw new BusinessException("La note de ce sejour est close");
        }
        e.setStatut("ANNULE");
    }

    /** Location de la Flotte : montant propose = tarif x jours (journee), sinon le tarif. */
    public record LocationFlotte(Long id, String numero, String immatriculation, String vehicule, String client,
                                 LocalDate debut, LocalDate fin, String typeLocation, BigDecimal tarif,
                                 BigDecimal montantPropose) {
    }

    @Transactional(readOnly = true)
    public List<LocationFlotte> locationsFlotte() {
        Long e = ContexteEntreprise.exiger();
        if (!modules.estActif(e, ModuleApplicatif.GESTION_PARC)) {
            return List.of();
        }
        return jdbc.query("""
                select l.id, l.numero, c.immatriculation, trim(coalesce(c.marque,'') || ' ' || coalesce(c.modele,'')),
                       coalesce(k.raison_sociale, k.nom), l.date_debut, l.date_fin, l.type_location, l.tarif
                from location l join camion c on c.id = l.camion_id left join client k on k.id = l.client_id
                where l.entreprise_id = ? and l.statut not in ('ANNULEE', 'BROUILLON')
                  and l.date_debut > current_date - 60
                  and not exists (select 1 from htl_extra x where x.location_id = l.id and x.statut = 'VALIDE')
                order by l.date_debut desc limit 100
                """, (rs, i) -> {
            LocalDate debut = rs.getObject(6, LocalDate.class);
            LocalDate fin = rs.getObject(7, LocalDate.class);
            BigDecimal tarif = rs.getBigDecimal(9) == null ? BigDecimal.ZERO : rs.getBigDecimal(9);
            String type = rs.getString(8);
            BigDecimal propose = "JOURNALIERE".equals(type) && debut != null && fin != null
                    ? tarif.multiply(BigDecimal.valueOf(Math.max(1, ChronoUnit.DAYS.between(debut, fin) + 1))) : tarif;
            return new LocationFlotte(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                    debut, fin, type, tarif, propose);
        }, e);
    }
}
