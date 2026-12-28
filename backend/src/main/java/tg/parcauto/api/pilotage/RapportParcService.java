package tg.parcauto.api.pilotage;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.finance.depense.CarburantService;
import tg.parcauto.api.finance.depense.DepenseDto;
import tg.parcauto.api.finance.depense.DepenseService;
import tg.parcauto.api.finance.depense.RepartitionDepenseService;
import tg.parcauto.api.finance.facture.FactureDto;
import tg.parcauto.api.finance.facture.FactureService;
import tg.parcauto.api.finance.recette.RecetteDto;
import tg.parcauto.api.finance.recette.RecetteService;
import tg.parcauto.api.finance.rentabilite.RentabiliteDto;
import tg.parcauto.api.finance.rentabilite.RentabiliteService;
import tg.parcauto.api.maintenance.entretien.EntretienDto;
import tg.parcauto.api.maintenance.entretien.EntretienService;
import tg.parcauto.api.maintenance.incident.IncidentService;
import tg.parcauto.api.maintenance.pneu.PneuService;
import tg.parcauto.api.parc.camion.CamionDto;
import tg.parcauto.api.parc.camion.CamionService;
import tg.parcauto.api.parc.chauffeur.ChauffeurDto;
import tg.parcauto.api.parc.chauffeur.ChauffeurService;
import tg.parcauto.api.pointdevente.rapport.Rapport;
import tg.parcauto.api.pointdevente.rapport.Rapport.Format;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Predicate;

