package tg.parcauto.api.comptabilite;

import org.springframework.stereotype.Component;
import tg.parcauto.api.finance.commun.ModePaiement;
import tg.parcauto.api.finance.depense.Depense;
import tg.parcauto.api.finance.depense.ReglementFournisseurParc;
import tg.parcauto.api.finance.depense.StatutDepense;
import tg.parcauto.api.finance.facture.Facture;
import tg.parcauto.api.finance.facture.Paiement;
import tg.parcauto.api.finance.facture.StatutFacture;
import tg.parcauto.api.finance.recette.Recette;
import tg.parcauto.api.paie.AvancePaie;
import tg.parcauto.api.paie.BulletinPaie;
import tg.parcauto.api.paie.EmployePaie;
import tg.parcauto.api.pointdevente.apport.ApportPdv;
import tg.parcauto.api.pointdevente.approvisionnement.ReceptionCommande;
import tg.parcauto.api.pointdevente.depense.DepensePdv;
import tg.parcauto.api.pointdevente.depense.ModeSortie;
import tg.parcauto.api.pointdevente.fournisseur.AvanceFournisseur;
import tg.parcauto.api.pointdevente.fournisseur.ReglementFournisseur;
import tg.parcauto.api.pointdevente.materiaux.DepotClient;
import tg.parcauto.api.pointdevente.materiaux.ReglementClient;
import tg.parcauto.api.pointdevente.tresorerie.DegagementCoffre;
import tg.parcauto.api.pointdevente.tresorerie.RemiseCaisse;
import tg.parcauto.api.pointdevente.materiaux.RetourClient;
import tg.parcauto.api.pointdevente.materiaux.SoldeReste;
import tg.parcauto.api.pointdevente.reserve.ApportFonds;
import tg.parcauto.api.pointdevente.vente.ModePaiementPdv;
import tg.parcauto.api.pointdevente.vente.Vente;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;

import static tg.parcauto.api.comptabilite.PlanSyscohada.*;

/**
 * Ce que chaque operation des autres modules doit avoir passe en comptabilite,
 * d'apres son etat actuel : une liste de pieces (une par etape : validation,
 * paiement...), vide si l'operation est annulee ou pas encore validee.
 */
@Component
public class SourcesComptables {

    static final ZoneId FUSEAU = ZoneId.of("Africa/Lome");

    /** Mouvement d'un compte : montant positif au debit, negatif au credit. */
    public record Mouvement(String compte, BigDecimal montant, String libelle) {
    }

    public record Piece(String etape, String journal, LocalDate date, String libelle, String reference, List<Mouvement> mouvements) {
    }

    /** Reglages et comptes de charge, lus pour l'entreprise courante. */
    public interface Contexte {
        /** Taux de TVA en vigueur ce jour-la ; zero si l'entreprise n'y etait pas assujettie. */
        BigDecimal tauxTva(LocalDate jour);

        /** Compte de charge d'une categorie, a defaut {@code defaut}. */
        String compteDe(String cle, String defaut);

        /** Faux si la vente date d'avant la comptabilite et n'y a aucune ecriture. */
        default boolean venteReprise(Vente v) {
            return true;
        }
    }

    /**
     * Une sorte d'operation : sa classe, le champ date pour la reprise de
     * l'historique (et s'il est un instant), et ses pieces attendues.
     */
    public record Source<T>(String type, Class<T> classe, String champDate, boolean instant,
                            BiFunction<T, Contexte, List<Piece>> pieces) {
        @SuppressWarnings("unchecked")
        public List<Piece> piecesDe(Object entite, Contexte ctx) {
            return pieces.apply((T) entite, ctx);
        }
    }

    private final Map<Class<?>, Source<?>> parClasse;
    private final Map<String, Source<?>> parType;

