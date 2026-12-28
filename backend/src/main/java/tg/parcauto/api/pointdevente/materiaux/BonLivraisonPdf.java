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
 * Bon de livraison : ce qui a ete remis et ce qu'il reste a livrer, sans aucun prix.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BonLivraisonPdf {

    private final ReglageMateriauxService reglages;
    private final SocieteService societeService;
    private final FacturePdfService facturePdf;
    private final LivraisonClientService livraisons;
    private final GabaritMateriauxPdf gabarit;

    /** Ce qui a ete remis ce jour-la et ce qu'il reste a livrer, sans aucun prix, a signer par le client. */
    public byte[] bonLivraison(Long bonId) {
        reglages.exiger();
        BonLivraison bon = livraisons.charger(bonId);
        Vente v = bon.getVente();
        ClientPdv c = v.getClient();
        Societe societe = societeService.entite();

        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 42, 42, 132, 70);
        PdfWriter writer = PdfWriter.getInstance(document, sortie);
        writer.setPageEvent(facturePdf.decorPage(societe, false));
        document.open();

        boolean annule = bon.getStatut() == BonLivraison.Statut.ANNULE;
        List<String[]> references = new ArrayList<>();
        references.add(new String[]{"Bon N° :", bon.getNumero()});
        references.add(new String[]{"Date :", GabaritMateriauxPdf.DATE.format(bon.getDateBon().atZone(GabaritMateriauxPdf.ZONE))});
        references.add(new String[]{"Commande N° :", v.getNumero()});
        references.add(new String[]{"Date de commande :", GabaritMateriauxPdf.DATE.format(v.getDateVente().atZone(GabaritMateriauxPdf.ZONE))});
        references.add(new String[]{"Remis par :", bon.getRemisPar()});
        gabarit.enTete(document, annule ? "BON DE LIVRAISON ANNULÉ" : "BON DE LIVRAISON", c == null
                ? new GabaritMateriauxPdf.Destinataire(v.getClientNom() == null ? "Client comptoir" : v.getClientNom(), null, null, null, null)
                : new GabaritMateriauxPdf.Destinataire(c.getNom(), c.getTelephone(), c.getAdresse(), c.getNif(), c.getCode()),
                "LIVRÉ À :", references);

        PdfPTable table = new PdfPTable(new float[]{46f, 12f, 14f, 14f, 14f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        String[] entetes = {"Désignation", "Unité", "Commandé", "Livré ce jour", "Reste à livrer"};
        for (int i = 0; i < entetes.length; i++) {
            PdfPCell cellule = GabaritMateriauxPdf.cellule(entetes[i], GabaritMateriauxPdf.police(8.5f, Font.BOLD, ChartePdf.texteAccent()),
                    i < 2 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT, ChartePdf.accent());
            cellule.setPadding(6);
            table.addCell(cellule);
        }
        boolean pair = false;
        boolean resteAuClient = false;
        for (LigneBonLivraison l : bon.getLignes()) {
            LigneVente ligne = l.getLigneVente();
            Color fond = pair ? GabaritMateriauxPdf.FOND_DOUX : null;
            String u = GabaritMateriauxPdf.unite(ligne.getConditionnement(), ligne.getArticle().getUnite());
            table.addCell(GabaritMateriauxPdf.ligneCellule(ligne.getLibelle(), Element.ALIGN_LEFT, fond));
            table.addCell(GabaritMateriauxPdf.ligneCellule(u == null ? "" : u, Element.ALIGN_LEFT, fond));
            table.addCell(GabaritMateriauxPdf.ligneCellule(GabaritMateriauxPdf.quantite(ligne.getQuantite()), Element.ALIGN_RIGHT, fond));
            table.addCell(GabaritMateriauxPdf.ligneCellule(GabaritMateriauxPdf.quantite(l.getQuantite()), Element.ALIGN_RIGHT, fond));
            table.addCell(GabaritMateriauxPdf.ligneCellule(GabaritMateriauxPdf.quantite(l.getResteApres()), Element.ALIGN_RIGHT, fond));
            resteAuClient = resteAuClient || l.getResteApres().signum() > 0;
            pair = !pair;
        }
        table.setSpacingAfter(12);
        document.add(table);

        if (annule) {
            document.add(new Paragraph("Annulé" + (bon.getMotifAnnulation() == null ? "" : " : " + bon.getMotifAnnulation()),
                    GabaritMateriauxPdf.police(9, Font.BOLD, GabaritMateriauxPdf.ROUGE)));
        }
        if (bon.getNote() != null) {
            document.add(new Paragraph(bon.getNote(), GabaritMateriauxPdf.police(9, Font.NORMAL, GabaritMateriauxPdf.GRIS)));
        }
        Paragraph bilan = new Paragraph(resteAuClient
                ? "Le reste de la commande sera remis ultérieurement." : "Les articles de ce bon sont entièrement livrés.",
                GabaritMateriauxPdf.police(9, Font.NORMAL, GabaritMateriauxPdf.GRIS));
        bilan.setSpacingAfter(26);
        document.add(bilan);

        PdfPTable signatures = new PdfPTable(2);
        signatures.setWidthPercentage(100);
        signatures.addCell(GabaritMateriauxPdf.cellule("Remis par : " + bon.getRemisPar(), GabaritMateriauxPdf.police(9, Font.BOLD, GabaritMateriauxPdf.SOMBRE), Element.ALIGN_LEFT, null));
        signatures.addCell(GabaritMateriauxPdf.cellule("Reçu par : " + (bon.getRecuPar() == null ? "" : bon.getRecuPar())
                + "\n(nom et signature)", GabaritMateriauxPdf.police(9, Font.BOLD, GabaritMateriauxPdf.SOMBRE), Element.ALIGN_LEFT, null));
        document.add(signatures);

        document.close();
        return societeService.auFormat(sortie.toByteArray());
    }

    public String nomBonLivraison(Long bonId) {
        return "bon-livraison_" + livraisons.charger(bonId).getNumero() + ".pdf";
    }
}