/**
 * Rapports du parc sous la forme commune aux autres modules (point de vente,
 * agences) : des indicateurs et un tableau, affiches a l'ecran puis exportes
 * en Excel ou CSV a l'identique. Le PDF reste l'edition detaillee de
 * {@link RapportPdfService}, plus riche que le seul tableau.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RapportParcService {

    private static final int LIGNES_MAX = 500;
    private static final int VEHICULES_DETAIL_MAX = 100;

    private final RentabiliteService rentabiliteService;
    private final PilotageService pilotageService;
    private final CamionService camionService;
    private final ChauffeurService chauffeurService;
    private final RecetteService recetteService;
    private final RepartitionDepenseService repartitions;
    private final DepenseService depenses;
    private final CarburantService carburantService;
    private final EntretienService entretienService;
    private final PneuService pneuService;
    private final IncidentService incidentService;
    private final FactureService factureService;

    /**
     * @param camionId vehicule retenu pour les rapports qui l'acceptent ; null pour tout le parc
     */
    public Rapport rapport(TypeRapportPdf type, LocalDate debut, LocalDate fin, Long camionId) {
        if (debut.isAfter(fin)) {
            throw new BusinessException("La date de debut est posterieure a la date de fin");
        }
        Long filtre = type.isSelectionCamions() ? camionId : null;
        String periode = "Du " + MiseEnPagePdf.date(debut) + " au " + MiseEnPagePdf.date(fin);
        Rapport.Constructeur r = new Rapport.Constructeur(type.name(), type.getLibelle(), periode);
        switch (type) {
            case PARC_GLOBAL -> parcGlobal(r, debut, fin);
            case CAMIONS_DETAIL -> vehicules(r, debut, fin, filtre);
            case FINANCIER -> financier(r, debut, fin);
            case RECETTES -> recettes(r, debut, fin, filtre);
            case DEPENSES -> depenses(r, debut, fin, filtre);
            case CARBURANT -> carburant(r, debut, fin, filtre);
            case MAINTENANCE -> maintenance(r, filtre);
            case CHAUFFEURS -> chauffeurs(r);
            case CREANCES -> creances(r);
        }
        return r.construire();
    }

    private void parcGlobal(Rapport.Constructeur r, LocalDate debut, LocalDate fin) {
        RentabiliteDto.Global g = rentabiliteService.global(debut, fin);
        r.indicateur("Recettes", g.totalRecettes(), Format.MONTANT)
                .indicateur("Depenses", g.totalDepenses(), Format.MONTANT)
                .indicateur("Resultat des vehicules", g.resultat(), Format.MONTANT)
                .indicateur("Marge", g.margePourcent(), Format.POURCENT);
        if (g.chargesGenerales().signum() > 0) {
            r.indicateur("Charges generales", g.chargesGenerales(), Format.MONTANT)
                    .indicateur("Resultat de l'entreprise", g.resultatNet(), Format.MONTANT);
        }
        r.colonne("immatriculation", "Vehicule", Format.TEXTE)
                .colonne("marque", "Marque", Format.TEXTE)
                .colonne("statut", "Statut", Format.TEXTE)
                .colonne("recettes", "Recettes", Format.MONTANT)
                .colonne("depenses", "Depenses", Format.MONTANT)
                .colonne("resultat", "Resultat", Format.MONTANT)
                .colonne("marge", "Marge", Format.POURCENT)
                .colonne("km", "Km", Format.NOMBRE)
                .colonne("coutKm", "Cout / km", Format.MONTANT)
                .colonne("revenuKm", "Revenu / km", Format.MONTANT);
        for (RentabiliteDto.LigneCamion c : g.camions()) {
            r.ligne(c.immatriculation(), c.marque(), c.statutLibelle(), c.recettes(), c.depenses(), c.resultat(),
                    c.margePourcent(), c.distanceKm(), c.coutParKm(), c.revenuParKm());
        }
        r.total("recettes", g.totalRecettes()).total("depenses", g.totalDepenses()).total("resultat", g.resultat());
    }

    /** Une ligne par vehicule : exploitation, finances, carburant et etat. */
    private void vehicules(Rapport.Constructeur r, LocalDate debut, LocalDate fin, Long camionId) {
        List<Long> cibles = camionId != null ? List.of(camionId) : tousLesCamions();
        // Une fiche complete coute plusieurs dizaines de requetes par vehicule.
        if (cibles.size() > VEHICULES_DETAIL_MAX) {
            throw new BusinessException("Plus de " + VEHICULES_DETAIL_MAX + " vehicules : choisissez un vehicule pour ce rapport");
        }
        r.colonne("immatriculation", "Vehicule", Format.TEXTE)
                .colonne("chauffeur", "Chauffeur", Format.TEXTE)
                .colonne("missions", "Missions", Format.NOMBRE)
                .colonne("km", "Km parcourus", Format.NOMBRE)
                .colonne("recettes", "Recettes", Format.MONTANT)
                .colonne("depenses", "Depenses", Format.MONTANT)
                .colonne("resultat", "Resultat", Format.MONTANT)
                .colonne("marge", "Marge", Format.POURCENT)
                .colonne("conso", "L / 100 km", Format.NOMBRE)
                .colonne("coutKm", "Cout / km", Format.MONTANT)
                .colonne("entretiens", "Entretiens a venir", Format.NOMBRE)
                .colonne("incidents", "Incidents ouverts", Format.NOMBRE)
                .colonne("documents", "Documents a renouveler", Format.NOMBRE);
        BigDecimal recettes = BigDecimal.ZERO;
        BigDecimal depenses = BigDecimal.ZERO;
        long km = 0;
        for (Long id : cibles) {
            CamionDto.Reponse c = camionService.parId(id);
            FicheSyntheseDto s = pilotageService.ficheSynthese(id, debut, fin);
            r.ligne(c.immatriculation(), s.chauffeurNom(), s.nombreMissions(), s.kilometresSurPeriode(), s.recettes(),
                    s.depenses(), s.resultat(), s.margePourcent(), s.consommationMoyenneL100km(), s.coutParKm(),
                    s.entretiensAVenir(), s.incidentsOuverts(), s.documentsAExpirer());
            recettes = recettes.add(s.recettes());
            depenses = depenses.add(s.depenses());
            km += s.kilometresSurPeriode();
        }
        r.indicateur("Vehicules", cibles.size(), Format.NOMBRE)
                .indicateur("Recettes", recettes, Format.MONTANT)
                .indicateur("Depenses", depenses, Format.MONTANT)
                .indicateur("Km parcourus", km, Format.NOMBRE);
        r.total("recettes", recettes).total("depenses", depenses).total("resultat", recettes.subtract(depenses)).total("km", km);
    }

    private void financier(Rapport.Constructeur r, LocalDate debut, LocalDate fin) {
        KpiDto kpi = pilotageService.kpi(debut, fin);
        FactureDto.Creances creances = factureService.creances();
        r.indicateur("Chiffre d'affaires", kpi.chiffreAffaires(), Format.MONTANT)
                .indicateur("Depenses", kpi.depenses(), Format.MONTANT)
                .indicateur("Resultat", kpi.resultat(), Format.MONTANT)
                .indicateur("Creances", creances.montantRestant(), Format.MONTANT)
                .indicateur("Cout au kilometre", kpi.coutParKm(), Format.MONTANT)
                .indicateur("Revenu au kilometre", kpi.revenuParKm(), Format.MONTANT)
                .indicateur("Taux d'utilisation", kpi.tauxUtilisationPourcent(), Format.POURCENT)
                .indicateur("Taux de disponibilite", kpi.tauxDisponibilitePourcent(), Format.POURCENT);
        r.colonne("categorie", "Categorie de depense", Format.TEXTE)
                .colonne("montant", "Montant", Format.MONTANT)
                .colonne("operations", "Operations", Format.NOMBRE);
        repartitionDepenses(r, debut, fin, null);
    }

    private void recettes(Rapport.Constructeur r, LocalDate debut, LocalDate fin, Long camionId) {
        BigDecimal total = BigDecimal.ZERO;
        for (RecetteDto.LigneType t : recetteService.repartitionParType(debut, fin, camionId)) {
            r.indicateur(t.libelle(), t.total(), Format.MONTANT);
            total = total.add(t.total());
        }
        r.colonne("numero", "Numero", Format.TEXTE)
                .colonne("date", "Date", Format.DATE)
                .colonne("vehicule", "Vehicule", Format.TEXTE)
                .colonne("type", "Type", Format.TEXTE)
                .colonne("libelle", "Libelle", Format.TEXTE)
                .colonne("client", "Client", Format.TEXTE)
                .colonne("montant", "Montant", Format.MONTANT);
        recetteService.rechercher(null, null, camionId, null, debut, fin, null,
                        PageRequest.of(0, LIGNES_MAX, Sort.by("dateRecette").descending()))
                .forEach(x -> r.ligne(x.numero(), x.dateRecette(), x.camionImmatriculation(), x.typeLibelle(), x.libelle(),
                        x.clientNom(), x.montant()));
        r.total("montant", total);
    }

    private void depenses(Rapport.Constructeur r, LocalDate debut, LocalDate fin, Long camionId) {
        BigDecimal total = BigDecimal.ZERO;
        for (DepenseDto.LigneCategorie c : repartitions.repartitionParCategorie(debut, fin, camionId)) {
            r.indicateur(c.libelle(), c.total(), Format.MONTANT);
            total = total.add(c.total());
        }
        r.colonne("numero", "Numero", Format.TEXTE)
                .colonne("date", "Date", Format.DATE)
                .colonne("vehicule", "Vehicule ou charge", Format.TEXTE)
                .colonne("categorie", "Categorie", Format.TEXTE)
                .colonne("nature", "Nature", Format.TEXTE)
                .colonne("libelle", "Libelle", Format.TEXTE)
                .colonne("fournisseur", "Fournisseur", Format.TEXTE)
                .colonne("montant", "Montant", Format.MONTANT);
        depenses.rechercher(null, null, null, camionId, null, debut, fin,
                        PageRequest.of(0, LIGNES_MAX, Sort.by("dateDepense").descending()))
                .forEach(x -> r.ligne(x.numero(), x.dateDepense(), x.camionImmatriculation(), x.categorieLibelle(),
                        x.sousCategorieLibelle(), x.libelle(), x.fournisseur(), x.montant()));
        // Les depenses refacturees au client figurent au detail mais pas au total, comme a l'ecran Depenses.
        r.total("montant", total);
    }

    private void carburant(Rapport.Constructeur r, LocalDate debut, LocalDate fin, Long camionId) {
        List<Long> cibles = camionId != null ? List.of(camionId) : tousLesCamions();
        r.colonne("date", "Date", Format.DATE)
                .colonne("vehicule", "Vehicule", Format.TEXTE)
                .colonne("station", "Station", Format.TEXTE)
                .colonne("compteur", "Compteur (km)", Format.NOMBRE)
                .colonne("distance", "Distance (km)", Format.NOMBRE)
                .colonne("litres", "Litres", Format.NOMBRE)
                .colonne("montant", "Montant", Format.MONTANT)
                .colonne("conso", "L / 100 km", Format.NOMBRE);
        BigDecimal litres = BigDecimal.ZERO;
        BigDecimal montant = BigDecimal.ZERO;
        long distance = 0;
        int pleins = 0;
        for (Long id : cibles) {
            var s = carburantService.synthese(id, debut, fin);
            for (var p : s.pleins()) {
                r.ligne(p.date(), s.camionImmatriculation(), p.station(), p.kilometrage(), p.distanceDepuisPleinPrecedent(),
                        p.litres(), p.montant(), p.consommationL100km());
            }
            litres = litres.add(s.totalLitres());
            montant = montant.add(s.totalMontant());
            distance += s.distanceCouverte();
            pleins += s.nombrePleins();
        }
        r.indicateur("Pleins", pleins, Format.NOMBRE)
                .indicateur("Litres", litres, Format.NOMBRE)
                .indicateur("Depense carburant", montant, Format.MONTANT)
                .indicateur("Km couverts", distance, Format.NOMBRE);
        r.total("litres", litres).total("montant", montant);
    }

    private void maintenance(Rapport.Constructeur r, Long camionId) {
        Predicate<Long> retenu = id -> camionId == null || camionId.equals(id);
        List<EntretienDto.Reponse> entretiens = entretienService.ouverts().stream().filter(e -> retenu.test(e.camionId())).toList();
        r.indicateur("Interventions ouvertes", entretiens.size(), Format.NOMBRE)
                .indicateur("Pneus a remplacer", pneuService.aRemplacer().stream().filter(p -> retenu.test(p.camionId())).count(),
                        Format.NOMBRE)
                .indicateur("Incidents ouverts", incidentService.ouverts().stream().filter(i -> retenu.test(i.camionId())).count(),
                        Format.NOMBRE);
        r.colonne("numero", "Numero", Format.TEXTE)
                .colonne("vehicule", "Vehicule", Format.TEXTE)
                .colonne("type", "Type", Format.TEXTE)
                .colonne("libelle", "Libelle", Format.TEXTE)
                .colonne("km", "Echeance (km)", Format.NOMBRE)
                .colonne("date", "Echeance", Format.DATE)
                .colonne("restant", "Km restants", Format.NOMBRE)
                .colonne("statut", "Statut", Format.TEXTE);
        for (EntretienDto.Reponse e : entretiens) {
            r.ligne(e.numero(), e.camionImmatriculation(), e.typeLibelle(), e.libelle(), e.kilometragePrevu(), e.datePrevue(),
                    e.kilometresRestants(), e.statutLibelle());
        }
    }

    private void chauffeurs(Rapport.Constructeur r) {
        List<ChauffeurDto.Reponse> effectif = chauffeurService.rechercher(null, null, true,
                PageRequest.of(0, LIGNES_MAX, Sort.by("nom"))).getContent();
        r.indicateur("Chauffeurs", effectif.size(), Format.NOMBRE)
                .indicateur("Permis a renouveler sous 60 jours", chauffeurService.permisAExpirer(60).size(), Format.NOMBRE);
        r.colonne("matricule", "Matricule", Format.TEXTE)
                .colonne("nom", "Nom", Format.TEXTE)
                .colonne("telephone", "Telephone", Format.TEXTE)
                .colonne("permis", "Permis", Format.TEXTE)
                .colonne("expiration", "Expiration du permis", Format.DATE)
                .colonne("garant", "Garant", Format.TEXTE)
                .colonne("statut", "Statut", Format.TEXTE);
        for (ChauffeurDto.Reponse c : effectif) {
            r.ligne(c.matricule(), c.nomComplet(), c.telephone(), c.categoriesPermis(), c.permisExpiration(), c.garantNom(),
                    c.statutLibelle());
        }
    }

    private void creances(Rapport.Constructeur r) {
        FactureDto.Creances c = factureService.creances();
        r.indicateur("Restant du", c.montantRestant(), Format.MONTANT)
                .indicateur("Montant facture", c.montantFacture(), Format.MONTANT)
                .indicateur("Deja encaisse", c.montantPaye(), Format.MONTANT)
                .indicateur("Factures en retard", c.nombreEnRetard(), Format.NOMBRE);
        r.colonne("facture", "Facture", Format.TEXTE)
                .colonne("client", "Client", Format.TEXTE)
                .colonne("emission", "Emission", Format.DATE)
                .colonne("echeance", "Echeance", Format.DATE)
                .colonne("ttc", "Total TTC", Format.MONTANT)
                .colonne("regle", "Regle", Format.MONTANT)
                .colonne("reste", "Reste du", Format.MONTANT)
                .colonne("statut", "Statut", Format.TEXTE);
        for (FactureDto.Reponse f : factureService.impayees()) {
            r.ligne(f.numero(), f.clientNom(), f.dateEmission(), f.dateEcheance(), f.montantTtc(), f.montantPaye(),
                    f.resteAPayer(), f.enRetard() ? "En retard" : f.statutLibelle());
        }
        r.total("reste", c.montantRestant());
    }

    private void repartitionDepenses(Rapport.Constructeur r, LocalDate debut, LocalDate fin, Long camionId) {
        BigDecimal total = BigDecimal.ZERO;
        for (DepenseDto.LigneCategorie c : repartitions.repartitionParCategorie(debut, fin, camionId)) {
            r.ligne(c.libelle(), c.total(), c.nombre());
            total = total.add(c.total());
        }
        r.total("montant", total);
    }

    private List<Long> tousLesCamions() {
        return camionService.rechercher(null, null, true, PageRequest.of(0, LIGNES_MAX))
                .map(CamionDto.Reponse::id)
                .getContent();
    }
}
