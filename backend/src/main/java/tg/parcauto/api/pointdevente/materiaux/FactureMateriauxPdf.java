package tg.parcauto.api.pointdevente.materiaux;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.parametrage.Societe;
import tg.parcauto.api.parametrage.SocieteService;
import tg.parcauto.api.pointdevente.vente.LigneVente;
import tg.parcauto.api.pointdevente.vente.Vente;
import tg.parcauto.api.pointdevente.vente.VenteService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Facture A4 d'une vente. Les prix de la caisse sont TTC : quand la TVA est active dans
 * les reglages, la facture en detaille la part au taux de la societe.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FactureMateriauxPdf {

    private final VenteService venteService;
    private final ReglageMateriauxService reglages;
    private final SocieteService societeService;
    private final LivraisonClientService livraisons;
    private final GabaritMateriauxPdf gabarit;

    public byte[] facture(Long venteId) {
        ReglageMateriaux reglage = reglages.exiger();
        if (!reglage.isFactureA4()) {
            throw new BusinessException("La facture A4 est desactivee dans les reglages");
        }
        Vente v = venteService.detail(venteId);
        Societe societe = societeService.entite();
        List<GabaritMateriauxPdf.Ligne> lignes = new ArrayList<>();
        for (LigneVente l : v.getLignes()) {
            // Une ligne entierement soldee n'est plus vendue : l'avoir en garde la trace.
            if (l.getQuantite().signum() > 0) {
                lignes.add(new GabaritMateriauxPdf.Ligne(l.getLibelle(), GabaritMateriauxPdf.unite(l.getConditionnement(), l.getArticle().getUnite()),
                        l.getQuantite(), l.getPrixUnitaire(), l.getRemise(), l.getTotal()));
            }
        }
        if (v.isRemisesMasquees()) {
            lignes = prixNets(lignes, v.getRemise());
        }
        ClientPdv c = v.getClient();
        GabaritMateriauxPdf.Destinataire destinataire = c == null
                ? new GabaritMateriauxPdf.Destinataire(v.getClientNom() == null ? "Client comptoir" : v.getClientNom(), null, null, null, null)
                : new GabaritMateriauxPdf.Destinataire(c.getNom(), c.getTelephone(), c.getAdresse(), c.getNif(), c.getCode());

        List<String[]> references = new ArrayList<>();
        references.add(new String[]{"Facture N° :", v.getNumero()});
        references.add(new String[]{"Date :", GabaritMateriauxPdf.DATE.format(v.getDateVente().atZone(GabaritMateriauxPdf.ZONE))});
        if (v.getEcheance() != null && v.getResteDu().signum() > 0) {
            references.add(new String[]{"Échéance :", GabaritMateriauxPdf.DATE.format(v.getEcheance())});
        }
        references.add(new String[]{"Vendeur :", v.getCaissierNom()});
        references.add(new String[]{"Paiement :", v.getModePaiement().getLibelle()});

        List<String[]> soldes = new ArrayList<>();
        BigDecimal paye = v.getTotal().subtract(v.getResteDu());
        if (v.getStatut() == Vente.Statut.VALIDEE && v.getResteDu().signum() > 0) {
            soldes.add(new String[]{"Déjà payé :", GabaritMateriauxPdf.montant(paye) + " F"});
            soldes.add(new String[]{"Reste à payer :", GabaritMateriauxPdf.montant(v.getResteDu()) + " F"});
        }

        // Ce qui n'est pas encore remis reste du au client : la facture le rappelle.
        StringBuilder aLivrer = new StringBuilder();
        if (v.getStatut() == Vente.Statut.VALIDEE) {
            for (LigneVente l : v.getLignes()) {
                if (l.resteALivrer().signum() > 0) {
                    String u = GabaritMateriauxPdf.unite(l.getConditionnement(), l.getArticle().getUnite());
                    aLivrer.append(aLivrer.isEmpty() ? "Reste à livrer à ce jour : " : ", ")
                            .append(GabaritMateriauxPdf.quantite(l.resteALivrer())).append(u == null ? "" : " " + u)
                            .append(" - ").append(l.getLibelle());
                }
            }
        }
        StringBuilder avoirs = new StringBuilder();
        for (SoldeReste s : livraisons.soldesValides(venteId)) {
            avoirs.append(avoirs.isEmpty() ? "" : "\n").append("Avoir ").append(s.getNumero()).append(" du ")
                    .append(GabaritMateriauxPdf.DATE.format(s.getDateSolde().atZone(GabaritMateriauxPdf.ZONE))).append(" : ").append(GabaritMateriauxPdf.montant(s.getMontant()))
                    .append(" F retirés de cette facture");
        }
        return gabarit.produire(societe, reglage, v.getStatut() == Vente.Statut.ANNULEE ? "FACTURE ANNULÉE" : "FACTURE",
                destinataire, "FACTURÉ À :", references, lignes, v.getTotalBrut(), v.getRemise(), v.getTotal(),
                soldes, GabaritMateriauxPdf.joindre(aLivrer.toString(), avoirs.toString(), societe.getMentionsFacture()), false,
                !v.isRemisesMasquees(), reglage.getMentionNonRetour());
    }

    /**
     * Remises masquees (choix du caissier) : chaque ligne porte son prix net, la
     * remise globale etant repartie au prorata ; la somme des lignes reste le total.
     */
    private static List<GabaritMateriauxPdf.Ligne> prixNets(List<GabaritMateriauxPdf.Ligne> lignes, BigDecimal remiseGlobale) {
        BigDecimal brut = lignes.stream().map(GabaritMateriauxPdf.Ligne::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal remise = remiseGlobale == null ? BigDecimal.ZERO : remiseGlobale;
        BigDecimal reste = remise;
        List<GabaritMateriauxPdf.Ligne> nets = new ArrayList<>();
        for (int i = 0; i < lignes.size(); i++) {
            GabaritMateriauxPdf.Ligne l = lignes.get(i);
            BigDecimal part = i == lignes.size() - 1 || brut.signum() == 0 ? reste
                    : remise.multiply(l.total()).divide(brut, 0, RoundingMode.HALF_UP);
            reste = reste.subtract(part);
            BigDecimal total = l.total().subtract(part);
            BigDecimal prix = l.quantite().signum() == 0 ? total
                    : total.divide(l.quantite(), 0, RoundingMode.HALF_UP);
            nets.add(new GabaritMateriauxPdf.Ligne(l.designation(), l.unite(), l.quantite(), prix, BigDecimal.ZERO, total));
        }
        return nets;
    }

    public String nomFacture(Long venteId) {
        return "facture_" + venteService.detail(venteId).getNumero() + ".pdf";
    }
}
