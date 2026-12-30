package tg.parcauto.api.pointdevente.rapport;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.pointdevente.associe.AssocieService;
import tg.parcauto.api.pointdevente.associe.CompteAssocieService;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.DATE_HEURE;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.MONTANT;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.NOMBRE;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.POURCENT;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.TEXTE;

/**
 * Rapports des produits finances par des associes : ventes, comptes, financeurs, releve, retraits.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RapportProduitsFinancesService {

    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final tg.parcauto.api.pointdevente.financement.CompteSpecialService comptesSpeciaux;
    private final tg.parcauto.api.pointdevente.financement.RetraitCompteService retraitsComptes;
    private final AssocieService associes;
    private final CompteAssocieService comptesAssocies;

    /**
     * Ventes de la periode des produits auxquels un associe a part, ce qui lui a ete rembourse,
     * et ce qui lui reste disponible a l'instant (part gagnee, moins les versements deja engages).
     */
    Rapport ventesAssocies(Instant debut, Instant fin, ZoneId fuseau, String periode) {
        var parAssocie = associes.benefices(debut, fin).associes();
        Map<Long, BigDecimal> disponibles = comptesAssocies.synthese().associes().stream()
                .collect(Collectors.toMap(CompteAssocieService.Ligne::associeId, CompteAssocieService.Ligne::resteAVerser));
        var parts = comptesAssocies.versesEntre(Rapport.jour(debut, fuseau), Rapport.jourFin(fin, fuseau));
        var capital = retraitsComptes.versesEntre(Rapport.jour(debut, fuseau), Rapport.jourFin(fin, fuseau));
        Rapport.Constructeur r = new Rapport.Constructeur("VENTES_ASSOCIES", "Ventes des produits associes", periode)
                .colonne("associe", "Associe", TEXTE)
                .colonne("ventes", "Ventes", MONTANT)
                .colonne("marge", "Marge", MONTANT)
                .colonne("part", "Sa part", MONTANT)
                .colonne("verse", "Parts versees", MONTANT)
                .colonne("capital", "Capital rendu", MONTANT)
                .colonne("disponible", "Disponible actuellement", MONTANT);
        // Un produit partage figure chez chacun de ses associes : il ne compte qu'une fois dans les totaux.
        Set<List<Object>> comptes = new HashSet<>();
        BigDecimal ventes = BigDecimal.ZERO;
        BigDecimal marge = BigDecimal.ZERO;
        BigDecimal part = BigDecimal.ZERO;
        BigDecimal verse = BigDecimal.ZERO;
        BigDecimal rendu = BigDecimal.ZERO;
        BigDecimal disponible = BigDecimal.ZERO;
        for (var a : parAssocie) {
            BigDecimal v = parts.getOrDefault(a.associeId(), BigDecimal.ZERO);
            BigDecimal c = capital.getOrDefault(a.associeId(), BigDecimal.ZERO);
            BigDecimal d = disponibles.getOrDefault(a.associeId(), BigDecimal.ZERO);
            r.ligne(a.nom(), a.chiffreAffaires(), a.marge(), a.part(), v, c, d);
            for (var l : a.lignes()) {
                if (comptes.add(List.of(l.articleId(), l.produit()))) {
                    ventes = ventes.add(l.chiffreAffaires());
                    marge = marge.add(l.marge());
                }
            }
            part = part.add(a.part());
            verse = verse.add(v);
            rendu = rendu.add(c);
            disponible = disponible.add(d);
        }
        BigDecimal soldes = comptesSpeciaux.lister().stream().map(c -> c.situation().solde())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return r.total("ventes", ventes).total("marge", marge).total("part", part)
                .total("verse", verse).total("capital", rendu).total("disponible", disponible)
                .indicateur("Total des ventes des produits associes", ventes, MONTANT)
                .indicateur("Rembourse aux associes", verse.add(rendu), MONTANT)
                .indicateur("Disponible actuellement", disponible, MONTANT)
                .indicateur("Solde des comptes d'achat", soldes, MONTANT)
                .construire();
    }

    /** Etat de chaque compte special a l'instant : d'ou vient l'argent, ou il est. */
    Rapport comptesSpeciaux(String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("COMPTES_SPECIAUX", "Situation des comptes des produits finances", periode)
                .colonne("compte", "Compte", TEXTE)
                .colonne("financeurs", "Financeurs", TEXTE)
                .colonne("apports", "Apports et capital", MONTANT)
                .colonne("ventes", "Cout des ventes revenu", MONTANT)
                .colonne("achats", "Achats recus", MONTANT)
                .colonne("pertes", "Pertes", MONTANT)
                .colonne("retraits", "Retraits", MONTANT)
                .colonne("solde", "Solde", MONTANT)
                .colonne("stock", "Stock au cout", MONTANT)
                .colonne("capital", "Capital", MONTANT)
                .colonne("commandes", "Commandes en cours", MONTANT);
        BigDecimal[] t = {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
        int decouverts = 0;
        for (var c : comptesSpeciaux.lister()) {
            var s = c.situation();
            String financeurs = c.financeurs().stream()
                    .map(f -> f.nom() + " " + f.tauxFinancement().stripTrailingZeros().toPlainString() + " %")
                    .collect(java.util.stream.Collectors.joining(", "));
            r.ligne(c.nom() + (c.actif() ? "" : " (ferme)"), financeurs.isEmpty() ? "Entreprise seule" : financeurs,
                    s.apports(), s.coutVentes(), s.achats(), s.pertes(), s.retraits(), s.solde(), s.valeurStock(),
                    s.capital(), s.commandesEnCours());
            BigDecimal[] v = {s.apports(), s.coutVentes(), s.achats(), s.pertes(), s.retraits(), s.solde(), s.valeurStock(),
                    s.capital(), s.commandesEnCours()};
            for (int i = 0; i < t.length; i++) {
                t[i] = t[i].add(v[i]);
            }
            if (s.solde().signum() < 0) {
                decouverts++;
            }
        }
        String[] cles = {"apports", "ventes", "achats", "pertes", "retraits", "solde", "stock", "capital", "commandes"};
        for (int i = 0; i < cles.length; i++) {
            r.total(cles[i], t[i]);
        }
        return r.indicateur("Soldes des comptes", t[5], MONTANT)
                .indicateur("Stock finance au cout", t[6], MONTANT)
                .indicateur("Capital engage", t[7], MONTANT)
                .indicateur("Comptes a decouvert", decouverts, NOMBRE)
                .construire();
    }

    /** Part de chaque financeur dans chaque compte : apporte, attendu, ecart, avoir. */
    Rapport financeurs(String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("FINANCEURS", "Part des financeurs des produits finances", periode)
                .colonne("compte", "Compte", TEXTE)
                .colonne("financeur", "Financeur", TEXTE)
                .colonne("taux", "Taux de financement", POURCENT)
                .colonne("apporte", "Apporte (net)", MONTANT)
                .colonne("attendu", "Attendu", MONTANT)
                .colonne("ecart", "Ecart", MONTANT)
                .colonne("capital", "Part du capital", MONTANT)
                .colonne("avoir", "Avoir", MONTANT);
        java.util.Map<String, BigDecimal> parFinanceur = new java.util.TreeMap<>();
        BigDecimal total = BigDecimal.ZERO;
        for (var c : comptesSpeciaux.lister()) {
            for (var p : comptesSpeciaux.detail(c.id()).parts()) {
                r.ligne(c.nom(), p.nom(), p.tauxFinancement(), p.apporte(), p.attendu(), p.ecart(), p.partCapital(), p.avoir());
                total = total.add(p.avoir());
                parFinanceur.merge(p.nom(), p.avoir(), BigDecimal::add);
            }
        }
        r.total("avoir", total);
        for (var e : parFinanceur.entrySet()) {
            r.indicateur("Avoir de " + e.getKey(), e.getValue(), MONTANT);
        }
        return r.construire();
    }

    /** Toutes les operations des comptes speciaux dans la periode, avec le solde de chaque compte. */
    Rapport releveComptesSpeciaux(Instant debut, Instant fin, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("RELEVE_COMPTES_SPECIAUX", "Releve des comptes des produits finances", periode)
                .colonne("date", "Date", DATE_HEURE)
                .colonne("compte", "Compte", TEXTE)
                .colonne("operation", "Operation", TEXTE)
                .colonne("reference", "Piece", TEXTE)
                .colonne("financeur", "Financeur", TEXTE)
                .colonne("credit", "Credit", MONTANT)
                .colonne("debit", "Debit", MONTANT)
                .colonne("solde", "Solde du compte", MONTANT);
        record Ligne(String compte, tg.parcauto.api.pointdevente.financement.CalculCompteSpecialService.Mouvement m) {
        }
        List<Ligne> lignes = new java.util.ArrayList<>();
        for (var c : comptesSpeciaux.lister()) {
            for (var m : comptesSpeciaux.detail(c.id()).releve()) {
                if (!m.date().isBefore(debut) && m.date().isBefore(fin)) {
                    lignes.add(new Ligne(c.nom(), m));
                }
            }
        }
        lignes.sort(java.util.Comparator.comparing((Ligne l) -> l.m().date()));
        BigDecimal credits = BigDecimal.ZERO;
        BigDecimal debits = BigDecimal.ZERO;
        for (Ligne l : lignes) {
            var m = l.m();
            r.ligne(m.date(), l.compte(), m.libelle() + (m.annule() ? " (annule)" : ""), m.reference(), m.financeur(),
                    m.credit().signum() == 0 ? null : m.credit(), m.debit().signum() == 0 ? null : m.debit(), m.solde());
            if (!m.annule()) {
                credits = credits.add(m.credit());
                debits = debits.add(m.debit());
            }
        }
        return r.total("credit", credits).total("debit", debits)
                .indicateur("Entrees dans les comptes", credits, MONTANT)
                .indicateur("Sorties des comptes", debits, MONTANT)
                .indicateur("Variation", credits.subtract(debits), MONTANT)
                .construire();
    }

    /** Demandes de retrait et de depart de la periode, avec leur suite. */
    Rapport retraitsFinanceurs(Instant debut, Instant fin, String periode) {
        Rapport.Constructeur r = new Rapport.Constructeur("RETRAITS_FINANCEURS", "Retraits et departs des financeurs", periode)
                .colonne("date", "Demande le", DATE_HEURE)
                .colonne("numero", "Piece", TEXTE)
                .colonne("type", "Type", TEXTE)
                .colonne("compte", "Compte", TEXTE)
                .colonne("financeur", "Financeur", TEXTE)
                .colonne("statut", "Statut", TEXTE)
                .colonne("montant", "Verse", MONTANT)
                .colonne("rachat", "Dont stock rachete", MONTANT)
                .colonne("versement", "Versement", TEXTE);
        BigDecimal verse = BigDecimal.ZERO;
        BigDecimal rachat = BigDecimal.ZERO;
        long enAttente = 0;
        for (var x : retraitsComptes.retraitsDemandesEntre(debut, fin)) {
            boolean valide = x.statut() == tg.parcauto.api.pointdevente.financement.RetraitCompte.Statut.VALIDE;
            String statut = switch (x.statut()) {
                case DEMANDE -> "A valider" + (x.montantDemande() == null ? "" : " (" + x.montantDemande().setScale(0, java.math.RoundingMode.HALF_UP) + " F demandes)");
                case VALIDE -> "Verse";
                case REFUSE -> "Refuse" + (x.motifRefus() == null ? "" : " : " + x.motifRefus());
                case ANNULE -> "Annule" + (x.motifAnnulation() == null ? "" : " : " + x.motifAnnulation());
            };
            String versement = !valide ? null
                    : (x.source() == tg.parcauto.api.pointdevente.financement.RetraitCompte.Source.COFFRE
                    ? "Coffre de " + x.coffreNom() : "Banque" + (x.banque() == null ? "" : " " + x.banque()))
                    + " - " + x.reference() + " - " + JOUR.format(x.dateVersement());
            r.ligne(x.demandeLe(), x.numero(), x.typeLibelle(), x.compteNom(), x.associeNom(), statut,
                    valide ? x.montant() : null, valide && x.montantRachat().signum() > 0 ? x.montantRachat() : null, versement);
            if (valide) {
                verse = verse.add(x.montant());
                rachat = rachat.add(x.montantRachat());
            } else if (x.statut() == tg.parcauto.api.pointdevente.financement.RetraitCompte.Statut.DEMANDE) {
                enAttente++;
            }
        }
        return r.total("montant", verse).total("rachat", rachat)
                .indicateur("Verse aux financeurs", verse, MONTANT)
                .indicateur("Dont stock rachete par l'entreprise", rachat, MONTANT)
                .indicateur("Demandes a valider", enAttente, NOMBRE)
                .construire();
    }
}
