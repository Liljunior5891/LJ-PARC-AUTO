package tg.parcauto.api.pointdevente.materiaux;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.ChartePdf;
import tg.parcauto.api.common.PolicesPdf;
import tg.parcauto.api.finance.facture.FacturePdfService;
import tg.parcauto.api.parametrage.Societe;
import tg.parcauto.api.parametrage.SocieteService;
import tg.parcauto.api.pointdevente.catalogue.Conditionnement;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;

/**
 * Mise en page commune aux documents remis au client : bandeaux et coordonnees de la
 * societe, tableau des lignes, totaux et polices.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GabaritMateriauxPdf {

    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    static final ZoneId ZONE = ZoneId.of("Africa/Lome");
    static final Color SOMBRE = new Color(34, 39, 46);
    static final Color GRIS = new Color(110, 118, 130);
    static final Color FILET = new Color(222, 226, 232);
    static final Color FOND_DOUX = new Color(244, 247, 251);
    static final Color ROUGE = new Color(198, 40, 40);

    private final SocieteService societeService;
    private final FacturePdfService facturePdf;

    /** Ligne imprimee, commune a la facture et au devis. */
    record Ligne(String designation, String unite, BigDecimal quantite, BigDecimal prix, BigDecimal remise,
                         BigDecimal total) {
    }

    /** Destinataire du document. */
    record Destinataire(String nom, String telephone, String adresse, String nif, String code) {
    }

    /** Titre, puis destinataire a gauche et references a droite. */
    void enTete(Document document, String titre, Destinataire destinataire, String libelleDestinataire,
                        List<String[]> references) {
        Paragraph entete = new Paragraph(titre, police(18, Font.BOLD, titre.contains("ANNUL") ? ROUGE : SOMBRE));
        entete.setSpacingAfter(12);
        document.add(entete);

        PdfPTable haut = new PdfPTable(new float[]{56f, 44f});
        haut.setWidthPercentage(100);
        PdfPCell gauche = sansBordure(new PdfPCell());
        gauche.addElement(new Paragraph(libelleDestinataire, police(9, Font.BOLD, ChartePdf.titre())));
        gauche.addElement(new Paragraph(destinataire.nom(), police(14, Font.BOLD, SOMBRE)));
        ajouterSi(gauche, "Code client : ", destinataire.code());
        ajouterSi(gauche, "Téléphone : ", destinataire.telephone());
        ajouterSi(gauche, "Adresse : ", destinataire.adresse());
        ajouterSi(gauche, "NIF : ", destinataire.nif());
        haut.addCell(gauche);
        PdfPTable refs = new PdfPTable(new float[]{45f, 55f});
        refs.setWidthPercentage(100);
        for (String[] r : references) {
            refs.addCell(cellule(r[0], police(9, Font.NORMAL, GRIS), Element.ALIGN_LEFT, null));
            refs.addCell(cellule(r[1], police(9, Font.BOLD, SOMBRE), Element.ALIGN_RIGHT, null));
        }
        PdfPCell droite = sansBordure(new PdfPCell(refs));
        droite.setPaddingTop(4);
        haut.addCell(droite);
        haut.setSpacingAfter(18);
        document.add(haut);
    }

    byte[] produire(Societe societe, ReglageMateriaux reglage, String titre, Destinataire destinataire,
                            String libelleDestinataire, List<String[]> references, List<Ligne> lignes,
                            BigDecimal totalBrut, BigDecimal remise, BigDecimal total, List<String[]> soldes,
                            String mentions, boolean bonPourAccord, boolean avecRemises, String mentionForte) {
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 42, 42, 132, 70);
        PdfWriter writer = PdfWriter.getInstance(document, sortie);
        writer.setPageEvent(facturePdf.decorPage(societe, false));
        document.open();

        enTete(document, titre, destinataire, libelleDestinataire, references);

        // Lignes.
        // Colonne Unite assez large pour « Douzaine », « Barre »... avec la police agrandie.
        PdfPTable table = new PdfPTable(avecRemises ? new float[]{33f, 8f, 15f, 15f, 12f, 17f}
                : new float[]{40f, 9f, 15f, 16f, 20f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        String[] entetes = avecRemises ? new String[]{"Désignation", "Qté", "Unité", "P.U. TTC", "Remise", "Montant"}
                : new String[]{"Désignation", "Qté", "Unité", "P.U. TTC", "Montant"};
        for (int i = 0; i < entetes.length; i++) {
            PdfPCell c = cellule(entetes[i], police(8.5f, Font.BOLD, ChartePdf.texteAccent()),
                    i == 0 || i == 2 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT, ChartePdf.accent());
            c.setPadding(6);
            table.addCell(c);
        }
        boolean pair = false;
        for (Ligne l : lignes) {
            Color fond = pair ? FOND_DOUX : null;
            table.addCell(ligneCellule(l.designation(), Element.ALIGN_LEFT, fond));
            table.addCell(ligneCellule(quantite(l.quantite()), Element.ALIGN_RIGHT, fond));
            table.addCell(ligneCellule(l.unite() == null ? "" : l.unite(), Element.ALIGN_LEFT, fond));
            table.addCell(ligneCellule(montant(l.prix()), Element.ALIGN_RIGHT, fond));
            if (avecRemises) {
                table.addCell(ligneCellule(l.remise().signum() == 0 ? "" : "-" + montant(l.remise()), Element.ALIGN_RIGHT, fond));
            }
            table.addCell(ligneCellule(montant(l.total()), Element.ALIGN_RIGHT, fond));
            pair = !pair;
        }
        table.setSpacingAfter(14);
        document.add(table);

        // Mentions a gauche, totaux a droite.
        PdfPTable bas = new PdfPTable(new float[]{52f, 48f});
        bas.setWidthPercentage(100);
        PdfPCell notes = sansBordure(new PdfPCell());
        if (mentions != null && !mentions.isBlank()) {
            notes.addElement(new Paragraph("Conditions", police(9, Font.BOLD, ChartePdf.titre())));
            notes.addElement(new Paragraph(mentions, police(8.5f, Font.NORMAL, GRIS)));
        }
        if (mentionForte != null && !mentionForte.isBlank()) {
            Paragraph forte = new Paragraph(mentionForte.trim(), police(9.5f, Font.BOLD, SOMBRE));
            forte.setSpacingBefore(8);
            notes.addElement(forte);
        }
        if (bonPourAccord) {
            Paragraph accord = new Paragraph("Bon pour accord (date, nom et signature du client) :",
                    police(8.5f, Font.BOLD, SOMBRE));
            accord.setSpacingBefore(18);
            notes.addElement(accord);
        }
        bas.addCell(notes);

        PdfPTable totaux = new PdfPTable(new float[]{55f, 45f});
        totaux.setWidthPercentage(100);
        // Remises masquees : les lignes portent deja leurs prix nets, seul le total compte.
        if (avecRemises && remise.signum() > 0) {
            ligneTotal(totaux, "Sous-total :", montant(totalBrut) + " F", false);
            ligneTotal(totaux, "Remise :", "-" + montant(remise) + " F", false);
        }
        if (reglage.isTvaActive()) {
            BigDecimal taux = societe.getTauxTva() == null ? BigDecimal.ZERO : societe.getTauxTva();
            BigDecimal ht = total.multiply(BigDecimal.valueOf(100))
                    .divide(BigDecimal.valueOf(100).add(taux), 0, RoundingMode.HALF_UP);
            ligneTotal(totaux, "Total HT :", montant(ht) + " F", false);
            ligneTotal(totaux, "TVA (" + taux.stripTrailingZeros().toPlainString() + " %) :",
                    montant(total.subtract(ht)) + " F", false);
            ligneTotal(totaux, "TOTAL TTC :", montant(total) + " F", true);
        } else {
            ligneTotal(totaux, "TOTAL :", montant(total) + " F", true);
            ligneTotal(totaux, "", "TVA non applicable", false);
        }
        for (String[] s : soldes) {
            ligneTotal(totaux, s[0], s[1], s[0].startsWith("Reste"));
        }
        bas.addCell(sansBordure(new PdfPCell(totaux)));
        document.add(bas);

        document.close();
        return societeService.auFormat(sortie.toByteArray());
    }

    static String unite(Conditionnement conditionnement, String uniteDeBase) {
        return conditionnement != null ? conditionnement.getNom() : uniteDeBase;
    }

    private static void ajouterSi(PdfPCell cellule, String libelle, String valeur) {
        if (valeur != null && !valeur.isBlank()) {
            Paragraph p = new Paragraph();
            p.add(new Phrase(libelle, police(8.5f, Font.NORMAL, GRIS)));
            p.add(new Phrase(valeur, police(8.5f, Font.NORMAL, SOMBRE)));
            cellule.addElement(p);
        }
    }

    static void ligneTotal(PdfPTable table, String libelle, String valeur, boolean fort) {
        // Ligne forte : fond doux (classique), anthracite et texte jaune (Moderne).
        boolean moderne = fort && ChartePdf.moderne();
        Color fond = fort ? (moderne ? ChartePdf.fondTotal() : FOND_DOUX) : null;
        Color encre = moderne ? ChartePdf.texteTotal() : SOMBRE;
        Font police = police(fort ? 11 : 9, fort ? Font.BOLD : Font.NORMAL, fort ? encre : GRIS);
        PdfPCell a = cellule(libelle, police, Element.ALIGN_LEFT, fond);
        PdfPCell b = cellule(valeur, police(fort ? 11 : 9, Font.BOLD, encre), Element.ALIGN_RIGHT, fond);
        a.setPadding(5);
        b.setPadding(5);
        table.addCell(a);
        table.addCell(b);
    }

    static PdfPCell ligneCellule(String texte, int alignement, Color fond) {
        PdfPCell c = cellule(texte, police(8.5f, Font.NORMAL, SOMBRE), alignement, fond);
        c.setPadding(5);
        c.setBorder(Rectangle.BOTTOM);
        c.setBorderColor(FILET);
        return c;
    }

    static PdfPCell cellule(String texte, Font police, int alignement, Color fond) {
        PdfPCell c = new PdfPCell(new Phrase(texte == null ? "" : texte, police));
        c.setHorizontalAlignment(alignement);
        c.setBorder(Rectangle.NO_BORDER);
        c.setPaddingBottom(3);
        if (fond != null) {
            c.setBackgroundColor(fond);
        }
        return c;
    }

    static PdfPCell sansBordure(PdfPCell c) {
        c.setBorder(Rectangle.NO_BORDER);
        return c;
    }

    /** Documents remis au client : police agrandie, commune a tous les modules (ChartePdf). */
    static Font police(float taille, int style, Color couleur) {
        return PolicesPdf.police(taille + ChartePdf.AGRANDISSEMENT, style, couleur);
    }

    static String montant(BigDecimal valeur) {
        DecimalFormatSymbols symboles = new DecimalFormatSymbols(Locale.FRENCH);
        symboles.setGroupingSeparator(' ');
        return new DecimalFormat("#,##0", symboles).format(valeur == null ? BigDecimal.ZERO : valeur);
    }

    static String quantite(BigDecimal valeur) {
        DecimalFormatSymbols symboles = new DecimalFormatSymbols(Locale.FRENCH);
        symboles.setGroupingSeparator(' ');
        return new DecimalFormat("#,##0.###", symboles).format(valeur);
    }

    static String joindre(String... textes) {
        StringBuilder sb = new StringBuilder();
        for (String t : textes) {
            if (t != null && !t.isBlank()) {
                if (!sb.isEmpty()) {
                    sb.append("\n");
                }
                sb.append(t.trim());
            }
        }
        return sb.toString();
    }
}
