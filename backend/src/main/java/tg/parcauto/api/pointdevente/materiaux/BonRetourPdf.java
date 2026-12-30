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
 * Bon de retour pour echange : ce que le client a rapporte et l'avoir qui en resulte.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BonRetourPdf {

    private final ReglageMateriauxService reglages;
    private final SocieteService societeService;
    private final FacturePdfService facturePdf;
    private final RetourClientRepository retours;
    private final GabaritMateriauxPdf gabarit;

    /** Bon de retour pour echange : ce que le client a rapporte, son etat et l'avoir qui en resulte. */
    public byte[] retour(Long retourId) {
        reglages.exiger();
        RetourClient r = retours.findById(retourId)
                .orElseThrow(() -> tg.parcauto.api.common.ResourceNotFoundException.of("Retour", retourId));
        Vente v = r.getVente();
        ClientPdv c = r.getClient();
        Societe societe = societeService.entite();

        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 42, 42, 132, 70);
        PdfWriter writer = PdfWriter.getInstance(document, sortie);
        writer.setPageEvent(facturePdf.decorPage(societe, false));
        document.open();

        String titre = switch (r.getStatut()) {
            case EN_ATTENTE -> "BON DE RETOUR (EN ATTENTE DE VALIDATION)";
            case VALIDE -> "BON DE RETOUR - ÉCHANGE";
            case REFUSE -> "BON DE RETOUR REFUSÉ";
            case ANNULE -> "BON DE RETOUR ANNULÉ";
        };
        List<String[]> references = new ArrayList<>();
        references.add(new String[]{"Retour N° :", r.getNumero()});
        references.add(new String[]{"Date :", GabaritMateriauxPdf.DATE.format(r.getDateRetour().atZone(GabaritMateriauxPdf.ZONE))});
        references.add(new String[]{"Vente N° :", v.getNumero()});
        references.add(new String[]{"Vente du :", GabaritMateriauxPdf.DATE.format(v.getDateVente().atZone(GabaritMateriauxPdf.ZONE))});
        references.add(new String[]{"Saisi par :", r.getAuteurNom()});
        if (r.getTraitePar() != null && r.getStatut() == RetourClient.Statut.VALIDE) {
            references.add(new String[]{"Validé par :", r.getTraitePar()});
        }
        gabarit.enTete(document, titre, new GabaritMateriauxPdf.Destinataire(c.getNom(), c.getTelephone(), c.getAdresse(), c.getNif(), c.getCode()),
                "CLIENT :", references);

        PdfPTable table = new PdfPTable(new float[]{46f, 12f, 12f, 12f, 18f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        String[] entetes = {"Désignation", "Unité", "Quantité", "État", "Valeur"};
        for (int i = 0; i < entetes.length; i++) {
            PdfPCell cellule = GabaritMateriauxPdf.cellule(entetes[i], GabaritMateriauxPdf.police(8.5f, Font.BOLD, ChartePdf.texteAccent()),
                    i < 2 || i == 3 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT, ChartePdf.accent());
            cellule.setPadding(6);
            table.addCell(cellule);
        }
        boolean pair = false;
        for (LigneRetourClient l : r.getLignes()) {
            LigneVente ligne = l.getLigneVente();
            Color fond = pair ? GabaritMateriauxPdf.FOND_DOUX : null;
            String u = GabaritMateriauxPdf.unite(ligne.getConditionnement(), ligne.getArticle().getUnite());
            table.addCell(GabaritMateriauxPdf.ligneCellule(ligne.getLibelle(), Element.ALIGN_LEFT, fond));
            table.addCell(GabaritMateriauxPdf.ligneCellule(u == null ? "" : u, Element.ALIGN_LEFT, fond));
            table.addCell(GabaritMateriauxPdf.ligneCellule(GabaritMateriauxPdf.quantite(l.getQuantite()), Element.ALIGN_RIGHT, fond));
            table.addCell(GabaritMateriauxPdf.ligneCellule(l.isNonLivre() ? "Non livré"
                    : l.getEtat() == LigneRetourClient.Etat.BON ? "Bon état" : "Abîmé", Element.ALIGN_LEFT, fond));
            table.addCell(GabaritMateriauxPdf.ligneCellule(GabaritMateriauxPdf.montant(l.getTotal()), Element.ALIGN_RIGHT, fond));
            pair = !pair;
        }
        table.setSpacingAfter(14);
        document.add(table);

        PdfPTable bas = new PdfPTable(new float[]{52f, 48f});
        bas.setWidthPercentage(100);
        PdfPCell notes = GabaritMateriauxPdf.sansBordure(new PdfPCell());
        notes.addElement(new Paragraph("Motif", GabaritMateriauxPdf.police(9, Font.BOLD, ChartePdf.titre())));
        notes.addElement(new Paragraph(r.getMotif(), GabaritMateriauxPdf.police(8.5f, Font.NORMAL, GabaritMateriauxPdf.GRIS)));
        if (r.getStatut() == RetourClient.Statut.REFUSE && r.getMotifRefus() != null) {
            notes.addElement(new Paragraph("Refusé : " + r.getMotifRefus(), GabaritMateriauxPdf.police(9, Font.BOLD, GabaritMateriauxPdf.ROUGE)));
        }
        if (r.getStatut() == RetourClient.Statut.VALIDE && r.getMontantAvoir().signum() > 0) {
            Paragraph usage = new Paragraph("L'avoir est sur le compte du client : il paie l'échange à la caisse"
                    + " (moyen « Compte client »).", GabaritMateriauxPdf.police(8.5f, Font.NORMAL, GabaritMateriauxPdf.GRIS));
            usage.setSpacingBefore(6);
            notes.addElement(usage);
        }
        bas.addCell(notes);
        PdfPTable totaux = new PdfPTable(new float[]{55f, 45f});
        totaux.setWidthPercentage(100);
        GabaritMateriauxPdf.ligneTotal(totaux, "VALEUR :", GabaritMateriauxPdf.montant(r.getMontant()) + " F", true);
        if (r.getStatut() == RetourClient.Statut.VALIDE) {
            if (r.getMontantDeduit().signum() > 0) {
                GabaritMateriauxPdf.ligneTotal(totaux, "Déduit de ce qui est dû :", GabaritMateriauxPdf.montant(r.getMontantDeduit()) + " F", false);
            }
            GabaritMateriauxPdf.ligneTotal(totaux, "Avoir sur le compte client :", GabaritMateriauxPdf.montant(r.getMontantAvoir()) + " F", false);
        }
        bas.addCell(GabaritMateriauxPdf.sansBordure(new PdfPCell(totaux)));
        bas.setSpacingAfter(30);
        document.add(bas);

        PdfPTable signatures = new PdfPTable(2);
        signatures.setWidthPercentage(100);
        signatures.addCell(GabaritMateriauxPdf.cellule("Le client :\n(nom et signature)", GabaritMateriauxPdf.police(9, Font.BOLD, GabaritMateriauxPdf.SOMBRE), Element.ALIGN_LEFT, null));
        signatures.addCell(GabaritMateriauxPdf.cellule("Pour l'entreprise :\n(nom et signature)", GabaritMateriauxPdf.police(9, Font.BOLD, GabaritMateriauxPdf.SOMBRE), Element.ALIGN_LEFT, null));
        document.add(signatures);
        document.close();
        return societeService.auFormat(sortie.toByteArray());
    }
}
