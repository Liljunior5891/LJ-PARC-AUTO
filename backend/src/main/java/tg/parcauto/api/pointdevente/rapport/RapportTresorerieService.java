package tg.parcauto.api.pointdevente.rapport;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.pointdevente.caisse.CaisseService;
import tg.parcauto.api.pointdevente.caisse.SessionCaisse;
import tg.parcauto.api.pointdevente.caisse.SessionCaisseRepository;
import tg.parcauto.api.pointdevente.vente.Vente;
import tg.parcauto.api.pointdevente.vente.VenteRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.DATE;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.DATE_HEURE;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.MONTANT;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.NOMBRE;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.TEXTE;

/**
 * Rapports de l'argent : journaux de caisse, de banque et du fonds de reserve, apports,
 * sessions de caisse.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RapportTresorerieService {

    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final VenteRepository venteRepository;
    private final SessionCaisseRepository sessionRepository;
    private final CaisseService caisseService;
    private final tg.parcauto.api.pointdevente.depense.DepensePdvRepository depenseRepository;
    private final tg.parcauto.api.pointdevente.fournisseur.ReglementFournisseurRepository reglementFournisseurRepository;
    private final tg.parcauto.api.pointdevente.caisse.MouvementCaisseRepository mouvementCaisseRepository;
    private final tg.parcauto.api.pointdevente.materiaux.ReglementClientRepository reglementClientRepository;
    private final tg.parcauto.api.pointdevente.materiaux.SoldeResteRepository soldeResteRepository;
    private final tg.parcauto.api.pointdevente.tresorerie.DegagementCoffreRepository degagementRepository;
    private final tg.parcauto.api.pointdevente.tresorerie.RemiseCaisseRepository remiseCaisseRepository;
    private final tg.parcauto.api.pointdevente.reserve.FondsReserveService fondsReserve;
    private final tg.parcauto.api.pointdevente.associe.DepotAssocieRepository depotAssocieRepository;
    private final tg.parcauto.api.pointdevente.financement.RetraitCompteRepository retraitCompteRepository;
    private final tg.parcauto.api.pointdevente.apport.ApportPdvRepository apportRepository;
    private final tg.parcauto.api.pointdevente.materiaux.DepotClientRepository depotClientRepository;
    private final tg.parcauto.api.pointdevente.fournisseur.AvanceFournisseurRepository avanceFournisseurRepository;

    /** Ecriture d'un journal : date, caisse ou origine, piece, libelle, auteur, entree ou sortie. */
    private record Ecriture(Instant date, String lieu, String piece, String libelle, String par,
                            BigDecimal entree, BigDecimal sortie) {
    }

    /**
     * Journal de caisse : tout ce qui est entre dans les tiroirs et en est sorti,
     * caisse par caisse et dans l'ordre : fond d'ouverture, ventes et reglements
     * en especes, remboursements, entrees et sorties (depenses, paiements de
     * fournisseurs, remises au gerant).
     */
    Rapport journalCaisse(Instant debut, Instant fin, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("JOURNAL_CAISSE", "Journal de caisse", periode)
                .colonne("date", "Date", DATE_HEURE)
                .colonne("caisse", "Caisse", TEXTE)
                .colonne("piece", "Piece", TEXTE)
                .colonne("libelle", "Operation", TEXTE)
                .colonne("par", "Par", TEXTE)
                .colonne("entree", "Entree", MONTANT)
                .colonne("sortie", "Sortie", MONTANT);
        List<Ecriture> ecritures = new java.util.ArrayList<>();
        for (SessionCaisse s : sessionRepository.findByOuverteLeGreaterThanEqualAndOuverteLeLessThanOrderByOuverteLeDesc(debut, fin)) {
            if (s.getFondInitial().signum() > 0) {
                ecritures.add(new Ecriture(s.getOuverteLe(), s.getCaisse().getNom(), s.getNumero(), "Fond de caisse a l'ouverture",
                        s.getCaissierNom(), s.getFondInitial(), null));
            }
        }
        for (Object[] v : venteRepository.encaissements(debut, fin)) {
            if (v[4] == tg.parcauto.api.pointdevente.vente.ModePaiementPdv.ESPECES) {
                ecritures.add(new Ecriture((Instant) v[0], (String) v[2], (String) v[1], "Vente en especes", (String) v[3],
                        (BigDecimal) v[5], null));
            }
        }
        for (Object[] g : reglementClientRepository.journal(debut, fin)) {
            if (g[4] == tg.parcauto.api.pointdevente.vente.ModePaiementPdv.ESPECES) {
                ecritures.add(new Ecriture((Instant) g[0], (String) g[2], (String) g[1], "Reglement client : " + g[6],
                        (String) g[3], (BigDecimal) g[5], null));
            }
        }
        for (Object[] g : depotClientRepository.journalDepots(debut, fin)) {
            if (g[4] == tg.parcauto.api.pointdevente.vente.ModePaiementPdv.ESPECES) {
                ecritures.add(new Ecriture((Instant) g[0], (String) g[2], (String) g[1], "Depot d'argent : " + g[6],
                        (String) g[3], (BigDecimal) g[5], null));
            }
        }
        for (Object[] s : soldeResteRepository.journal(debut, fin)) {
            if (s[4] == tg.parcauto.api.pointdevente.vente.ModePaiementPdv.ESPECES) {
                ecritures.add(new Ecriture((Instant) s[0], (String) s[2], (String) s[1], "Remboursement au client",
                        (String) s[3], null, (BigDecimal) s[5]));
            }
        }
        BigDecimal remisesGerant = BigDecimal.ZERO;
        for (tg.parcauto.api.pointdevente.caisse.MouvementCaisse m : mouvementCaisseRepository.periode(debut, fin)) {
            boolean entree = m.getType() == tg.parcauto.api.pointdevente.caisse.MouvementCaisse.Type.ENTREE;
            ecritures.add(new Ecriture(m.getDateMouvement(), m.getSession().getCaisse().getNom(), m.getSession().getNumero(),
                    m.getMotif(), m.getAuteurNom(), entree ? m.getMontant() : null, entree ? null : m.getMontant()));
            if (!entree && m.getMotif().startsWith("Remise ")) {
                remisesGerant = remisesGerant.add(m.getMontant());
            }
        }
        for (var v : remiseCaisseRepository.recettesVersees(debut, fin)) {
            ecritures.add(new Ecriture(v.getTraiteeLe(), v.getSession().getCaisse().getNom(), v.getSession().getNumero(),
                    "Remise " + v.getNumero() + " : recette de la fermeture", v.getTraiteeParNom(), null, v.getMontantValide()));
            remisesGerant = remisesGerant.add(v.getMontantValide());
        }
        ecritures.sort(java.util.Comparator.comparing(Ecriture::date));
        BigDecimal entrees = BigDecimal.ZERO;
        BigDecimal sorties = BigDecimal.ZERO;
        for (Ecriture e : ecritures) {
            r.ligne(e.date(), e.lieu(), e.piece(), e.libelle(), e.par(), e.entree(), e.sortie());
            entrees = entrees.add(e.entree() == null ? BigDecimal.ZERO : e.entree());
            sorties = sorties.add(e.sortie() == null ? BigDecimal.ZERO : e.sortie());
        }
        return r.total("entree", entrees).total("sortie", sorties)
                .indicateur("Entrees d'especes", entrees, MONTANT)
                .indicateur("Sorties d'especes", sorties, MONTANT)
                .indicateur("Dont remises au gerant", remisesGerant, MONTANT)
                .indicateur("Solde de la periode", entrees.subtract(sorties), MONTANT)
                .construire();
    }

    /**
     * Journal de banque, c'est-a-dire du compte de l'entreprise : depots du coffre
     * des gerants, remises validees par l'administrateur, ventes et reglements
     * par mobile money ou carte (un total par jour), puis depenses et paiements
     * de fournisseurs payes par la banque. Le solde court depuis l'origine.
     */
    Rapport journalBanque(Instant debut, Instant fin, ZoneId fuseau, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("JOURNAL_BANQUE", "Journal de banque", periode)
                .colonne("date", "Date", DATE_HEURE)
                .colonne("piece", "Piece", TEXTE)
                .colonne("libelle", "Operation", TEXTE)
                .colonne("par", "Par", TEXTE)
                .colonne("entree", "Credit", MONTANT)
                .colonne("sortie", "Debit", MONTANT)
                .colonne("solde", "Solde", MONTANT);
        Instant origine = Instant.parse("2000-01-01T00:00:00Z");
        List<Ecriture> ecritures = new java.util.ArrayList<>();
        for (var d : degagementRepository.findByStatutOrderByTraiteLeDesc(
                tg.parcauto.api.pointdevente.tresorerie.DegagementCoffre.Statut.VALIDE, org.springframework.data.domain.Pageable.unpaged())) {
            ecritures.add(new Ecriture(d.getTraiteLe(), null, d.getNumero(), "Depot en banque du coffre de " + d.getGerantNom()
                    + (d.getReferenceDepot() == null ? "" : " - bordereau " + d.getReferenceDepot()), d.getTraiteParNom(),
                    d.getMontantValide(), null));
        }
        for (var m : remiseCaisseRepository.verseesEntreprise(org.springframework.data.domain.Pageable.unpaged())) {
            ecritures.add(new Ecriture(m.getTraiteeLe(), null, m.getNumero(), "Remise de " + m.getCaissierNom() + " ("
                    + m.getSession().getCaisse().getNom() + ")", m.getTraiteeParNom(), m.getMontantValide(), null));
        }
        // Mobile money et carte : un total par jour et par moyen, pour ne pas noyer le journal.
        java.util.Map<String, BigDecimal> parJour = new java.util.TreeMap<>();
        for (Object[] v : venteRepository.encaissements(origine, fin)) {
            electronique(parJour, (Instant) v[0], v[4], (BigDecimal) v[5], "Ventes", fuseau);
        }
        for (Object[] g : reglementClientRepository.journal(origine, fin)) {
            electronique(parJour, (Instant) g[0], g[4], (BigDecimal) g[5], "Reglements clients", fuseau);
        }
        for (Object[] g : depotClientRepository.journalDepots(origine, fin)) {
            electronique(parJour, (Instant) g[0], g[4], (BigDecimal) g[5], "Depots de clients", fuseau);
        }
        java.time.LocalDate dernierJour = fin.minusSeconds(1).atZone(fuseau).toLocalDate();
        for (var a : avanceFournisseurRepository.validesPar(tg.parcauto.api.pointdevente.depense.ModeSortie.BANQUE, dernierJour)) {
            boolean avance = a.getType() == tg.parcauto.api.pointdevente.fournisseur.AvanceFournisseur.Type.AVANCE;
            ecritures.add(new Ecriture(a.getDateOperation().atTime(12, 0).atZone(fuseau).toInstant(), null, a.getNumero(),
                    (avance ? "Avance au fournisseur " : "Avance rendue par ") + a.getFournisseur().getNom(), a.getAuteurNom(),
                    avance ? null : a.getMontant(), avance ? a.getMontant() : null));
        }
        for (var d : depotClientRepository.remboursementsBanque(fin)) {
            ecritures.add(new Ecriture(d.getTraiteLe(), null, d.getNumero(), "Remboursement du depot de "
                    + d.getClient().getNom(), d.getTraitePar(), null, d.getMontant()));
        }
        for (var e : parJour.entrySet()) {
            String[] cle = e.getKey().split("\\|");
            java.time.LocalDate jour = java.time.LocalDate.parse(cle[0]);
            ecritures.add(new Ecriture(jour.atTime(23, 59).atZone(fuseau).toInstant(), null, null,
                    cle[1] + " du " + JOUR.format(jour), null, e.getValue(), null));
        }
        for (var dp : depenseRepository.payeesPar(tg.parcauto.api.pointdevente.depense.ModeSortie.BANQUE, dernierJour)) {
            ecritures.add(new Ecriture(dp.getDateDepense().atTime(12, 0).atZone(fuseau).toInstant(), null, dp.getNumero(),
                    "Depense " + dp.getCategorie().getNom() + " : " + dp.getLibelle(), dp.getAuteurNom(), null, dp.getMontant()));
        }
        for (var rf : reglementFournisseurRepository.payesPar(tg.parcauto.api.pointdevente.depense.ModeSortie.BANQUE, dernierJour)) {
            ecritures.add(new Ecriture(rf.getDateReglement().atTime(12, 0).atZone(fuseau).toInstant(), null, rf.getNumero(),
                    "Paiement fournisseur " + rf.getFournisseur().getNom() + " (" + rf.getCommande().getNumero() + ")",
                    rf.getAuteurNom(), null, rf.getMontant()));
        }
        // Fonds de reserve (compte separe) : les apports directs de l'entreprise quittent son compte.
        for (var a : fondsReserve.apportsEntreprise()) {
            ecritures.add(new Ecriture(a.date(), null, a.numero(), a.ecriture(), a.auteurNom(), null, a.montant()));
        }
        // Versements aux associes payes par le compte de l'entreprise (engages des la saisie).
        for (var d : depotAssocieRepository.engagesPar(tg.parcauto.api.pointdevente.associe.DepotAssocie.Source.BANQUE)) {
            ecritures.add(new Ecriture(d.getSoumisLe(), null, d.getNumero(),
                    tg.parcauto.api.pointdevente.tresorerie.MouvementsCoffreService.libelleVersement(d), d.getAuteurNom(),
                    null, d.getMontant()));
        }
        // Retraits de capital des financeurs des produits finances, verses par la banque.
        for (var retrait : retraitCompteRepository.versesPar(tg.parcauto.api.pointdevente.financement.RetraitCompte.Source.BANQUE)) {
            ecritures.add(new Ecriture(retrait.instantVersement(), null, retrait.getNumero(),
                    retrait.libelleTresorerie(), retrait.getTraiteParNom(), null, retrait.getMontant()));
        }
        // Apports de fonds des associes verses a la banque.
        for (var a : apportRepository.valides(tg.parcauto.api.pointdevente.apport.ApportPdv.Destination.BANQUE)) {
            ecritures.add(new Ecriture(a.getDateApport().atTime(12, 0).atZone(fuseau).toInstant(), null, a.getNumero(),
                    a.libelle(), a.getAuteurNom(), a.getMontant(), null));
        }
        ecritures.sort(java.util.Comparator.comparing(Ecriture::date));
        BigDecimal solde = BigDecimal.ZERO;
        BigDecimal ouverture = null;
        BigDecimal credits = BigDecimal.ZERO;
        BigDecimal debits = BigDecimal.ZERO;
        for (Ecriture e : ecritures) {
            if (!e.date().isBefore(fin)) {
                continue;
            }
            if (!e.date().isBefore(debut) && ouverture == null) {
                ouverture = solde;
                r.ligne(debut, null, "Solde au debut de la periode", null, null, null, solde);
            }
            solde = solde.add(e.entree() == null ? BigDecimal.ZERO : e.entree())
                    .subtract(e.sortie() == null ? BigDecimal.ZERO : e.sortie());
            if (!e.date().isBefore(debut)) {
                r.ligne(e.date(), e.piece(), e.libelle(), e.par(), e.entree(), e.sortie(), solde);
                credits = credits.add(e.entree() == null ? BigDecimal.ZERO : e.entree());
                debits = debits.add(e.sortie() == null ? BigDecimal.ZERO : e.sortie());
            }
        }
        if (ouverture == null) {
            ouverture = solde;
        }
        return r.total("entree", credits).total("sortie", debits)
                .indicateur("Solde au debut", ouverture, MONTANT)
                .indicateur("Credits", credits, MONTANT)
                .indicateur("Debits", debits, MONTANT)
                .indicateur("Solde a la fin", solde, MONTANT)
                .construire();
    }

    /**
     * Apports de fonds de la periode : qui a apporte, combien, comment et ou. Les
     * apports annules restent visibles mais ne comptent pas dans les totaux.
     */
    Rapport apports(java.time.LocalDate du, java.time.LocalDate au, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("APPORTS", "Apports de fonds des associes", periode)
                .colonne("date", "Date", DATE)
                .colonne("numero", "Piece", TEXTE)
                .colonne("apporteur", "Apporteur", TEXTE)
                .colonne("mode", "Versement", TEXTE)
                .colonne("reference", "Reference", TEXTE)
                .colonne("destination", "Verse a", TEXTE)
                .colonne("montant", "Montant", MONTANT)
                .colonne("statut", "Statut", TEXTE);
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal banque = BigDecimal.ZERO;
        BigDecimal especes = BigDecimal.ZERO;
        java.util.Map<String, BigDecimal> parApporteur = new java.util.TreeMap<>();
        List<tg.parcauto.api.pointdevente.apport.ApportPdv> liste = new java.util.ArrayList<>(apportRepository.periode(du, au));
        java.util.Collections.reverse(liste);
        for (var a : liste) {
            boolean valide = a.getStatut() == tg.parcauto.api.pointdevente.apport.ApportPdv.Statut.VALIDE;
            String ou = switch (a.getDestination()) {
                case BANQUE -> "Banque";
                case CAISSE -> "Caisse " + a.getSession().getCaisse().getNom() + " (" + a.getSession().getNumero() + ")";
                case COFFRE -> "Coffre de " + a.getCoffreNom();
            };
            r.ligne(a.getDateApport(), a.getNumero(), a.getApporteurNom(), a.getModeVersement().getLibelle(), a.getReference(),
                    ou, a.getMontant(), valide ? "Valide" : "Annule le " + JOUR.format(a.getAnnuleLe().atZone(ZoneId.of("Africa/Lome")))
                            + (a.getMotifAnnulation() == null ? "" : " : " + a.getMotifAnnulation()));
            if (valide) {
                total = total.add(a.getMontant());
                if (a.getDestination() == tg.parcauto.api.pointdevente.apport.ApportPdv.Destination.BANQUE) {
                    banque = banque.add(a.getMontant());
                } else {
                    especes = especes.add(a.getMontant());
                }
                parApporteur.merge(a.getApporteurNom(), a.getMontant(), BigDecimal::add);
            }
        }
        r.total("montant", total)
                .indicateur("Total des apports", total, MONTANT)
                .indicateur("Verses a la banque", banque, MONTANT)
                .indicateur("Verses en especes (caisse, coffre)", especes, MONTANT);
        for (var e : parApporteur.entrySet()) {
            r.indicateur("Apports de " + e.getKey(), e.getValue(), MONTANT);
        }
        return r.construire();
    }

    /**
     * Journal du fonds de reserve : les apports des associes et de l'entreprise en
     * credit, les depenses payees par le fonds en debit. Le solde court depuis le
     * premier apport.
     */
    Rapport journalFondsReserve(Instant debut, Instant fin, ZoneId fuseau, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("JOURNAL_FONDS_RESERVE", "Journal du fonds de reserve", periode)
                .colonne("date", "Date", DATE_HEURE)
                .colonne("piece", "Piece", TEXTE)
                .colonne("libelle", "Operation", TEXTE)
                .colonne("par", "Par", TEXTE)
                .colonne("entree", "Credit", MONTANT)
                .colonne("sortie", "Debit", MONTANT)
                .colonne("solde", "Solde", MONTANT);
        List<Ecriture> ecritures = new java.util.ArrayList<>();
        for (var a : fondsReserve.apports()) {
            ecritures.add(new Ecriture(a.date(), null, a.numero(), a.ecriture(), a.auteurNom(), a.montant(), null));
        }
        java.time.LocalDate dernierJour = fin.minusSeconds(1).atZone(fuseau).toLocalDate();
        for (var dp : depenseRepository.payeesPar(tg.parcauto.api.pointdevente.depense.ModeSortie.RESERVE, dernierJour)) {
            String par = dp.getApprouveePar() != null && !dp.getApprouveePar().equals(dp.getAuteurNom())
                    ? dp.getAuteurNom() + " (approuvee par " + dp.getApprouveePar() + ")" : dp.getAuteurNom();
            ecritures.add(new Ecriture(dp.getDateDepense().atTime(12, 0).atZone(fuseau).toInstant(), null, dp.getNumero(),
                    "Depense " + dp.getCategorie().getNom() + " : " + dp.getLibelle()
                            + (dp.getBeneficiaire() == null ? "" : " - " + dp.getBeneficiaire()), par, null, dp.getMontant()));
        }
        ecritures.sort(java.util.Comparator.comparing(Ecriture::date));
        BigDecimal solde = BigDecimal.ZERO;
        BigDecimal ouverture = null;
        BigDecimal credits = BigDecimal.ZERO;
        BigDecimal debits = BigDecimal.ZERO;
        for (Ecriture e : ecritures) {
            if (!e.date().isBefore(fin)) {
                continue;
            }
            if (!e.date().isBefore(debut) && ouverture == null) {
                ouverture = solde;
                r.ligne(debut, null, "Solde au debut de la periode", null, null, null, solde);
            }
            solde = solde.add(e.entree() == null ? BigDecimal.ZERO : e.entree())
                    .subtract(e.sortie() == null ? BigDecimal.ZERO : e.sortie());
            if (!e.date().isBefore(debut)) {
                r.ligne(e.date(), e.piece(), e.libelle(), e.par(), e.entree(), e.sortie(), solde);
                credits = credits.add(e.entree() == null ? BigDecimal.ZERO : e.entree());
                debits = debits.add(e.sortie() == null ? BigDecimal.ZERO : e.sortie());
            }
        }
        if (ouverture == null) {
            ouverture = solde;
        }
        return r.total("entree", credits).total("sortie", debits)
                .indicateur("Solde au debut", ouverture, MONTANT)
                .indicateur("Apports", credits, MONTANT)
                .indicateur("Depenses", debits, MONTANT)
                .indicateur("Solde a la fin", solde, MONTANT)
                .construire();
    }

    private static void electronique(java.util.Map<String, BigDecimal> parJour, Instant date, Object mode, BigDecimal montant,
                                     String nature, ZoneId fuseau) {
        String libelle = mode == tg.parcauto.api.pointdevente.vente.ModePaiementPdv.MOBILE_MONEY ? nature + " par mobile money"
                : mode == tg.parcauto.api.pointdevente.vente.ModePaiementPdv.CARTE ? nature + " par carte" : null;
        if (libelle != null && montant != null && montant.signum() > 0) {
            parJour.merge(date.atZone(fuseau).toLocalDate() + "|" + libelle, montant, BigDecimal::add);
        }
    }

    Rapport caisses(Instant debut, Instant fin, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("CAISSES", "Sessions de caisse", periode)
                .colonne("caisse", "Caisse", TEXTE)
                .colonne("session", "Session", TEXTE)
                .colonne("tenue", "Tenue par", TEXTE)
                .colonne("ouverture", "Ouverture", DATE_HEURE)
                .colonne("cloture", "Cloture", DATE_HEURE)
                .colonne("fond", "Fond de caisse", MONTANT)
                .colonne("commandes", "Commandes", NOMBRE)
                .colonne("ca", "Chiffre d'affaires", MONTANT)
                .colonne("attendu", "Especes attendues", MONTANT)
                .colonne("compte", "Especes comptees", MONTANT)
                .colonne("ecart", "Ecart", MONTANT)
                .colonne("statut", "Statut", TEXTE);
        BigDecimal ca = BigDecimal.ZERO;
        BigDecimal ecarts = BigDecimal.ZERO;
        long sessions = 0;
        for (SessionCaisse s : sessionRepository.findByOuverteLeGreaterThanEqualAndOuverteLeLessThanOrderByOuverteLeDesc(debut, fin)) {
            CaisseService.Reponse d = caisseService.rapport(s.getId());
            r.ligne(d.caisseNom(), d.numero(), d.caissierNom(), d.ouverteLe(), d.fermeeLe(), d.fondInitial(),
                    d.nombreVentes(), d.chiffreAffaires(),
                    d.montantTheorique() != null ? d.montantTheorique() : d.especesAttendues(),
                    d.montantCompte(), d.ecart(), d.statut() == SessionCaisse.Statut.OUVERTE ? "Ouverte" : "Fermee");
            ca = ca.add(d.chiffreAffaires());
            if (d.ecart() != null) {
                ecarts = ecarts.add(d.ecart());
            }
            sessions++;
        }
        return r.total("ca", ca).total("ecart", ecarts)
                .indicateur("Sessions", sessions, NOMBRE)
                .indicateur("Chiffre d'affaires", ca, MONTANT)
                .indicateur("Ecart cumule", ecarts, MONTANT)
                .construire();
    }
}