    public SourcesComptables() {
        List<Source<?>> toutes = List.of(
                new Source<>("VENTE", Vente.class, "dateVente", true, SourcesComptables::vente),
                new Source<>("REGLEMENT_CLIENT", ReglementClient.class, "dateReglement", true, SourcesComptables::reglementClient),
                new Source<>("RETOUR_CLIENT", RetourClient.class, "dateRetour", true, SourcesComptables::retourClient),
                new Source<>("SOLDE_RESTE", SoldeReste.class, "dateSolde", true, SourcesComptables::soldeReste),
                new Source<>("DEPOT_CLIENT", DepotClient.class, "dateOperation", true, SourcesComptables::depotClient),
                new Source<>("DEPENSE_PDV", DepensePdv.class, "dateDepense", false, SourcesComptables::depensePdv),
                new Source<>("RECEPTION", ReceptionCommande.class, "recueLe", true, SourcesComptables::reception),
                new Source<>("REGLEMENT_FOURNISSEUR", ReglementFournisseur.class, "dateReglement", false, SourcesComptables::reglementFournisseur),
                new Source<>("AVANCE_FOURNISSEUR", AvanceFournisseur.class, "dateOperation", false, SourcesComptables::avanceFournisseur),
                new Source<>("APPORT", ApportPdv.class, "dateApport", false, SourcesComptables::apport),
                new Source<>("APPORT_FONDS", ApportFonds.class, "dateApport", true, SourcesComptables::apportFonds),
                new Source<>("REMISE_CAISSE", RemiseCaisse.class, "envoyeeLe", true, SourcesComptables::remiseCaisse),
                new Source<>("DEGAGEMENT_COFFRE", DegagementCoffre.class, "envoyeLe", true, SourcesComptables::degagement),
                new Source<>("DEPENSE_PARC", Depense.class, "dateDepense", false, SourcesComptables::depenseParc),
                new Source<>("REGLEMENT_FOURNISSEUR_PARC", ReglementFournisseurParc.class, "dateReglement", false, SourcesComptables::reglementParc),
                new Source<>("RECETTE", Recette.class, "dateRecette", false, SourcesComptables::recette),
                new Source<>("FACTURE", Facture.class, "dateEmission", false, SourcesComptables::facture),
                new Source<>("PAIEMENT_FACTURE", Paiement.class, "datePaiement", false, SourcesComptables::paiementFacture),
                new Source<>("BULLETIN_PAIE", BulletinPaie.class, "mois", false, SourcesComptables::bulletin),
                new Source<>("AVANCE_PAIE", AvancePaie.class, "dateAvance", false, SourcesComptables::avancePaie),
                new Source<>("PAIEMENT_SCOLARITE", tg.parcauto.api.ecole.PaiementScolarite.class, "datePaiement", false,
                        SourcesComptables::paiementScolarite),
                new Source<>("SEJOUR_HOTEL", tg.parcauto.api.hotel.ReservationHotel.class, "depart", false,
                        SourcesComptables::sejourHotel),
                new Source<>("PAIEMENT_HOTEL", tg.parcauto.api.hotel.PaiementHotel.class, "datePaiement", false,
                        SourcesComptables::paiementHotel));
        parClasse = toutes.stream().collect(Collectors.toMap(Source::classe, Function.identity()));
        parType = toutes.stream().collect(Collectors.toMap(Source::type, Function.identity()));
    }

    public Source<?> deClasse(Class<?> classe) {
        return parClasse.get(classe);
    }

    public Source<?> deType(String type) {
        return parType.get(type);
    }

    public java.util.Collection<Source<?>> toutes() {
        return parType.values();
    }

    // ------------------------------------------------------------- point de vente

