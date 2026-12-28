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
 * Bon de livraison du fournisseur.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BonLivraisonFournisseurPdf {

    private final CommandeFournisseurRepository commandes;
    private final SocieteService societeService;
    private final GabaritAchatPdf gabarit;

    /**
     * Bon de livraison de la commande : quantites commandees et recues. Tant que
     * la commande n'est pas receptionnee, la colonne « Qte recue » reste vide pour
     * etre remplie a la main pendant le controle de la marchandise.
     */
    public byte[] bonLivraison(Long id) {
        CommandeFournisseur c = commandes.detail(id).orElseThrow(() -> ResourceNotFoundException.of("Commande fournisseur", id));
        boolean recue = c.getStatut().recue();
        boolean annulee = c.getStatut() == CommandeFournisseur.Statut.ANNULEE;
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        Document document = gabarit.ouvrir(sortie);

        List<String[]> references = new ArrayList<>();
        references.add(new String[]{"Commande N° :", c.getNumero()});
        references.add(new String[]{"Commandee le :", GabaritAchatPdf.DATE.format(c.getDateCommande())});
        if (recue && c.getRecueLe() != null) {
            references.add(new String[]{"Livree le :", GabaritAchatPdf.DATE_HEURE.format(c.getRecueLe().atZone(GabaritAchatPdf.ZONE))});
        } else if (c.getLivraisonPrevue() != null) {
            references.add(new String[]{"Livraison prevue :", GabaritAchatPdf.DATE.format(c.getLivraisonPrevue())});
        }
        if (c.getLieu() != null) {
            references.add(new String[]{"Livre a :", c.getLieu().getNom()});
        }
        String titre = annulee ? "BON DE LIVRAISON - ANNULÉ" : recue ? "BON DE LIVRAISON" : "BON DE LIVRAISON - À CONTRÔLER";
        GabaritAchatPdf.enTete(document, titre, "FOURNISSEUR :", c.getFournisseur(),
                c.getFiche() == null ? List.of() : GabaritAchatPdf.coordonnees(c.getFiche()), references);

        PdfPTable table = new PdfPTable(new float[]{38f, 11f, 11f, 10f, 15f, 15f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        String[] entetes = {"Désignation", "Qté cdée", "Qté reçue", "Unité", "Prix unitaire", "Montant"};
        for (int i = 0; i < entetes.length; i++) {
            table.addCell(GabaritAchatPdf.entete(entetes[i], i == 0 || i == 3 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT));
        }
        BigDecimal total = BigDecimal.ZERO;
        boolean ecart = false;
        boolean pair = false;
        for (LigneCommandeFournisseur l : c.getLignes()) {
            Color fond = pair ? GabaritAchatPdf.FOND_DOUX : null;
            BigDecimal livree = recue ? (l.getQuantiteRecue() == null ? BigDecimal.ZERO : l.getQuantiteRecue()) : null;
            boolean different = livree != null && livree.compareTo(l.getQuantite()) != 0;
            ecart |= different;
            table.addCell(GabaritAchatPdf.ligne(l.getArticle().getNom() + "\n" + l.getArticle().getCode(), Element.ALIGN_LEFT, fond));
            table.addCell(GabaritAchatPdf.ligne(GabaritAchatPdf.quantite(l.getQuantite()), Element.ALIGN_RIGHT, fond));
            table.addCell(livree == null ? GabaritAchatPdf.ligne(" ", Element.ALIGN_RIGHT, fond)
                    : GabaritAchatPdf.cellule(GabaritAchatPdf.quantite(livree), GabaritAchatPdf.police(9, Font.BOLD, different ? GabaritAchatPdf.ROUGE : GabaritAchatPdf.SOMBRE), Element.ALIGN_RIGHT, fond));
            table.addCell(GabaritAchatPdf.ligne(l.getArticle().getUnite() == null ? "" : l.getArticle().getUnite(), Element.ALIGN_LEFT, fond));
            table.addCell(GabaritAchatPdf.ligne(l.getCoutUnitaire() == null ? "" : GabaritAchatPdf.prixUnitaire(l.getCoutUnitaire()), Element.ALIGN_RIGHT, fond));
            BigDecimal valeur = l.valeur(livree != null ? livree : l.getQuantite());
            table.addCell(GabaritAchatPdf.ligne(GabaritAchatPdf.montant(valeur), Element.ALIGN_RIGHT, fond));
            total = total.add(valeur);
            pair = !pair;
        }
        table.setSpacingAfter(10);
        document.add(table);

        PdfPTable bas = new PdfPTable(new float[]{55f, 45f});
        bas.setWidthPercentage(100);
        PdfPCell notes = GabaritAchatPdf.sansBordure(new PdfPCell());
        if (ecart) {
            notes.addElement(new Paragraph("Les quantites en rouge different de la commande.", GabaritAchatPdf.police(8.5f, Font.ITALIC, GabaritAchatPdf.ROUGE)));
        }
        if (!recue && !annulee) {
            notes.addElement(new Paragraph("Comptez la marchandise et notez les quantites reellement recues.",
                    GabaritAchatPdf.police(8.5f, Font.ITALIC, GabaritAchatPdf.GRIS)));
        }
        if (c.getNote() != null) {
            notes.addElement(new Paragraph("Note", GabaritAchatPdf.police(9, Font.BOLD, ChartePdf.titre())));
            notes.addElement(new Paragraph(c.getNote(), GabaritAchatPdf.police(8.5f, Font.NORMAL, GabaritAchatPdf.GRIS)));
        }
        bas.addCell(notes);
        PdfPTable totaux = new PdfPTable(new float[]{55f, 45f});
        totaux.setWidthPercentage(100);
        GabaritAchatPdf.ligneTotal(totaux, recue ? "VALEUR LIVRÉE :" : "VALEUR COMMANDÉE :", GabaritAchatPdf.montant(total) + " F");
        bas.addCell(GabaritAchatPdf.sansBordure(new PdfPCell(totaux)));
        bas.setSpacingAfter(30);
        document.add(bas);

        document.add(GabaritAchatPdf.signatures("Livre par (fournisseur) :",
                "Recu par :\n" + (recue && c.getRecuePar() != null ? c.getRecuePar() : ""), "Visa de la direction :"));
        document.close();
        return societeService.auFormat(sortie.toByteArray());
    }

    public String nomBonLivraison(Long id) {
        return "bon-livraison_" + commandes.findById(id).map(CommandeFournisseur::getNumero).orElse(String.valueOf(id)) + ".pdf";
    }
}
