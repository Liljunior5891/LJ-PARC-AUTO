package tg.parcauto.api.pointdevente.restauration;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ResourceNotFoundException;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Salles et tables du restaurant, et plan de service avec l'occupation des tables. */
@Service
@RequiredArgsConstructor
@Transactional
public class SalleService {

    private final SalleRepository salleRepository;
    private final TableRestaurantRepository tableRepository;
    private final CommandeRepository commandeRepository;
    private final ReglageService reglageService;
    private final ReservationRepository reservations;

    // ------------------------------------------------------------ salles

    @Transactional(readOnly = true)
    public List<RestaurationDto.SalleReponse> salles() {
        return salleRepository.findAllByOrderByOrdreAscNomAsc().stream()
                .map(RestaurationDto.SalleReponse::de)
                .toList();
    }

    public RestaurationDto.SalleReponse creerSalle(RestaurationDto.SalleRequete r) {
        if (salleRepository.existsByNomIgnoreCase(r.nom().trim())) {
            throw new BusinessException("Une salle porte deja le nom " + r.nom().trim());
        }
        Salle salle = new Salle();
        appliquer(salle, r);
        return RestaurationDto.SalleReponse.de(salleRepository.save(salle));
    }

    public RestaurationDto.SalleReponse modifierSalle(Long id, RestaurationDto.SalleRequete r) {
        Salle salle = chargerSalle(id);
        if (salleRepository.existsByNomIgnoreCaseAndIdNot(r.nom().trim(), id)) {
            throw new BusinessException("Une salle porte deja le nom " + r.nom().trim());
        }
        appliquer(salle, r);
        return RestaurationDto.SalleReponse.de(salle);
    }

    // ------------------------------------------------------------ tables

    @Transactional(readOnly = true)
    public List<RestaurationDto.TableReponse> tables() {
        return tableRepository.toutes().stream().map(RestaurationDto.TableReponse::de).toList();
    }

    public RestaurationDto.TableReponse creerTable(RestaurationDto.TableRequete r) {
        if (tableRepository.existsByNomIgnoreCase(r.nom().trim())) {
            throw new BusinessException("Une table porte deja le nom " + r.nom().trim());
        }
        TableRestaurant table = new TableRestaurant();
        appliquer(table, r);
        return RestaurationDto.TableReponse.de(tableRepository.save(table));
    }

    public RestaurationDto.TableReponse modifierTable(Long id, RestaurationDto.TableRequete r) {
        TableRestaurant table = chargerTable(id);
        if (tableRepository.existsByNomIgnoreCaseAndIdNot(r.nom().trim(), id)) {
            throw new BusinessException("Une table porte deja le nom " + r.nom().trim());
        }
        if (Boolean.FALSE.equals(r.actif()) && table.isActif() && occupee(id)) {
            throw new BusinessException("La table " + table.getNom() + " a une commande en cours");
        }
        if (Boolean.FALSE.equals(r.actif()) && table.isActif()) {
            exigerSansReservation(table);
        }
        appliquer(table, r);
        return RestaurationDto.TableReponse.de(table);
    }

    /** Positions enregistrees en une fois a la fin de l'edition du plan. */
    public List<RestaurationDto.TableReponse> placer(List<RestaurationDto.PositionTable> positions) {
        for (RestaurationDto.PositionTable position : positions) {
            TableRestaurant table = chargerTable(position.id());
            table.setPosX(borne(position.posX(), 0, TableRestaurant.LARGEUR_PLAN - table.getLargeur()));
            table.setPosY(borne(position.posY(), 0, TableRestaurant.HAUTEUR_PLAN - table.getHauteur()));
        }
        return tables();
    }

    /** Une table qui a servi reste en base pour l'historique : elle est retiree du plan. */
    public void retirerTable(Long id) {
        TableRestaurant table = chargerTable(id);
        if (occupee(id)) {
            throw new BusinessException("La table " + table.getNom() + " a une commande en cours");
        }
        exigerSansReservation(table);
        table.setActif(false);
    }

    private void exigerSansReservation(TableRestaurant table) {
        if (reservations.existsByTableIdAndStatutAndDateHeureAfter(table.getId(), Reservation.Statut.PREVUE, Instant.now())) {
            throw new BusinessException("La table " + table.getNom() + " a des reservations a venir : deplacez-les d'abord");
        }
    }

    // -------------------------------------------------------------- plan