    /**
     * Encaisse le jour de la vente, le reste au compte du client : ce qu'il regle ensuite passe par
     * ses reglements. Le reste du actuel ne sert donc pas ici, il compterait ces reglements deux fois.
     */
    static List<Piece> vente(Vente v, Contexte ctx) {
        BigDecimal depot = z(v.getPayeParDepot());
        BigDecimal tresorerie = z(v.getMontantPaye());
        // Tout a ete rendu : total nul, mais l'argent encaisse reste a constater.
        if (v.getStatut() != Vente.Statut.VALIDEE || nul(v.getTotal()) && nul(depot) && nul(tresorerie)) {
            return List.of();
        }
        BigDecimal credit = v.getTotal().subtract(tresorerie).subtract(depot);
        LocalDate jour = jour(v.getDateVente());
        List<Mouvement> m = new ArrayList<>();
        String tresor = v.getModePaiement() == ModePaiementPdv.COMPTE_CLIENT ? CLIENTS_AVANCES : tresorerie(v.getModePaiement());
        debit(m, tresor, tresorerie, "Encaissement");
        debit(m, CLIENTS_AVANCES, depot, "Paye sur le compte du client");
        debit(m, CLIENTS, credit, "Reste du par le client");
        produitTtc(m, VENTES_MARCHANDISES, v.getTotal(), ctx, jour, "Vente");
        return List.of(new Piece("VALIDATION", "VE", jour, "Vente " + v.getNumero()
                + (v.getClientNom() != null ? " - " + v.getClientNom() : ""), v.getNumero(), m));
    }

    /** Marchandise rendue : la vente a deja baisse, ce que le client avait paye en trop passe sur son compte. */
    static List<Piece> retourClient(RetourClient r, Contexte ctx) {
        if (r.getStatut() != RetourClient.Statut.VALIDE) {
            return List.of();
        }
        List<Mouvement> m = ctx.venteReprise(r.getVente()) ? paire(CLIENTS, CLIENTS_AVANCES, r.getMontantAvoir())
                : baisseDeVente(r.getVente(), r.getMontantDeduit(), r.getMontantAvoir(), ctx);
        return m.isEmpty() ? List.of() : List.of(new Piece("VALIDATION", "VE",
                jour(r.getTraiteLe() != null ? r.getTraiteLe() : r.getDateRetour()),
                "Avoir sur retour " + r.getNumero(), r.getNumero(), m));
    }

    /**
     * Baisse d'une vente d'avant la comptabilite : la vente n'ayant pas d'ecriture a corriger,
     * la piece du retour porte elle-meme la baisse du chiffre d'affaires et de la TVA.
     */
    private static List<Mouvement> baisseDeVente(Vente v, BigDecimal deduit, BigDecimal surCompte, Contexte ctx) {
        List<Mouvement> m = new ArrayList<>();
        produitTtc(m, VENTES_MARCHANDISES, z(deduit).add(z(surCompte)).negate(), ctx, jour(v.getDateVente()), "Vente annulee");
        credit(m, CLIENTS, deduit, "Deduit de ce que le client doit");
        credit(m, CLIENTS_AVANCES, surCompte, "Rendu sur le compte du client");
        return m;
    }

    /** Reste non emporte : la vente a deja baisse, ce que le client avait paye en trop lui est rendu. */
    static List<Piece> soldeReste(SoldeReste s, Contexte ctx) {
        if (s.getStatut() != SoldeReste.Statut.VALIDE) {
            return List.of();
        }
        List<Mouvement> m = new ArrayList<>();
        if (!ctx.venteReprise(s.getVente())) {
            // Le rembourse passe par le compte du client, puis en sort avec la ligne de tresorerie ci-dessous.
            m.addAll(baisseDeVente(s.getVente(), z(s.getMontantDeduit()).add(z(s.getMontantRembourse())), s.getMontantRenduDepot(), ctx));
        }
        String tresor = nul(s.getMontantRembourse()) ? null : tresorerie(s.getModeRemboursement());
        if (tresor != null) {
            m.addAll(paire(CLIENTS, tresor, s.getMontantRembourse()));
        }
        return m.isEmpty() ? List.of() : List.of(new Piece("VALIDATION", tresor == null ? "VE" : journalDe(tresor),
                jour(s.getDateSolde()), "Remboursement client " + s.getNumero(), s.getNumero(), m));
    }

