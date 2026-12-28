package tg.parcauto.api.pointdevente.materiaux;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.ChartePdf;
import tg.parcauto.api.finance.facture.FacturePdfService;
import tg.parcauto.api.parametrage.Societe;
import tg.parcauto.api.parametrage.SocieteService;
import tg.parcauto.api.pointdevente.vente.LigneVente;
import tg.parcauto.api.pointdevente.vente.Vente;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Avoir : ce a quoi le client a renonce et ce qui lui a ete rendu.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AvoirPdf {

    private final ReglageMateriauxService reglages;
    private final SocieteService societeService;
    private final FacturePdfService facturePdf;
    private final LivraisonClientService livraisons;
    private final GabaritMateriauxPdf gabarit;

    /** Ce a quoi le client a renonce, ce qui a ete deduit de sa dette et ce qui lui a ete rendu ; a signer par lui. */
    public byte[] avoir(Long soldeId) {
        reglages.exiger();
        SoldeReste s = livraisons.chargerSolde(soldeId);
        Vente v = s.getVente();
        ClientPdv c = v.getClient();
        Societe societe = societeService.entite();

        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 42, 42, 132, 70);
        PdfWriter writer = PdfWriter.getInstance(document, sortie);
        writer.setPageEvent(facturePdf.decorPage(societe, false));
        document.open();

        boolean annule = s.getStatut() == SoldeReste.Statut.ANNULE;
        List<String[]> references = new ArrayList<>();
        references.add(new String[]{"Avoir N° :", s.getNumero()});
        references.add(new String[]{"Date :", GabaritMateriauxPdf.DATE.format(s.getDateSolde().atZone(GabaritMateriauxPdf.ZONE))});
        references.add(new String[]{"Commande N° :", v.getNumero()});
        references.add(new String[]{"Établi par :", s.getAuteurNom()});
        gabarit.enTete(document, annule ? "AVOIR ANNULÉ" : "AVOIR - SOLDE DU RESTE À LIVRER", c == null
                ? new GabaritMateriauxPdf.Destinataire(v.getClientNom() == null ? "Client comptoir" : v.getClientNom(), null, null, null, null)
                : new GabaritMateriauxPdf.Destinataire(c.getNom(), c.getTelephone(), c.getAdresse(), c.getNif(), c.getCode()),
                "CLIENT :", references);

        PdfPTable table = new PdfPTable(new float[]{55f, 13f, 14f, 18f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        String[] entetes = {"Désignation", "Unité", "Quantité", "Montant"};
        for (int i = 0; i < entetes.length; i++) {
            PdfPCell cellule = GabaritMateriauxPdf.cellule(entetes[i], GabaritMateriauxPdf.police(8.5f, Font.BOLD, ChartePdf.texteAccent()),
                    i < 2 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT, ChartePdf.accent());
            cellule.setPadding(6);
            table.addCell(cellule);
        }
        boolean pair = false;
        for (LigneSoldeReste l : s.getLignes()) {
            LigneVente ligne = l.getLigneVente();
            Color fond = pair ? GabaritMateriauxPdf.FOND_DOUX : null;
            String u = GabaritMateriauxPdf.unite(ligne.getConditionnement(), ligne.getArticle().getUnite());
            table.addCell(GabaritMateriauxPdf.ligneCellule(ligne.getLibelle(), Element.ALIGN_LEFT, fond));
            table.addCell(GabaritMateriauxPdf.ligneCellule(u == null ? "" : u, Element.ALIGN_LEFT, fond));
            table.addCell(GabaritMateriauxPdf.ligneCellule(GabaritMateriauxPdf.quantite(l.getQuantite()), Element.ALIGN_RIGHT, fond));
            table.addCell(GabaritMateriauxPdf.ligneCellule(GabaritMateriauxPdf.montant(l.getTotal()), Element.ALIGN_RIGHT, fond));
            pair = !pair;
        }
        table.setSpacingAfter(14);
        document.add(table);

        PdfPTable bas = new PdfPTable(new float[]{52f, 48f});
        bas.setWidthPercentage(100);
        PdfPCell notes = GabaritMateriauxPdf.sansBordure(new PdfPCell());
        notes.addElement(new Paragraph("Motif", GabaritMateriauxPdf.police(9, Font.BOLD, ChartePdf.titre())));
        notes.addElement(new Paragraph(s.getMotif(), GabaritMateriauxPdf.police(8.5f, Font.NORMAL, GabaritMateriauxPdf.GRIS)));
        if (annule) {
            notes.addElement(new Paragraph("Annulé" + (s.getMotifAnnulation() == null ? "" : " : " + s.getMotifAnnulation()),
                    GabaritMateriauxPdf.police(9, Font.BOLD, GabaritMateriauxPdf.ROUGE)));
        }
        bas.addCell(notes);
        PdfPTable totaux = new PdfPTable(new float[]{55f, 45f});
        totaux.setWidthPercentage(100);
        GabaritMateriauxPdf.ligneTotal(totaux, "VALEUR :", GabaritMateriauxPdf.montant(s.getMontant()) + " F", true);
        if (s.getMontantDeduit().signum() > 0) {
            GabaritMateriauxPdf.ligneTotal(totaux, "Déduit de ce qui est dû :", GabaritMateriauxPdf.montant(s.getMontantDeduit()) + " F", false);
        }
        if (s.getMontantRenduDepot() != null && s.getMontantRenduDepot().signum() > 0) {
            GabaritMateriauxPdf.ligneTotal(totaux, "Rendu sur le compte client :", GabaritMateriauxPdf.montant(s.getMontantRenduDepot()) + " F", false);
        }
        if (s.getMontantRembourse().signum() > 0) {
            GabaritMateriauxPdf.ligneTotal(totaux, "Remboursé (" + s.getModeRemboursement().getLibelle() + ") :",
                    GabaritMateriauxPdf.montant(s.getMontantRembourse()) + " F", false);
        }
        bas.addCell(GabaritMateriauxPdf.sansBordure(new PdfPCell(totaux)));
        bas.setSpacingAfter(30);
        document.add(bas);

        document.add(new Paragraph("Signature du client :", GabaritMateriauxPdf.police(9, Font.BOLD, GabaritMateriauxPdf.SOMBRE)));
        document.close();
        return societeService.auFormat(sortie.toByteArray());
    }

    public String nomAvoir(Long soldeId) {
        return "avoir_" + livraisons.chargerSolde(soldeId).getNumero() + ".pdf";
    }
}
