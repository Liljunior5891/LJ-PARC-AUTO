package tg.parcauto.api.pointdevente.depense;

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
import tg.parcauto.api.pointdevente.fournisseur.Fournisseur;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Mise en page commune aux pieces des achats, en A4 ou A5 selon le parametrage.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GabaritAchatPdf {

    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    static final ZoneId ZONE = ZoneId.of("Africa/Lome");
    static final DateTimeFormatter DATE_HEURE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    static final Color SOMBRE = new Color(34, 39, 46);
    static final Color GRIS = new Color(110, 118, 130);
    static final Color FILET = new Color(222, 226, 232);
    static final Color FOND_DOUX = new Color(244, 247, 251);
    static final Color ROUGE = new Color(198, 40, 40);

    private final SocieteService societeService;
    private final FacturePdfService facturePdf;

    Document ouvrir(ByteArrayOutputStream sortie) {
        Societe societe = societeService.entite();
        Document document = new Document(PageSize.A4, 42, 42, 132, 70);
        PdfWriter writer = PdfWriter.getInstance(document, sortie);
        writer.setPageEvent(facturePdf.decorPage(societe, false));
        document.open();
        return document;
    }

    static List<String> coordonnees(Fournisseur f) {
        List<String> lignes = new ArrayList<>();
        if (f.getTelephone() != null) {
            lignes.add("Téléphone : " + f.getTelephone());
        }
        if (f.getAdresse() != null || f.getVille() != null) {
            lignes.add("Adresse : " + String.join(", ", java.util.stream.Stream.of(f.getAdresse(), f.getVille())
                    .filter(java.util.Objects::nonNull).toList()));
        }
        if (f.getNif() != null) {
            lignes.add("NIF : " + f.getNif());
        }
        if (f.getPersonneContact() != null) {
            lignes.add("Contact : " + f.getPersonneContact());
        }
        return lignes;
    }

    /** Titre, puis le destinataire a gauche et les references a droite. */
    static void enTete(Document document, String titre, String libelle, String nom, List<String> details,
                               List<String[]> references) {
        Paragraph entete = new Paragraph(titre, police(18, Font.BOLD, titre.contains("ANNUL") ? ROUGE : SOMBRE));
        entete.setSpacingAfter(12);
        document.add(entete);

        PdfPTable haut = new PdfPTable(new float[]{56f, 44f});
        haut.setWidthPercentage(100);
        PdfPCell gauche = sansBordure(new PdfPCell());
        gauche.addElement(new Paragraph(libelle, police(9, Font.BOLD, ChartePdf.titre())));
        gauche.addElement(new Paragraph(nom, police(14, Font.BOLD, SOMBRE)));
        for (String d : details) {
            gauche.addElement(new Paragraph(d, police(8.5f, Font.NORMAL, GRIS)));
        }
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

    static PdfPTable signatures(String... cases) {
        PdfPTable t = new PdfPTable(cases.length);
        t.setWidthPercentage(100);
        for (String c : cases) {
            PdfPCell cellule = cellule(c, police(9, Font.BOLD, SOMBRE), Element.ALIGN_LEFT, null);
            cellule.setMinimumHeight(60);
            t.addCell(cellule);
        }
        return t;
    }

    static PdfPCell entete(String texte, int alignement) {
        PdfPCell c = cellule(texte, police(8.5f, Font.BOLD, ChartePdf.texteAccent()), alignement, ChartePdf.accent());
        c.setPadding(6);
        return c;
    }

    static PdfPCell ligne(String texte, int alignement) {
        return ligne(texte, alignement, null);
    }

    static PdfPCell ligne(String texte, int alignement, Color fond) {
        PdfPCell c = cellule(texte, police(9, Font.NORMAL, SOMBRE), alignement, fond);
        c.setPadding(6);
        c.setBorder(Rectangle.BOTTOM);
        c.setBorderColor(FILET);
        return c;
    }

    static void ligneTotal(PdfPTable table, String libelle, String valeur) {
        PdfPCell a = cellule(libelle, police(11, Font.BOLD, SOMBRE), Element.ALIGN_LEFT, FOND_DOUX);
        PdfPCell b = cellule(valeur, police(11, Font.BOLD, SOMBRE), Element.ALIGN_RIGHT, FOND_DOUX);
        a.setPadding(6);
        b.setPadding(6);
        table.addCell(a);
        table.addCell(b);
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

    /** Documents remis au tiers : police agrandie, commune a tous les modules (ChartePdf). */
    static Font police(float taille, int style, Color couleur) {
        return PolicesPdf.police(taille + ChartePdf.AGRANDISSEMENT, style, couleur);
    }

    static String montant(BigDecimal valeur) {
        DecimalFormatSymbols symboles = new DecimalFormatSymbols(Locale.FRENCH);
        symboles.setGroupingSeparator(' ');
        return new DecimalFormat("#,##0", symboles).format(valeur == null ? BigDecimal.ZERO : valeur);
    }

    /** Cout unitaire avec ses centimes : 188 x 1 915 ne ferait pas les 360 000 du total. */
    static String prixUnitaire(BigDecimal valeur) {
        DecimalFormatSymbols symboles = new DecimalFormatSymbols(Locale.FRENCH);
        symboles.setGroupingSeparator(' ');
        return new DecimalFormat("#,##0.##", symboles).format(valeur);
    }

    static String quantite(BigDecimal valeur) {
        DecimalFormatSymbols symboles = new DecimalFormatSymbols(Locale.FRENCH);
        symboles.setGroupingSeparator(' ');
        return new DecimalFormat("#,##0.###", symboles).format(valeur);
    }
}