    static List<Piece> reglementClient(ReglementClient r, Contexte ctx) {
        if (r.getStatut() != ReglementClient.Statut.VALIDE) {
            return List.of();
        }
        String tresor = r.getModePaiement() == ModePaiementPdv.COMPTE_CLIENT ? CLIENTS_AVANCES : tresorerie(r.getModePaiement());
        return List.of(new Piece("VALIDATION", journalDe(tresor), jour(r.getDateReglement()),
                "Reglement client " + r.getNumero(), r.getNumero(), paire(tresor, CLIENTS, r.getMontant())));
    }

    static List<Piece> depotClient(DepotClient d, Contexte ctx) {
        if (d.getStatut() != DepotClient.Statut.VALIDE) {
            return List.of();
        }
        String tresor = d.getSource() == DepotClient.Source.BANQUE ? BANQUE : tresorerie(d.getModePaiement());
        return List.of(switch (d.getType()) {
            case DEPOT -> new Piece("VALIDATION", journalDe(tresor), jour(d.getDateOperation()), "Depot client " + d.getNumero(),
                    d.getNumero(), paire(tresor, CLIENTS_AVANCES, d.getMontant()));
            case REMBOURSEMENT -> new Piece("VALIDATION", journalDe(tresor), jour(d.getDateOperation()), "Remboursement client " + d.getNumero(),
                    d.getNumero(), paire(CLIENTS_AVANCES, tresor, d.getMontant()));
            case AVOIR -> new Piece("VALIDATION", "VE", jour(d.getDateOperation()), "Avoir client " + d.getNumero(),
                    d.getNumero(), paire("7019", CLIENTS_AVANCES, d.getMontant()));
        });
    }

    static List<Piece> depensePdv(DepensePdv d, Contexte ctx) {
        if (d.getStatut() != DepensePdv.Statut.VALIDE) {
            return List.of();
        }
        String charge = ctx.compteDe(d.getCategorie() == null ? "PDV:" : "PDV:" + d.getCategorie().getId(), CHARGES_DIVERSES);
        String tresor = sortie(d.getMode());
        return List.of(new Piece("VALIDATION", journalDe(tresor), d.getDateDepense(), "Depense " + d.getNumero() + " - " + d.getLibelle(),
                d.getNumero(), paire(charge, tresor, d.getMontant())));
    }

    static List<Piece> reception(ReceptionCommande r, Contexte ctx) {
        if (nul(r.getValeur())) {
            return List.of();
        }
        String numero = r.getCommande().getNumero();
        return List.of(new Piece("VALIDATION", "AC", jour(r.getRecueLe()), "Reception commande " + numero
                + (r.getCommande().getFournisseur() != null ? " - " + r.getCommande().getFournisseur() : ""), numero,
                paire(ACHATS_MARCHANDISES, FOURNISSEURS, r.getValeur())));
    }

    static List<Piece> reglementFournisseur(ReglementFournisseur r, Contexte ctx) {
        if (r.getStatut() != ReglementFournisseur.Statut.VALIDE) {
            return List.of();
        }
        String tresor = sortie(r.getMode());
        return List.of(new Piece("VALIDATION", journalDe(tresor), r.getDateReglement(), "Reglement fournisseur " + r.getNumero()
                + " - " + r.getFournisseur().getNom(), r.getNumero(), paire(FOURNISSEURS, tresor, r.getMontant())));
    }

    static List<Piece> avanceFournisseur(AvanceFournisseur a, Contexte ctx) {
        if (a.getStatut() != AvanceFournisseur.Statut.VALIDE) {
            return List.of();
        }
        String tresor = sortie(a.getMode());
        boolean avance = a.getType() == AvanceFournisseur.Type.AVANCE;
        return List.of(new Piece("VALIDATION", journalDe(tresor), a.getDateOperation(),
                (avance ? "Avance fournisseur " : "Remboursement fournisseur ") + a.getNumero(), a.getNumero(),
                avance ? paire(FOURNISSEURS_AVANCES, tresor, a.getMontant()) : paire(tresor, FOURNISSEURS_AVANCES, a.getMontant())));
    }

