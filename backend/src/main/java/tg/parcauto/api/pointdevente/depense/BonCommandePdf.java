package tg.parcauto.api.pointdevente.depense;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.ChartePdf;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.parametrage.SocieteService;
import tg.parcauto.api.pointdevente.approvisionnement.CommandeFournisseur;
import tg.parcauto.api.pointdevente.approvisionnement.CommandeFournisseurRepository;
import tg.parcauto.api.pointdevente.approvisionnement.LigneCommandeFournisseur;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Bon de commande remis au fournisseur.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BonCommandePdf {

    private final CommandeFournisseurRepository commandes;
    private final SocieteService societeService;
    private final GabaritAchatPdf gabarit;

    public byte[] bonCommande(Long id) {
        CommandeFournisseur c = commandes.detail(id).orElseThrow(() -> ResourceNotFoundException.of("Commande fournisseur", id));
        boolean annulee = c.getStatut() == CommandeFournisseur.Statut.ANNULEE;
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        Document document = gabarit.ouvrir(sortie);

        List<String[]> references = new ArrayList<>();
        references.add(new String[]{"Commande N° :", c.getNumero()});
        references.add(new String[]{"Date :", GabaritAchatPdf.DATE.format(c.getDateCommande())});
        if (c.getLivraisonPrevue() != null) {
            references.add(new String[]{"Livraison prevue :", GabaritAchatPdf.DATE.format(c.getLivraisonPrevue())});
        }
        references.add(new String[]{"Statut :", switch (c.getStatut()) {
            case EN_COURS -> "A livrer";
            case PARTIELLE -> "Partiellement recue";
            case RECUE -> c.getSoldeeLe() != null ? "Soldee (livraison incomplete)" : "Receptionnee";
            case ANNULEE -> "Annulee";
        }});
        GabaritAchatPdf.enTete(document, annulee ? "BON DE COMMANDE - ANNULÉ" : "BON DE COMMANDE", "FOURNISSEUR :", c.getFournisseur(),
                c.getFiche() == null ? List.of() : GabaritAchatPdf.coordonnees(c.getFiche()), references);

        PdfPTable table = new PdfPTable(new float[]{46f, 12f, 12f, 15f, 15f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        String[] entetes = {"Désignation", "Qté", "Unité", "Prix unitaire", "Montant"};
        for (int i = 0; i < entetes.length; i++) {
            table.addCell(GabaritAchatPdf.entete(entetes[i], i == 0 || i == 2 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT));
        }
        BigDecimal totalCommande = BigDecimal.ZERO;
        boolean pair = false;
        for (LigneCommandeFournisseur l : c.getLignes()) {
            Color fond = pair ? GabaritAchatPdf.FOND_DOUX : null;
            table.addCell(GabaritAchatPdf.ligne(l.getArticle().getNom() + "\n" + l.getArticle().getCode(), Element.ALIGN_LEFT, fond));
            table.addCell(GabaritAchatPdf.ligne(GabaritAchatPdf.quantite(l.getQuantite()), Element.ALIGN_RIGHT, fond));
            table.addCell(GabaritAchatPdf.ligne(l.getArticle().getUnite() == null ? "" : l.getArticle().getUnite(), Element.ALIGN_LEFT, fond));
            table.addCell(GabaritAchatPdf.ligne(l.getCoutUnitaire() == null ? "" : GabaritAchatPdf.prixUnitaire(l.getCoutUnitaire()), Element.ALIGN_RIGHT, fond));
            table.addCell(GabaritAchatPdf.ligne(GabaritAchatPdf.montant(l.total()), Element.ALIGN_RIGHT, fond));
            totalCommande = totalCommande.add(l.total());
            pair = !pair;
        }
        table.setSpacingAfter(10);
        document.add(table);

        PdfPTable bas = new PdfPTable(new float[]{55f, 45f});
        bas.setWidthPercentage(100);
        PdfPCell notes = GabaritAchatPdf.sansBordure(new PdfPCell());
        if (c.getNote() != null) {
            notes.addElement(new Paragraph("Note", GabaritAchatPdf.police(9, Font.BOLD, ChartePdf.titre())));
            notes.addElement(new Paragraph(c.getNote(), GabaritAchatPdf.police(8.5f, Font.NORMAL, GabaritAchatPdf.GRIS)));
        }
        bas.addCell(notes);
        PdfPTable totaux = new PdfPTable(new float[]{55f, 45f});
        totaux.setWidthPercentage(100);
        GabaritAchatPdf.ligneTotal(totaux, "TOTAL :", GabaritAchatPdf.montant(totalCommande) + " F");
        bas.addCell(GabaritAchatPdf.sansBordure(new PdfPCell(totaux)));
        bas.setSpacingAfter(30);
        document.add(bas);

        document.add(GabaritAchatPdf.signatures("Etabli par :\n" + (c.getCreePar() == null ? "" : c.getCreePar()),
                "Bon pour accord du fournisseur :", "Visa de la direction :"));
        document.close();
        return societeService.auFormat(sortie.toByteArray());
    }

    public String nomBonCommande(Long id) {
        return "bon-commande_" + commandes.findById(id).map(CommandeFournisseur::getNumero).orElse(String.valueOf(id)) + ".pdf";
    }
}
