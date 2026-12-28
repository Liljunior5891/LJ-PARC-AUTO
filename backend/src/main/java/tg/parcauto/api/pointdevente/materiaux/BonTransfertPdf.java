package tg.parcauto.api.pointdevente.materiaux;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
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

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Bon de transfert qui accompagne la marchandise d'un lieu a l'autre.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BonTransfertPdf {

    private final ReglageMateriauxService reglages;
    private final SocieteService societeService;
    private final FacturePdfService facturePdf;
    private final tg.parcauto.api.pointdevente.lieu.TransfertRepository transferts;
    private final GabaritMateriauxPdf gabarit;

    /** Accompagne la marchandise : quantites chargees au depart, comptage et signatures a l'arrivee. */
    public byte[] bonTransfert(Long transfertId) {
        reglages.exiger();
        tg.parcauto.api.pointdevente.lieu.Transfert t = transferts.findById(transfertId)
                .orElseThrow(() -> tg.parcauto.api.common.ResourceNotFoundException.of("Transfert", transfertId));
        Societe societe = societeService.entite();
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 42, 42, 132, 70);
        PdfWriter writer = PdfWriter.getInstance(document, sortie);
        writer.setPageEvent(facturePdf.decorPage(societe, false));
        document.open();

        List<String[]> references = new ArrayList<>();
        references.add(new String[]{"Transfert N° :", t.getNumero()});
        references.add(new String[]{"Demandé le :", GabaritMateriauxPdf.DATE.format(t.getDemandeLe().atZone(GabaritMateriauxPdf.ZONE))});
        if (t.getExpedieLe() != null) {
            references.add(new String[]{"Expédié le :", GabaritMateriauxPdf.DATE.format(t.getExpedieLe().atZone(GabaritMateriauxPdf.ZONE))});
        }
        if (t.getTransporteur() != null) {
            references.add(new String[]{"Transporteur :", t.getTransporteur()});
        }
        references.add(new String[]{"Départ :", t.getSource() == null ? "À choisir par le gérant" : t.getSource().getNom()});
        gabarit.enTete(document, "BON DE TRANSFERT", new GabaritMateriauxPdf.Destinataire(t.getDestination().getNom(), t.getDestination().getTelephone(),
                t.getDestination().getAdresse(), null, null), "DESTINATION :", references);

        PdfPTable table = new PdfPTable(new float[]{52f, 12f, 12f, 12f, 12f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        String[] entetes = {"Désignation", "Unité", "Demandé", "Expédié", "Reçu"};
        for (int i = 0; i < entetes.length; i++) {
            PdfPCell cellule = GabaritMateriauxPdf.cellule(entetes[i], GabaritMateriauxPdf.police(8.5f, Font.BOLD, ChartePdf.texteAccent()),
                    i < 2 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT, ChartePdf.accent());
            cellule.setPadding(6);
            table.addCell(cellule);
        }
        for (tg.parcauto.api.pointdevente.lieu.LigneTransfert l : t.getLignes()) {
            table.addCell(GabaritMateriauxPdf.ligneCellule(l.getArticle().getNom(), Element.ALIGN_LEFT, null));
            table.addCell(GabaritMateriauxPdf.ligneCellule(l.getArticle().getUnite() == null ? "" : l.getArticle().getUnite(), Element.ALIGN_LEFT, null));
            table.addCell(GabaritMateriauxPdf.ligneCellule(GabaritMateriauxPdf.quantite(l.getQuantite()), Element.ALIGN_RIGHT, null));
            table.addCell(GabaritMateriauxPdf.ligneCellule(l.getQuantiteExpediee() == null ? "" : GabaritMateriauxPdf.quantite(l.getQuantiteExpediee()), Element.ALIGN_RIGHT, null));
            table.addCell(GabaritMateriauxPdf.ligneCellule(l.getQuantiteRecue() == null ? "" : GabaritMateriauxPdf.quantite(l.getQuantiteRecue()), Element.ALIGN_RIGHT, null));
        }
        table.setSpacingAfter(30);
        document.add(table);

        PdfPTable signatures = new PdfPTable(3);
        signatures.setWidthPercentage(100);
        signatures.addCell(GabaritMateriauxPdf.cellule("Expédié par :\n" + (t.getExpediePar() == null ? "" : t.getExpediePar()), GabaritMateriauxPdf.police(9, Font.BOLD, GabaritMateriauxPdf.SOMBRE), Element.ALIGN_LEFT, null));
        signatures.addCell(GabaritMateriauxPdf.cellule("Transporteur :\n" + (t.getTransporteur() == null ? "" : t.getTransporteur()), GabaritMateriauxPdf.police(9, Font.BOLD, GabaritMateriauxPdf.SOMBRE), Element.ALIGN_LEFT, null));
        signatures.addCell(GabaritMateriauxPdf.cellule("Reçu par :\n" + (t.getRecuPar() == null ? "" : t.getRecuPar()), GabaritMateriauxPdf.police(9, Font.BOLD, GabaritMateriauxPdf.SOMBRE), Element.ALIGN_LEFT, null));
        document.add(signatures);
        document.close();
        return societeService.auFormat(sortie.toByteArray());
    }

    public String nomBonTransfert(Long transfertId) {
        return "bon-transfert_" + transferts.findById(transfertId).map(t -> t.getNumero()).orElse(String.valueOf(transfertId)) + ".pdf";
    }
}