    static List<Piece> apport(ApportPdv a, Contexte ctx) {
        if (a.getStatut() != ApportPdv.Statut.VALIDE) {
            return List.of();
        }
        String tresor = switch (a.getDestination()) {
            case BANQUE -> BANQUE;
            case CAISSE -> CAISSE;
            case COFFRE -> COFFRE;
        };
        return List.of(new Piece("VALIDATION", journalDe(tresor), a.getDateApport(), "Apport " + a.getNumero() + " - " + a.getApporteurNom(),
                a.getNumero(), paire(tresor, ASSOCIES_COMPTES_COURANTS, a.getMontant())));
    }

    /** Fonds de reserve alimente par le compte de l'entreprise, ou par un associe (compte courant). */
    static List<Piece> apportFonds(ApportFonds a, Contexte ctx) {
        boolean entreprise = a.getOrigine() == ApportFonds.Origine.ENTREPRISE;
        return List.of(new Piece("VALIDATION", entreprise ? "BQ" : "CA", jour(a.getDateApport()),
                "Apport au fonds de reserve " + a.getNumero() + (a.getAssocieNom() != null ? " - " + a.getAssocieNom() : ""),
                a.getNumero(), paire(FONDS_RESERVE, entreprise ? BANQUE : ASSOCIES_COMPTES_COURANTS, a.getMontant())));
    }

    static List<Piece> remiseCaisse(RemiseCaisse r, Contexte ctx) {
        if (r.getStatut() != RemiseCaisse.Statut.VALIDEE || nul(r.getMontantValide())) {
            return List.of();
        }
        return List.of(new Piece("VALIDATION", "CA", jour(r.getTraiteeLe() != null ? r.getTraiteeLe() : r.getEnvoyeeLe()),
                "Remise de caisse au coffre " + r.getNumero(), r.getNumero(), paire(COFFRE, CAISSE, r.getMontantValide())));
    }

    static List<Piece> degagement(DegagementCoffre d, Contexte ctx) {
        if (d.getStatut() != DegagementCoffre.Statut.VALIDE || nul(d.getMontantValide())) {
            return List.of();
        }
        LocalDate date = d.getDateDepot() != null ? d.getDateDepot() : jour(d.getTraiteLe() != null ? d.getTraiteLe() : d.getEnvoyeLe());
        return List.of(new Piece("VALIDATION", "BQ", date, "Versement du coffre en banque " + d.getNumero(), d.getNumero(),
                paire(BANQUE, COFFRE, d.getMontantValide())));
    }

    // ------------------------------------------------------------- parc

    static List<Piece> depenseParc(Depense d, Contexte ctx) {
        if (d.getStatut() != StatutDepense.VALIDEE) {
            return List.of();
        }
        String cle = d.getCategorieCharge() != null ? "CHARGE:" + d.getCategorieCharge().getId()
                : "PARC:" + (d.getCategorie() == null ? "AUTRE" : d.getCategorie().name());
        String defaut = PlanSyscohada.CHARGES_PARC.getOrDefault(d.getCategorie() == null ? "AUTRE" : d.getCategorie().name(), CHARGES_DIVERSES);
        String charge = ctx.compteDe(cle, defaut);
        String contrepartie = d.isAPayer() ? FOURNISSEURS : tresorerie(d.getModePaiement());
        return List.of(new Piece("VALIDATION", d.isAPayer() ? "AC" : journalDe(contrepartie), d.getDateDepense(),
                "Depense " + d.getNumero() + " - " + d.getLibelle(), d.getNumero(), paire(charge, contrepartie, d.getMontant())));
    }

