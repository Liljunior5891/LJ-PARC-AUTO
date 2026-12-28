package tg.parcauto.api.pointdevente.rapport;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.pointdevente.approvisionnement.CommandeFournisseur;
import tg.parcauto.api.pointdevente.approvisionnement.CommandeFournisseurRepository;
import tg.parcauto.api.pointdevente.restauration.Commande;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.DATE;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.DATE_HEURE;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.MONTANT;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.NOMBRE;
import static tg.parcauto.api.pointdevente.rapport.Rapport.Format.TEXTE;

/**
 * Rapports des achats : commandes, dettes et reglements des fournisseurs.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RapportAchatsService {

    private final CommandeFournisseurRepository commandeFournisseurRepository;
    private final tg.parcauto.api.pointdevente.fournisseur.ReglementFournisseurRepository reglementFournisseurRepository;
    private final tg.parcauto.api.pointdevente.fournisseur.DetteFournisseurService dettesFournisseur;
    private final tg.parcauto.api.pointdevente.fournisseur.FournisseurService fournisseurs;

    Rapport commandesFournisseurs(Instant debut, Instant fin, ZoneId fuseau, String periode, Long fournisseur) {
        Rapport.Constructeur r = new Rapport.Constructeur("COMMANDES_FOURNISSEURS", "Commandes fournisseurs", periode)
                .colonne("numero", "Commande", TEXTE)
                .colonne("date", "Date", DATE)
                .colonne("fournisseur", "Fournisseur", TEXTE)
                .colonne("produits", "Produits", NOMBRE)
                .colonne("montant", "Montant commande", MONTANT)
                .colonne("statut", "Statut", TEXTE)
                .colonne("livraison", "Livraison prevue", DATE)
                .colonne("recue", "Receptionnee le", DATE_HEURE)
                .colonne("valeurRecue", "Valeur recue", MONTANT);
        BigDecimal commande = BigDecimal.ZERO;
        BigDecimal recu = BigDecimal.ZERO;
        long enCours = 0;
        List<CommandeFournisseur> commandes = commandeFournisseurRepository.periode(
                debut.atZone(fuseau).toLocalDate(), fin.minusSeconds(1).atZone(fuseau).toLocalDate()).stream()
                .filter(c -> fournisseur == null || (c.getFiche() != null && c.getFiche().getId().equals(fournisseur)))
                .toList();
        for (CommandeFournisseur c : commandes) {
            BigDecimal valeurRecue = c.getLignes().stream()
                    .filter(l -> l.getQuantiteRecue() != null && l.getCoutUnitaire() != null)
                    .map(l -> l.getQuantiteRecue().multiply(l.getCoutUnitaire()))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            String statut = switch (c.getStatut()) {
                case EN_COURS -> "A receptionner";
                case PARTIELLE -> "Partiellement recue";
                case RECUE -> c.getSoldeeLe() != null ? "Soldee (incomplete)" : "Receptionnee";
                case ANNULEE -> "Annulee";
            };
            r.ligne(c.getNumero(), c.getDateCommande(), c.getFournisseur(), c.getLignes().size(), c.total(), statut,
                    c.getLivraisonPrevue(), c.getRecueLe(), c.getStatut().recue() ? valeurRecue : null);
            if (c.getStatut() != CommandeFournisseur.Statut.ANNULEE) {
                commande = commande.add(c.total());
            }
            recu = recu.add(valeurRecue);
            if (c.getStatut() == CommandeFournisseur.Statut.EN_COURS || c.getStatut() == CommandeFournisseur.Statut.PARTIELLE) {
                enCours++;
            }
        }
        return r.total("montant", commande).total("valeurRecue", recu)
                .indicateur("Commandes", commandes.size(), NOMBRE)
                .indicateur("Montant commande", commande, MONTANT)
                .indicateur("Valeur receptionnee", recu, MONTANT)
                .indicateur("A receptionner", enCours, NOMBRE)
                .construire();
    }

    /** Ce qui reste du a chaque fournisseur, commande par commande, les echeances depassees d'abord. */
    Rapport dettesFournisseurs(String periode, Long fournisseur) {
        Rapport.Constructeur r = new Rapport.Constructeur("DETTES_FOURNISSEURS", "Dettes fournisseurs", periode)
                .colonne("fournisseur", "Fournisseur", TEXTE)
                .colonne("commande", "Commande", TEXTE)
                .colonne("recue", "Receptionnee le", DATE_HEURE)
                .colonne("montant", "Valeur recue", MONTANT)
                .colonne("regle", "Deja regle", MONTANT)
                .colonne("reste", "Reste du", MONTANT)
                .colonne("echeance", "Echeance", DATE)
                .colonne("situation", "Situation", TEXTE);
        java.util.Map<Long, String> noms = new java.util.HashMap<>();
        for (CommandeFournisseur c : commandeFournisseurRepository.dettes(fournisseur)) {
            noms.put(c.getId(), c.getFiche() == null ? c.getFournisseur() : c.getFiche().getNom());
        }
        BigDecimal du = BigDecimal.ZERO;
        BigDecimal retard = BigDecimal.ZERO;
        List<tg.parcauto.api.pointdevente.fournisseur.DetteFournisseurService.Dette> dettes =
                new java.util.ArrayList<>(dettesFournisseur.toutesLesDettes().stream()
                        .filter(d -> noms.containsKey(d.commandeId())).toList());
        dettes.sort(java.util.Comparator
                .comparing((tg.parcauto.api.pointdevente.fournisseur.DetteFournisseurService.Dette d) -> !d.enRetard())
                .thenComparing(d -> noms.getOrDefault(d.commandeId(), "").toLowerCase()));
        for (var d : dettes) {
            r.ligne(noms.getOrDefault(d.commandeId(), ""), d.numero(), d.recueLe(), d.montantRecu(), d.regle(),
                    d.reste(), d.echeance(), d.enRetard() ? "En retard" : "A echoir");
            du = du.add(d.reste());
            if (d.enRetard()) {
                retard = retard.add(d.reste());
            }
        }
        return r.total("reste", du)
                .indicateur("Reste du", du, MONTANT)
                .indicateur("Dont en retard", retard, MONTANT)
                .indicateur("Commandes a payer", dettes.size(), NOMBRE)
                .construire();
    }

    Rapport reglementsFournisseurs(java.time.LocalDate debut, java.time.LocalDate fin, String periode,
                                           Long fournisseur) {
        Rapport.Constructeur r = new Rapport.Constructeur("REGLEMENTS_FOURNISSEURS", "Reglements fournisseurs", periode)
                .colonne("numero", "Reglement", TEXTE)
                .colonne("date", "Date", DATE)
                .colonne("fournisseur", "Fournisseur", TEXTE)
                .colonne("commande", "Commande", TEXTE)
                .colonne("mode", "Paiement", TEXTE)
                .colonne("reference", "Reference", TEXTE)
                .colonne("montant", "Montant", MONTANT)
                .colonne("auteur", "Par", TEXTE)
                .colonne("statut", "Statut", TEXTE);
        BigDecimal total = BigDecimal.ZERO;
        long nombre = 0;
        for (var g : reglementFournisseurRepository.periode(debut, fin)) {
            if (fournisseur != null && !g.getFournisseur().getId().equals(fournisseur)) {
                continue;
            }
            boolean valide = g.getStatut() == tg.parcauto.api.pointdevente.fournisseur.ReglementFournisseur.Statut.VALIDE;
            r.ligne(g.getNumero(), g.getDateReglement(), g.getFournisseur().getNom(), g.getCommande().getNumero(),
                    g.getMode().getLibelle(), g.getReference(), g.getMontant(), g.getAuteurNom(),
                    valide ? "Valide" : "Annule");
            if (valide) {
                total = total.add(g.getMontant());
                nombre++;
            }
        }
        return r.total("montant", total)
                .indicateur("Total regle", total, MONTANT)
                .indicateur("Paiements", nombre, NOMBRE)
                .construire();
    }

    /** Sous-titre du rapport, complete du fournisseur filtre. */
    String avecFournisseur(String periode, Long fournisseur) {
        if (fournisseur == null) {
            return periode;
        }
        return periode + " · " + fournisseurs.parId(fournisseur).nom();
    }
}