    /**
     * Plan de service. Le serveur ne voit que ses commandes et celles qu'aucun
     * serveur n'a encore prises (code QR) ; les tables des autres apparaissent
     * occupees, sans detail, et leurs commandes sans table ne figurent pas.
     */
    @Transactional(readOnly = true)
    public RestaurationDto.Plan plan(tg.parcauto.api.security.UtilisateurPrincipal utilisateur) {
        boolean serveurSeul = tg.parcauto.api.pointdevente.personnel.PersonnelService.serveurSeul(utilisateur);
        java.util.function.Predicate<Commande> sienne = c -> !serveurSeul
                || c.getServeurId() == null || c.getServeurId().equals(utilisateur.getId());
        List<Commande> ouvertes = commandeRepository.ouvertes();
        Map<Long, Commande> parTable = new HashMap<>();
        ouvertes.stream().filter(c -> c.getTable() != null).forEach(c -> {
            parTable.put(c.getTable().getId(), c);
            c.getTablesReunies().forEach(t -> parTable.put(t.getId(), c));
        });
        Instant maintenant = Instant.now();
        Map<Long, ReservationService.Reponse> attendues = new HashMap<>();
        reservations.entre(maintenant.minus(ReservationService.APRES), maintenant.plus(ReservationService.AVANT)).stream()
                .filter(r -> r.getStatut() == Reservation.Statut.PREVUE)
                // La plus proche de maintenant : un client jamais venu ne cache pas le suivant.
                .sorted(Comparator.comparing((Reservation r) -> Duration.between(r.getDateHeure(), maintenant).abs()))
                .forEach(r -> attendues.putIfAbsent(r.getTable().getId(), ReservationService.Reponse.de(r)));
        Map<Long, List<TableRestaurant>> tablesParSalle = tableRepository.toutes().stream()
                .filter(TableRestaurant::isActif)
                .collect(Collectors.groupingBy(t -> t.getSalle().getId()));

        List<RestaurationDto.SallePlan> salles = salleRepository.findAllByOrderByOrdreAscNomAsc().stream()
                .filter(Salle::isActif)
                .map(salle -> new RestaurationDto.SallePlan(
                        RestaurationDto.SalleReponse.de(salle),
                        tablesParSalle.getOrDefault(salle.getId(), List.of()).stream()
                                .sorted(Comparator.comparing(TableRestaurant::getNom, PAR_NUMERO))
                                .map(t -> new RestaurationDto.TablePlan(
                                        RestaurationDto.TableReponse.de(t),
                                        !parTable.containsKey(t.getId()) ? null
                                                : sienne.test(parTable.get(t.getId()))
                                                ? RestaurationDto.CommandeResume.de(parTable.get(t.getId()))
                                                : RestaurationDto.CommandeResume.masquee(parTable.get(t.getId())),
                                        attendues.get(t.getId())))
                                .toList()))
                .toList();
        List<RestaurationDto.CommandeResume> sansTable = ouvertes.stream()
                .filter(c -> c.getTable() == null)
                .filter(sienne)
                .map(RestaurationDto.CommandeResume::de)
                .toList();
        return new RestaurationDto.Plan(salles, sansTable, reglageService.courant().getDelaiAlerteMinutes());
    }

    // ----------------------------------------------------------- interne

    /** Tri naturel des noms : T2 avant T10. */
    private static final Comparator<String> PAR_NUMERO = (a, b) -> {
        String chiffresA = a.replaceAll("\\D", "");
        String chiffresB = b.replaceAll("\\D", "");
        String lettresA = a.replaceAll("\\d", "");
        String lettresB = b.replaceAll("\\d", "");
        int lettres = lettresA.compareToIgnoreCase(lettresB);
        if (lettres != 0 || chiffresA.isEmpty() || chiffresB.isEmpty() || chiffresA.length() > 9 || chiffresB.length() > 9) {
            return lettres != 0 ? lettres : a.compareToIgnoreCase(b);
        }
        return Integer.compare(Integer.parseInt(chiffresA), Integer.parseInt(chiffresB));
    };

    private boolean occupee(Long tableId) {
        return commandeRepository.occupee(tableId);
    }

    private void appliquer(Salle s, RestaurationDto.SalleRequete r) {
        s.setNom(r.nom().trim());
        if (r.ordre() != null) {
            s.setOrdre(r.ordre());
        }
        if (r.actif() != null) {
            s.setActif(r.actif());
        }
    }

    private void appliquer(TableRestaurant t, RestaurationDto.TableRequete r) {
        t.setSalle(chargerSalle(r.salleId()));
        t.setNom(r.nom().trim());
        if (r.places() != null) {
            t.setPlaces(r.places());
        }
        if (r.forme() != null) {
            t.setForme(r.forme());
        }
        if (r.largeur() != null) {
            t.setLargeur(r.largeur());
        }
        if (r.hauteur() != null) {
            t.setHauteur(r.hauteur());
        }
        if (r.posX() != null) {
            t.setPosX(r.posX());
        }
        if (r.posY() != null) {
            t.setPosY(r.posY());
        }
        // La table reste entiere sur le plan, meme agrandie pres d'un bord.
        t.setPosX(borne(t.getPosX(), 0, TableRestaurant.LARGEUR_PLAN - t.getLargeur()));
        t.setPosY(borne(t.getPosY(), 0, TableRestaurant.HAUTEUR_PLAN - t.getHauteur()));
        if (r.actif() != null) {
            t.setActif(r.actif());
        }
    }

    private static int borne(int valeur, int min, int max) {
        return Math.max(min, Math.min(max, valeur));
    }

    private Salle chargerSalle(Long id) {
        return salleRepository.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Salle", id));
    }

    private TableRestaurant chargerTable(Long id) {
        return tableRepository.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Table", id));
    }
}