    static List<Piece> reglementParc(ReglementFournisseurParc r, Contexte ctx) {
        if (r.getStatut() != ReglementFournisseurParc.Statut.VALIDE) {
            return List.of();
        }
        String tresor = tresorerie(r.getModePaiement());
        return List.of(new Piece("VALIDATION", journalDe(tresor), r.getDateReglement(), "Reglement fournisseur " + r.getNumero(),
                r.getNumero(), paire(FOURNISSEURS, tresor, r.getMontant())));
    }

    /** Recette sans facture ; une recette facturee passe par sa facture et son paiement. */
    static List<Piece> recette(Recette r, Contexte ctx) {
        if (r.getFacture() != null || nul(r.getMontant())) {
            return List.of();
        }
        String debit = r.getModePaiement() == null ? CLIENTS : tresorerie(r.getModePaiement());
        List<Mouvement> m = new ArrayList<>();
        debit(m, debit, r.getMontant(), "Recette");
        produitTtc(m, PRESTATIONS, r.getMontant(), ctx, r.getDateRecette(), r.getLibelle());
        return List.of(new Piece("VALIDATION", "VE", r.getDateRecette(), "Recette " + r.getNumero() + " - " + r.getLibelle(),
                r.getNumero(), m));
    }

    static List<Piece> facture(Facture f, Contexte ctx) {
        if (f.getStatut() == StatutFacture.BROUILLON || f.getStatut() == StatutFacture.ANNULEE || nul(f.getMontantTtc())) {
            return List.of();
        }
        List<Mouvement> m = new ArrayList<>();
        debit(m, CLIENTS, f.getMontantTtc(), "Client");
        credit(m, PRESTATIONS, f.getMontantTtc().subtract(z(f.getMontantTva())), "Prestations");
        credit(m, TVA_COLLECTEE, z(f.getMontantTva()), "TVA collectee");
        return List.of(new Piece("VALIDATION", "VE", f.getDateEmission(), "Facture " + f.getNumero()
                + (f.getClient() != null ? " - " + f.getClient().getRaisonSociale() : ""), f.getNumero(), m));
    }

    static List<Piece> paiementFacture(Paiement p, Contexte ctx) {
        if (nul(p.getMontant())) {
            return List.of();
        }
        String tresor = tresorerie(p.getModePaiement());
        String numero = p.getFacture().getNumero();
        return List.of(new Piece("VALIDATION", journalDe(tresor), p.getDatePaiement(), "Paiement facture " + numero, numero,
                paire(tresor, CLIENTS, p.getMontant())));
    }

    // ------------------------------------------------------------- paie

    static List<Piece> bulletin(BulletinPaie b, Contexte ctx) {
        if (b.getStatut() == BulletinPaie.Statut.BROUILLON) {
            return List.of();
        }
        List<Piece> pieces = new ArrayList<>();
        // Fin du mois de paie, ou le jour de validation s'il est plus tot (paie validee et payee avant la fin du mois).
        LocalDate fin = java.time.YearMonth.parse(b.getMois()).atEndOfMonth();
        if (b.getValideLe() != null && jour(b.getValideLe()).isBefore(fin)) {
            fin = jour(b.getValideLe());
        }
        List<Mouvement> m = new ArrayList<>();
        debit(m, SALAIRES, b.getBrut(), "Salaire brut");
        debit(m, CHARGES_SOCIALES, b.getCotisationsPatronales(), "Charges patronales");
        credit(m, CNSS, b.getCotisationsSalariales().add(b.getCotisationsPatronales()), "Cotisations sociales");
        credit(m, IMPOTS_RETENUS, b.getIrpp(), "IRPP retenu");
        credit(m, PERSONNEL_AVANCES, b.getRetenues(), "Avances et retenues");
        credit(m, PERSONNEL_REMUNERATIONS, b.getNetAPayer(), "Net a payer");
        pieces.add(new Piece("VALIDATION", "PA", fin, "Salaire " + b.getMois() + " - " + b.getNom(), b.getMatricule(), m));
        if (b.getStatut() == BulletinPaie.Statut.PAYE) {
            String tresor = salaire(b.getModePaiement());
            pieces.add(new Piece("PAIEMENT", journalDe(tresor), b.getPayeLe(), "Paiement salaire " + b.getMois() + " - " + b.getNom(),
                    b.getReferencePaiement(), paire(PERSONNEL_REMUNERATIONS, tresor, b.getNetAPayer())));
        }
        return pieces;
    }

