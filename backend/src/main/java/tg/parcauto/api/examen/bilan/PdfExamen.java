package tg.parcauto.api.examen.bilan;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import tg.parcauto.api.common.PolicesPdf;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/** Documents PDF de Nova Examen : bulletins de notes et certificats de reussite. */
public final class PdfExamen {

    private static final Color BLEU = new Color(15, 76, 129);
    private static final Color GRIS = new Color(107, 118, 132);
    private static final Color BORDURE = new Color(210, 216, 225);
    private static final Color FOND = new Color(242, 247, 252);
    private static final Color OR = new Color(176, 137, 46);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final ZoneId FUSEAU = ZoneId.of("Africa/Lome");

    private PdfExamen() {
    }

    // ================================================================ bulletins

    /** Un bulletin par page ; seulement celui de l'eleve donne s'il n'est pas nul. */
    public static byte[] bulletins(BulletinService.Bulletin b, Long seulEleve) {
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 40, 40, 36, 36);
        PdfWriter.getInstance(doc, sortie);
        doc.open();
        Map<Long, BulletinService.StatMatiere> stats = new java.util.HashMap<>();
        b.stats().forEach(s -> stats.put(s.matiereId(), s));
        long classes = b.eleves().stream().filter(l -> l.moyenne() != null).count();
        boolean premiere = true;
        for (BulletinService.LigneBulletin l : b.eleves()) {
            if (seulEleve != null && !seulEleve.equals(l.eleveId())) {
                continue;
            }
            if (!premiere) {
                doc.newPage();
            }
            premiere = false;
            entete(doc, b);
            PdfPTable identite = new PdfPTable(new float[]{1, 1});
            identite.setWidthPercentage(100);
            identite.addCell(cadre("Eleve", l.nom()));
            identite.addCell(cadre("Matricule", l.matricule()));
            identite.addCell(cadre("Classe", b.classe()));
            identite.addCell(cadre("Effectif classe", String.valueOf(b.eleves().size())));
            identite.setSpacingAfter(12);
            doc.add(identite);

            PdfPTable t = new PdfPTable(new float[]{3.2f, 0.8f, 1.1f, 1.2f, 1.1f, 1.1f, 1.1f, 1.8f});
            t.setWidthPercentage(100);
            t.setHeaderRows(1);
            for (String e : new String[]{"Matiere", "Coef.", "Moyenne", "Points", "Moy. classe", "Min", "Max", "Appreciation"}) {
                PdfPCell c = new PdfPCell(new Phrase(e, PolicesPdf.police(8, Font.BOLD, Color.WHITE)));
                c.setBackgroundColor(BLEU);
                c.setPadding(5);
                c.setBorderWidth(0);
                c.setHorizontalAlignment(e.equals("Matiere") || e.equals("Appreciation") ? Element.ALIGN_LEFT : Element.ALIGN_CENTER);
                t.addCell(c);
            }
            BigDecimal totalPoints = BigDecimal.ZERO;
            BigDecimal totalCoef = BigDecimal.ZERO;
            for (int i = 0; i < b.matieres().size(); i++) {
                BulletinService.MatiereBulletin m = b.matieres().get(i);
                BulletinService.NoteMatiere n = l.notes().get(i);
                BulletinService.StatMatiere s = stats.get(m.matiereId());
                BigDecimal points = n.moyenne() == null ? null : n.moyenne().multiply(m.coefficient()).setScale(2, RoundingMode.HALF_UP);
                if (points != null) {
                    totalPoints = totalPoints.add(points);
                    totalCoef = totalCoef.add(m.coefficient());
                }
                ligne(t, i % 2 == 1, m.nom(), nombre(m.coefficient()), n.moyenne() == null ? "Abs." : nombre(n.moyenne()),
                        points == null ? "—" : nombre(points), s == null ? "—" : nombre(s.moyenne()),
                        s == null ? "—" : nombre(s.min()), s == null ? "—" : nombre(s.max()),
                        BulletinService.appreciation(n.moyenne()));
            }
            if (b.matieres().isEmpty()) {
                PdfPCell vide = new PdfPCell(new Phrase("Aucune note publiee sur cette periode",
                        PolicesPdf.police(9, Font.ITALIC, GRIS)));
                vide.setColspan(8);
                vide.setPadding(10);
                vide.setHorizontalAlignment(Element.ALIGN_CENTER);
                t.addCell(vide);
            }
            ligneTotal(t, "Total", nombre(totalCoef), "", nombre(totalPoints));
            doc.add(t);

            PdfPTable bilan = new PdfPTable(new float[]{1, 1, 1, 1});
            bilan.setWidthPercentage(100);
            bilan.setSpacingBefore(14);
            bilan.addCell(indicateur("Moyenne generale", l.moyenne() == null ? "—" : nombre(l.moyenne()) + " / 20", true));
            bilan.addCell(indicateur("Rang", l.rang() == null ? "—" : rang(l.rang()) + " sur " + classes, false));
            bilan.addCell(indicateur("Moyenne de la classe", b.moyenneClasse() == null ? "—" : nombre(b.moyenneClasse()), false));
            bilan.addCell(indicateur("Mention", l.moyenne() == null ? "—" : BulletinService.appreciation(l.moyenne()), false));
            doc.add(bilan);

            Paragraph extremes = new Paragraph("Plus forte moyenne : " + nombre(b.moyenneMax()) + "   •   Plus faible moyenne : "
                    + nombre(b.moyenneMin()) + "   •   Examens pris en compte : " + b.examens(),
                    PolicesPdf.police(8, Font.NORMAL, GRIS));
            extremes.setSpacingBefore(8);
            doc.add(extremes);

            PdfPTable signatures = new PdfPTable(new float[]{1, 1});
            signatures.setWidthPercentage(100);
            signatures.setSpacingBefore(30);
            signatures.addCell(signature("Le titulaire de classe"));
            signatures.addCell(signature("Le chef d'etablissement"));
            doc.add(signatures);

            Paragraph pied = new Paragraph("Edite le " + LocalDate.now(FUSEAU).format(DATE)
                    + " avec Nova Examen. Moyennes calculees sur les notes publiees, ramenees sur 20 et ponderees par les coefficients.",
                    PolicesPdf.police(7, Font.ITALIC, GRIS));
            pied.setSpacingBefore(24);
            doc.add(pied);
        }
        if (premiere) {
            entete(doc, b);
            doc.add(new Paragraph("Aucun eleve dans cette classe.", PolicesPdf.police(10, Font.ITALIC, GRIS)));
        }
        doc.close();
        return sortie.toByteArray();
    }

    private static void entete(Document doc, BulletinService.Bulletin b) {
        etablissement(doc, b.etablissement(), b.adresseEtablissement(), b.logo());
        Paragraph titre = new Paragraph("Bulletin de notes — " + b.periode(), PolicesPdf.police(17, Font.BOLD, Color.BLACK));
        titre.setSpacingBefore(10);
        doc.add(titre);
        Paragraph sous = new Paragraph("Annee scolaire " + b.annee(), PolicesPdf.police(9, Font.NORMAL, GRIS));
        sous.setSpacingAfter(12);
        doc.add(sous);
    }

    /** Nom, adresse et logo de l'etablissement en tete d'un document. */
    private static void etablissement(Document doc, String etablissement, String adresse, byte[] octetsLogo) {
        Paragraph nom = new Paragraph(etablissement, PolicesPdf.police(13, Font.BOLD, BLEU));
        if (adresse != null && !adresse.isBlank()) {
            nom.add(new Phrase("\n" + adresse, PolicesPdf.police(8, Font.NORMAL, GRIS)));
        }
        Image logo = null;
        if (octetsLogo != null) {
            try {
                logo = Image.getInstance(octetsLogo);
                logo.scaleToFit(56, 56);
            } catch (Exception e) {
                logo = null; // logo illisible : le bulletin sort sans
            }
        }
        if (logo == null) {
            doc.add(nom);
        } else {
            PdfPTable t = new PdfPTable(new float[]{1, 6});
            t.setWidthPercentage(100);
            PdfPCell image = new PdfPCell(logo, false);
            image.setBorder(Rectangle.NO_BORDER);
            PdfPCell texte = new PdfPCell(nom);
            texte.setBorder(Rectangle.NO_BORDER);
            texte.setVerticalAlignment(Element.ALIGN_MIDDLE);
            t.addCell(image);
            t.addCell(texte);
            doc.add(t);
        }
    }

    // ================================================================ copie corrigee

    public record DonneesCopie(String etablissement, String adresse, byte[] logo, String eleve, String matricule,
                               String classe, tg.parcauto.api.examen.passation.ResultatCopieService.Resultat r) {
    }

    /** Copie corrigee de l'eleve : questions, sa reponse, ses points, le corrige si le prof l'a permis. */
    public static byte[] copie(DonneesCopie d) {
        var r = d.r();
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 40, 40, 36, 36);
        PdfWriter.getInstance(doc, sortie);
        doc.open();
        etablissement(doc, d.etablissement(), d.adresse(), d.logo());
        Paragraph titre = new Paragraph(r.titre(), PolicesPdf.police(17, Font.BOLD, Color.BLACK));
        titre.setSpacingBefore(10);
        doc.add(titre);
        Paragraph sous = new Paragraph(r.matiere() + " · copie corrigee", PolicesPdf.police(9, Font.NORMAL, GRIS));
        sous.setSpacingAfter(12);
        doc.add(sous);

        PdfPTable identite = new PdfPTable(new float[]{1.6f, 1, 1, 1});
        identite.setWidthPercentage(100);
        identite.addCell(cadre("Eleve", d.eleve()));
        identite.addCell(cadre("Matricule", d.matricule()));
        identite.addCell(cadre("Classe", d.classe()));
        identite.addCell(indicateur("Note", r.note() == null ? "—" : nombre(r.note()) + " / " + nombre(r.noteSur()), true));
        identite.setSpacingAfter(14);
        doc.add(identite);

        for (var q : r.questions()) {
            PdfPTable bloc = new PdfPTable(new float[]{5, 1});
            bloc.setWidthPercentage(100);
            bloc.setKeepTogether(true);
            bloc.setSpacingAfter(8);
            PdfPCell enonce = new PdfPCell(new Phrase("Question " + q.numero() + " — " + q.enonce(),
                    PolicesPdf.police(9.5f, Font.BOLD, Color.BLACK)));
            enonce.setPadding(6);
            enonce.setBorderColor(BORDURE);
            enonce.setBackgroundColor(FOND);
            PdfPCell points = new PdfPCell(new Phrase(nombre(q.points()) + " / " + nombre(q.pointsMax()),
                    PolicesPdf.police(9.5f, Font.BOLD, BLEU)));
            points.setPadding(6);
            points.setBorderColor(BORDURE);
            points.setBackgroundColor(FOND);
            points.setHorizontalAlignment(Element.ALIGN_CENTER);
            bloc.addCell(enonce);
            bloc.addCell(points);
            Phrase corps = new Phrase();
            rubrique(corps, "Votre reponse", q.votreReponse() == null || q.votreReponse().isBlank() ? "(sans reponse)" : q.votreReponse(), false);
            rubrique(corps, "Reponse attendue", q.bonneReponse(), true);
            rubrique(corps, "Commentaire du correcteur", q.commentaire(), true);
            rubrique(corps, "Explication", q.explication(), true);
            if (q.images() != null && !q.images().isEmpty()) {
                PdfPCell vignettes = new PdfPCell(imagesDesChoix(q.images()));
                vignettes.setColspan(2);
                vignettes.setPadding(6);
                vignettes.setBorderColor(BORDURE);
                bloc.addCell(vignettes);
            }
            PdfPCell detail = new PdfPCell(corps);
            detail.setColspan(2);
            detail.setPadding(6);
            detail.setBorderColor(BORDURE);
            bloc.addCell(detail);
            doc.add(bloc);
        }
        doc.close();
        return sortie.toByteArray();
    }

    /** Vignettes des choix en images, legendees A, B... comme dans « Votre reponse ». */
    private static PdfPTable imagesDesChoix(java.util.List<String> images) {
        PdfPTable t = new PdfPTable(Math.max(4, images.size()));
        t.setWidthPercentage(100);
        for (int i = 0; i < images.size(); i++) {
            Phrase p = new Phrase();
            String src = images.get(i);
            if (src != null) {
                try {
                    Image img = Image.getInstance(java.util.Base64.getDecoder().decode(src.substring(src.indexOf(',') + 1)));
                    img.scaleToFit(80, 60);
                    p.add(new com.lowagie.text.Chunk(img, 0, 0, true));
                } catch (Exception e) {
                    // Image illisible : la lettre suffit.
                }
            }
            p.add(new Phrase("\n" + (char) ('A' + i), PolicesPdf.police(8, Font.BOLD, GRIS)));
            PdfPCell c = new PdfPCell(p);
            c.setBorder(Rectangle.NO_BORDER);
            c.setHorizontalAlignment(Element.ALIGN_CENTER);
            t.addCell(c);
        }
        t.completeRow();
        return t;
    }

    private static void rubrique(Phrase p, String libelle, String texte, boolean aLaLigne) {
        if (texte == null || texte.isBlank()) {
            return;
        }
        p.add(new Phrase((aLaLigne ? "\n" : "") + libelle + " : ", PolicesPdf.police(8.5f, Font.BOLD, GRIS)));
        p.add(new Phrase(texte, PolicesPdf.police(9, Font.NORMAL, Color.BLACK)));
    }

    private static PdfPCell cadre(String libelle, String valeur) {
        Phrase p = new Phrase();
        p.add(new Phrase(libelle + "\n", PolicesPdf.police(7, Font.NORMAL, GRIS)));
        p.add(new Phrase(valeur == null ? "—" : valeur, PolicesPdf.police(10, Font.BOLD, Color.BLACK)));
        PdfPCell c = new PdfPCell(p);
        c.setPadding(6);
        c.setBorderColor(BORDURE);
        c.setBackgroundColor(FOND);
        return c;
    }

    private static void ligne(PdfPTable t, boolean alterne, String... valeurs) {
        for (int i = 0; i < valeurs.length; i++) {
            PdfPCell c = new PdfPCell(new Phrase(valeurs[i], PolicesPdf.police(8.5f, i == 2 ? Font.BOLD : Font.NORMAL, Color.BLACK)));
            c.setPadding(5);
            c.setBorderWidth(0);
            c.setBorderWidthBottom(0.5f);
            c.setBorderColor(BORDURE);
            c.setHorizontalAlignment(i == 0 || i == 7 ? Element.ALIGN_LEFT : Element.ALIGN_CENTER);
            if (alterne) {
                c.setBackgroundColor(new Color(250, 251, 252));
            }
            t.addCell(c);
        }
    }

    private static void ligneTotal(PdfPTable t, String... valeurs) {
        for (int i = 0; i < 8; i++) {
            String v = i < valeurs.length ? valeurs[i] : "";
            PdfPCell c = new PdfPCell(new Phrase(v, PolicesPdf.police(8.5f, Font.BOLD, Color.BLACK)));
            c.setPadding(5);
            c.setBorderWidth(0);
            c.setBorderWidthTop(1);
            c.setBorderColor(BLEU);
            c.setHorizontalAlignment(i == 0 ? Element.ALIGN_LEFT : Element.ALIGN_CENTER);
            t.addCell(c);
        }
    }

    private static PdfPCell indicateur(String libelle, String valeur, boolean fort) {
        Phrase p = new Phrase();
        p.add(new Phrase(libelle + "\n", PolicesPdf.police(7.5f, Font.NORMAL, fort ? Color.WHITE : GRIS)));
        p.add(new Phrase(valeur, PolicesPdf.police(12, Font.BOLD, fort ? Color.WHITE : BLEU)));
        PdfPCell c = new PdfPCell(p);
        c.setPadding(8);
        c.setBorderColor(fort ? BLEU : BORDURE);
        c.setBackgroundColor(fort ? BLEU : FOND);
        return c;
    }

    private static PdfPCell signature(String qui) {
        PdfPCell c = new PdfPCell(new Phrase(qui + "\n\n\n", PolicesPdf.police(8.5f, Font.NORMAL, GRIS)));
        c.setBorder(Rectangle.NO_BORDER);
        c.setHorizontalAlignment(Element.ALIGN_CENTER);
        return c;
    }

    // ================================================================ certificats

    public record DonneesCertificat(String organisation, String etablissement, String intitule, String candidat,
                                    String matricule, String examen, String matiere, BigDecimal note, BigDecimal noteSur,
                                    String mention, java.time.Instant delivreLe, String code, String lienVerification) {
    }

    public static byte[] certificat(DonneesCertificat d) {
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4.rotate(), 60, 60, 50, 40);
        PdfWriter w = PdfWriter.getInstance(doc, sortie);
        doc.open();
        // Double cadre.
        PdfContentByte fond = w.getDirectContentUnder();
        Rectangle page = doc.getPageSize();
        fond.setColorStroke(BLEU);
        fond.setLineWidth(3);
        fond.rectangle(24, 24, page.getWidth() - 48, page.getHeight() - 48);
        fond.stroke();
        fond.setColorStroke(OR);
        fond.setLineWidth(1);
        fond.rectangle(32, 32, page.getWidth() - 64, page.getHeight() - 64);
        fond.stroke();

        centre(doc, d.etablissement(), PolicesPdf.police(14, Font.BOLD, BLEU), 0);
        if (d.organisation() != null && !d.organisation().equalsIgnoreCase(d.etablissement())) {
            centre(doc, d.organisation(), PolicesPdf.police(9, Font.NORMAL, GRIS), 2);
        }
        centre(doc, d.intitule().toUpperCase(), PolicesPdf.police(30, Font.BOLD, OR), 26);
        centre(doc, "Ce certificat est decerne a", PolicesPdf.police(12, Font.NORMAL, GRIS), 22);
        centre(doc, d.candidat(), PolicesPdf.police(26, Font.BOLD, Color.BLACK), 8);
        centre(doc, "Matricule " + d.matricule(), PolicesPdf.police(9, Font.NORMAL, GRIS), 2);
        centre(doc, "pour avoir reussi l'epreuve « " + d.examen() + " » (" + d.matiere() + ")",
                PolicesPdf.police(13, Font.NORMAL, Color.BLACK), 18);
        String resultat = "avec la note de " + nombre(d.note()) + " / " + nombre(d.noteSur())
                + (d.mention() == null || d.mention().isBlank() ? "" : " — mention " + d.mention());
        centre(doc, resultat, PolicesPdf.police(13, Font.BOLD, BLEU), 6);

        PdfPTable bas = new PdfPTable(new float[]{2.2f, 1f, 2.2f});
        bas.setWidthPercentage(100);
        bas.setSpacingBefore(34);
        PdfPCell date = new PdfPCell(new Phrase("Delivre le " + d.delivreLe().atZone(FUSEAU).toLocalDate().format(DATE)
                + "\n\nLe chef d'etablissement", PolicesPdf.police(10, Font.NORMAL, Color.BLACK)));
        date.setBorder(Rectangle.NO_BORDER);
        date.setVerticalAlignment(Element.ALIGN_BOTTOM);
        bas.addCell(date);
        PdfPCell qr = new PdfPCell(qr(d.lienVerification()), true);
        qr.setBorder(Rectangle.NO_BORDER);
        qr.setFixedHeight(95);
        qr.setHorizontalAlignment(Element.ALIGN_CENTER);
        bas.addCell(qr);
        PdfPCell verif = new PdfPCell(new Phrase("Verifiez l'authenticite en scannant le code\nou sur " + d.lienVerification()
                + "\n\nCode : " + d.code(), PolicesPdf.police(8.5f, Font.NORMAL, GRIS)));
        verif.setBorder(Rectangle.NO_BORDER);
        verif.setHorizontalAlignment(Element.ALIGN_RIGHT);
        verif.setVerticalAlignment(Element.ALIGN_BOTTOM);
        bas.addCell(verif);
        doc.add(bas);
        doc.close();
        return sortie.toByteArray();
    }

    private static void centre(Document doc, String texte, Font police, float avant) {
        Paragraph p = new Paragraph(texte, police);
        p.setAlignment(Element.ALIGN_CENTER);
        p.setSpacingBefore(avant);
        doc.add(p);
    }

    /** QR code en image, dessine depuis la matrice de ZXing. */
    static Image qr(String contenu) {
        try {
            BitMatrix m = new QRCodeWriter().encode(contenu, BarcodeFormat.QR_CODE, 0, 0,
                    Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M, EncodeHintType.MARGIN, 1));
            int echelle = 8;
            BufferedImage img = new BufferedImage(m.getWidth() * echelle, m.getHeight() * echelle, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < img.getHeight(); y++) {
                for (int x = 0; x < img.getWidth(); x++) {
                    img.setRGB(x, y, m.get(x / echelle, y / echelle) ? 0x000000 : 0xFFFFFF);
                }
            }
            return Image.getInstance(img, null);
        } catch (WriterException | java.io.IOException e) {
            throw new IllegalStateException("QR impossible", e);
        }
    }

    // ================================================================ outils

    static String nombre(BigDecimal v) {
        if (v == null) {
            return "—";
        }
        return v.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().replace('.', ',');
    }

    private static String rang(int r) {
        return r == 1 ? "1er" : r + "e";
    }
}