    static List<Piece> avancePaie(AvancePaie a, Contexte ctx) {
        return List.of(new Piece("VALIDATION", "CA", a.getDateAvance(), "Avance sur salaire - " + a.getEmploye().nomComplet(), null,
                paire(PERSONNEL_AVANCES, CAISSE, a.getMontant())));
    }

    // ------------------------------------------------------------- ecole

    /** Scolarite encaissee : produit de prestation de services, sans TVA (enseignement exonere). */
    static List<Piece> paiementScolarite(tg.parcauto.api.ecole.PaiementScolarite p, Contexte ctx) {
        if (!"VALIDE".equals(p.getStatut()) || nul(p.getMontant())) {
            return List.of();
        }
        String tresor = switch (p.getMode()) {
            case "MOBILE_MONEY" -> MOBILE_MONEY;
            case "VIREMENT", "CHEQUE" -> BANQUE;
            default -> CAISSE;
        };
        return List.of(new Piece("VALIDATION", journalDe(tresor), p.getDatePaiement(), "Scolarite - recu " + p.getNumero(), p.getNumero(),
                paire(tresor, ctx.compteDe("ECOLE:SCOLARITE", PRESTATIONS), p.getMontant())));
    }

    // ------------------------------------------------------------- hotel

    /**
     * Sejour solde (ou client non venu) : nuits, extras et taxe dus par le client. Le
     * restaurant mis sur la chambre est deja passe par sa vente (4111) ; les paiements soldent le 4111.
     */
    static List<Piece> sejourHotel(tg.parcauto.api.hotel.ReservationHotel r, Contexte ctx) {
        boolean termine = "TERMINEE".equals(r.getStatut());
        if (!termine && !"NO_SHOW".equals(r.getStatut())) {
            return List.of();
        }
        BigDecimal prestations = z(r.getMontantNuits()).add(z(r.getMontantExtras())).subtract(z(r.getRemise()));
        BigDecimal taxe = z(r.getMontantTaxe());
        if (nul(prestations.add(taxe))) {
            return List.of();
        }
        LocalDate date = r.getPartiLe() != null ? jour(r.getPartiLe()) : r.getDepart();
        List<Mouvement> m = new ArrayList<>();
        debit(m, CLIENTS, prestations.add(taxe), "Note du sejour");
        produitTtc(m, ctx.compteDe("HOTEL:HEBERGEMENT", PRESTATIONS), prestations, ctx, date, "Hebergement et extras");
        credit(m, ctx.compteDe("HOTEL:TAXE_SEJOUR", IMPOTS_RETENUS), taxe, "Taxe de sejour");
        return List.of(new Piece("VALIDATION", "VE", date, (termine ? "Sejour " : "No-show ") + r.getNumero() + " - "
                + r.getClientNom(), termine && r.getFactureNumero() != null ? r.getFactureNumero() : r.getNumero(), m));
    }

    static List<Piece> paiementHotel(tg.parcauto.api.hotel.PaiementHotel p, Contexte ctx) {
        if (!"VALIDE".equals(p.getStatut()) || nul(p.getMontant())) {
            return List.of();
        }
        String tresor = switch (p.getMode()) {
            case "MOBILE_MONEY" -> MOBILE_MONEY;
            case "VIREMENT", "CHEQUE", "CARTE" -> BANQUE;
            default -> CAISSE;
        };
        return List.of(new Piece("VALIDATION", journalDe(tresor), p.getDatePaiement(), "Hotel - recu " + p.getNumero(),
                p.getNumero(), paire(tresor, CLIENTS, p.getMontant())));
    }

    // ------------------------------------------------------------- outils

    static String tresorerie(ModePaiementPdv mode) {
        if (mode == null) {
            return CAISSE;
        }
        return switch (mode) {
            case ESPECES, AUTRE -> CAISSE;
            case MOBILE_MONEY -> MOBILE_MONEY;
            case CARTE -> BANQUE;
            case COMPTE_CLIENT -> CLIENTS_AVANCES;
            // Note de chambre : due par le client de l'hotel, reglee a son depart.
            case CHAMBRE -> CLIENTS;
        };
    }

    static String tresorerie(ModePaiement mode) {
        if (mode == null) {
            return CAISSE;
        }
        return switch (mode) {
            case ESPECES, AUTRE -> CAISSE;
            case VIREMENT, CHEQUE, CARTE -> BANQUE;
            case MOBILE_MONEY -> MOBILE_MONEY;
            case COMPENSATION -> "4711";
        };
    }

    static String sortie(ModeSortie mode) {
        if (mode == null) {
            return CAISSE;
        }
        return switch (mode) {
            case CAISSE, ESPECES -> CAISSE;
            case COFFRE -> COFFRE;
            case BANQUE -> BANQUE;
            case RESERVE -> FONDS_RESERVE;
            case MOBILE_MONEY -> MOBILE_MONEY;
            case AVANCE -> FOURNISSEURS_AVANCES;
        };
    }

    static String salaire(EmployePaie.ModePaiement mode) {
        if (mode == null) {
            return CAISSE;
        }
        return switch (mode) {
            case ESPECES -> CAISSE;
            case VIREMENT, CHEQUE -> BANQUE;
            case MOBILE_MONEY -> MOBILE_MONEY;
        };
    }

    /** Journal d'un mouvement de tresorerie : banque pour la banque et le mobile money, caisse sinon. */
    static String journalDe(String compte) {
        return compte.startsWith("52") ? "BQ" : compte.startsWith("57") ? "CA" : "OD";
    }

    /** Produit TTC : HT au compte de produit et TVA collectee si l'entreprise y est assujettie. */
    static void produitTtc(List<Mouvement> m, String produit, BigDecimal ttc, Contexte ctx, LocalDate jour, String libelle) {
        BigDecimal taux = ctx.tauxTva(jour);
        if (taux.signum() > 0) {
            BigDecimal ht = ttc.multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(100).add(taux), 0, RoundingMode.HALF_UP);
            credit(m, produit, ht, libelle);
            credit(m, TVA_COLLECTEE, ttc.subtract(ht), "TVA collectee");
        } else {
            credit(m, produit, ttc, libelle);
        }
    }

    static List<Mouvement> paire(String debit, String credit, BigDecimal montant) {
        List<Mouvement> m = new ArrayList<>();
        debit(m, debit, montant, null);
        credit(m, credit, montant, null);
        return m;
    }

    static void debit(List<Mouvement> m, String compte, BigDecimal montant, String libelle) {
        if (!nul(montant)) {
            m.add(new Mouvement(compte, montant, libelle));
        }
    }

    static void credit(List<Mouvement> m, String compte, BigDecimal montant, String libelle) {
        if (!nul(montant)) {
            m.add(new Mouvement(compte, montant.negate(), libelle));
        }
    }

    static LocalDate jour(Instant i) {
        return i == null ? LocalDate.now(FUSEAU) : LocalDate.ofInstant(i, FUSEAU);
    }

    private static boolean nul(BigDecimal v) {
        return v == null || v.signum() == 0;
    }

    private static BigDecimal z(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
