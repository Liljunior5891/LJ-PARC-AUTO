package tg.parcauto.api.pointdevente.materiaux;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Rectangle;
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
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Bon de retrait que le porteur presente au magasin, avec son code QR et son code-barres.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BonRetraitPdf {

    private final ReglageMateriauxService reglages;
    private final SocieteService societeService;
    private final FacturePdfService facturePdf;
    private final tg.parcauto.api.pointdevente.lieu.BonRetraitRepository retraits;
    private final BonLivraisonRepository bonsLivraison;
    private final GabaritMateriauxPdf gabarit;

    /** Papier que le porteur presente au lieu indique. Il ne porte aucun prix ; le code QR contient son numero. */
    public byte[] bonRetrait(Long bonId) {
        reglages.exiger();
        tg.parcauto.api.pointdevente.lieu.BonRetrait bon = retraits.findById(bonId)
                .orElseThrow(() -> tg.parcauto.api.common.ResourceNotFoundException.of("Bon de retrait", bonId));
        Vente v = bon.getVente();
        ClientPdv c = v.getClient();
        Societe societe = societeService.entite();
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 42, 42, 132, 70);
        PdfWriter writer = PdfWriter.getInstance(document, sortie);
        writer.setPageEvent(facturePdf.decorPage(societe, false));
        document.open();

        List<String[]> references = new ArrayList<>();
        references.add(new String[]{"Bon N° :", bon.getNumero()});
        references.add(new String[]{"Émis le :", GabaritMateriauxPdf.DATE.format(bon.getDateEmission().atZone(GabaritMateriauxPdf.ZONE))});
        references.add(new String[]{"Commande N° :", v.getNumero()});
        references.add(new String[]{"À retirer à :", bon.getLieu().getNom()});
        boolean servi = bon.getStatut() == tg.parcauto.api.pointdevente.lieu.BonRetrait.Statut.SERVI;
        boolean annule = bon.getStatut() == tg.parcauto.api.pointdevente.lieu.BonRetrait.Statut.ANNULE;
        references.add(new String[]{"État :", servi ? "Entièrement servi" : annule ? "Annulé ou remplacé" : "À servir"});
        gabarit.enTete(document, servi ? "BON DE RETRAIT SERVI" : annule ? "BON DE RETRAIT ANNULÉ" : "BON DE RETRAIT", c == null
                ? new GabaritMateriauxPdf.Destinataire(v.getClientNom() == null ? "Client comptoir" : v.getClientNom(), null, null, null, null)
                : new GabaritMateriauxPdf.Destinataire(c.getNom(), c.getTelephone(), null, null, c.getCode()),
                "CLIENT :", references);

        PdfPTable table = new PdfPTable(new float[]{46f, 12f, 14f, 14f, 14f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        String[] entetes = {"Désignation", "Unité", "Acheté", "Déjà servi", "À retirer"};
        for (int i = 0; i < entetes.length; i++) {
            PdfPCell cellule = GabaritMateriauxPdf.cellule(entetes[i], GabaritMateriauxPdf.police(8.5f, Font.BOLD, ChartePdf.texteAccent()),
                    i < 2 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT, ChartePdf.accent());
            cellule.setPadding(6);
            table.addCell(cellule);
        }
        List<LigneVente> lignesDuBon = bon.lignes();
        boolean pair = false;
        for (LigneVente ligne : lignesDuBon) {
            Color fond = pair ? GabaritMateriauxPdf.FOND_DOUX : null;
            String u = GabaritMateriauxPdf.unite(ligne.getConditionnement(), ligne.getArticle().getUnite());
            table.addCell(GabaritMateriauxPdf.ligneCellule(ligne.getLibelle(), Element.ALIGN_LEFT, fond));
            table.addCell(GabaritMateriauxPdf.ligneCellule(u == null ? "" : u, Element.ALIGN_LEFT, fond));
            table.addCell(GabaritMateriauxPdf.ligneCellule(GabaritMateriauxPdf.quantite(ligne.getQuantite()), Element.ALIGN_RIGHT, fond));
            table.addCell(GabaritMateriauxPdf.ligneCellule(GabaritMateriauxPdf.quantite(ligne.getQuantite().subtract(ligne.resteALivrer())), Element.ALIGN_RIGHT, fond));
            table.addCell(GabaritMateriauxPdf.ligneCellule(GabaritMateriauxPdf.quantite(ligne.resteALivrer()), Element.ALIGN_RIGHT, fond));
            pair = !pair;
        }
        table.setSpacingAfter(16);
        document.add(table);
        historiqueDesRemises(document, bon, lignesDuBon);

        StringBuilder adresse = new StringBuilder(bon.getLieu().getNom());
        if (bon.getLieu().getAdresse() != null) {
            adresse.append(" - ").append(bon.getLieu().getAdresse());
        }
        if (bon.getLieu().getTelephone() != null) {
            adresse.append(" - ").append(bon.getLieu().getTelephone());
        }
        Paragraph lieu = new Paragraph("Présentez ce bon à : " + adresse, GabaritMateriauxPdf.police(10, Font.BOLD, GabaritMateriauxPdf.SOMBRE));
        lieu.setAlignment(Element.ALIGN_CENTER);
        document.add(lieu);
        Paragraph note = new Paragraph(servi
                ? "Toute la marchandise de ce bon a été remise : il ne donne plus droit à aucun retrait."
                : annule
                ? "Ce bon a été annulé ou remplacé par un bon d'un autre lieu : il ne donne plus droit à aucun retrait."
                : "La personne qui présente ce bon est servie. Il reste valable jusqu'au retrait complet de la marchandise ; "
                + "gardez-le si vous la retirez en plusieurs fois.",
                GabaritMateriauxPdf.police(9, servi || annule ? Font.BOLD : Font.NORMAL, servi || annule ? GabaritMateriauxPdf.ROUGE : GabaritMateriauxPdf.GRIS));
        note.setAlignment(Element.ALIGN_CENTER);
        note.setSpacingAfter(14);
        document.add(note);
        codesDuBon(document, bon.getNumero());
        document.close();
        return societeService.auFormat(sortie.toByteArray());
    }

    /**
     * Deux lectures possibles, en bas du bon : le code QR a gauche (telephone), le
     * code-barres a droite (douchette). Le numero n'est pas repete dessous : il figure
     * deja dans l'en-tete du bon.
     */
    private static void codesDuBon(Document document, String numero) throws com.lowagie.text.DocumentException {
        PdfPTable codes = new PdfPTable(new float[]{50f, 50f});
        codes.setWidthPercentage(100);
        codes.setKeepTogether(true);
        com.lowagie.text.Image qr = imageQr(numero);
        qr.scaleAbsolute(78, 78);
        PdfPCell celluleQr = new PdfPCell(qr, false);
        celluleQr.setBorder(Rectangle.NO_BORDER);
        celluleQr.setHorizontalAlignment(Element.ALIGN_LEFT);
        celluleQr.setVerticalAlignment(Element.ALIGN_BOTTOM);
        codes.addCell(celluleQr);
        com.lowagie.text.Image barres = imageCodeBarres(numero);
        barres.scaleAbsolute(190, 46);
        PdfPCell celluleBarres = new PdfPCell(barres, false);
        celluleBarres.setBorder(Rectangle.NO_BORDER);
        celluleBarres.setHorizontalAlignment(Element.ALIGN_RIGHT);
        celluleBarres.setVerticalAlignment(Element.ALIGN_BOTTOM);
        codes.addCell(celluleBarres);
        document.add(codes);
    }

    /** Remises deja faites sur ce bon : date, bon de livraison, qui a remis, qui a recu et quoi. */
    private void historiqueDesRemises(Document document, tg.parcauto.api.pointdevente.lieu.BonRetrait bon,
                                      List<LigneVente> lignesDuBon) {
        List<Long> ids = lignesDuBon.stream().map(LigneVente::getId).toList();
        List<BonLivraison> remises = new ArrayList<>(bonsLivraison.findByVenteIdOrderByDateBonDescIdDesc(bon.getVente().getId()).stream()
                .filter(b -> b.getStatut() == BonLivraison.Statut.VALIDE)
                .filter(b -> b.getLieu() == null || b.getLieu().getId().equals(bon.getLieu().getId()))
                .filter(b -> b.getLignes().stream().anyMatch(l -> ids.contains(l.getLigneVente().getId())))
                .toList());
        if (remises.isEmpty()) {
            return;
        }
        java.util.Collections.reverse(remises);
        Paragraph titre = new Paragraph("Remises déjà faites", GabaritMateriauxPdf.police(10.5f, Font.BOLD, GabaritMateriauxPdf.SOMBRE));
        titre.setSpacingAfter(6);
        document.add(titre);
        PdfPTable table = new PdfPTable(new float[]{18f, 18f, 40f, 24f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        for (String e : new String[]{"Date", "Bon de livraison", "Articles remis", "Remis par / reçu par"}) {
            PdfPCell cellule = GabaritMateriauxPdf.cellule(e, GabaritMateriauxPdf.police(8.5f, Font.BOLD, ChartePdf.texteAccent()), Element.ALIGN_LEFT, ChartePdf.accent());
            cellule.setPadding(6);
            table.addCell(cellule);
        }
        DateTimeFormatter heure = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
        boolean pair = false;
        for (BonLivraison remise : remises) {
            Color fond = pair ? GabaritMateriauxPdf.FOND_DOUX : null;
            StringBuilder articles = new StringBuilder();
            for (LigneBonLivraison l : remise.getLignes()) {
                if (ids.contains(l.getLigneVente().getId())) {
                    if (!articles.isEmpty()) {
                        articles.append('\n');
                    }
                    String u = GabaritMateriauxPdf.unite(l.getLigneVente().getConditionnement(), l.getLigneVente().getArticle().getUnite());
                    articles.append(GabaritMateriauxPdf.quantite(l.getQuantite())).append(u == null ? "" : " " + u)
                            .append(" · ").append(l.getLigneVente().getLibelle());
                }
            }
            String personnes = (remise.getRemisPar() == null ? "—" : remise.getRemisPar())
                    + (remise.getRecuPar() == null || remise.getRecuPar().isBlank() ? "" : "\n→ " + remise.getRecuPar());
            table.addCell(GabaritMateriauxPdf.ligneCellule(heure.format(remise.getDateBon().atZone(GabaritMateriauxPdf.ZONE)), Element.ALIGN_LEFT, fond));
            table.addCell(GabaritMateriauxPdf.ligneCellule(remise.getNumero(), Element.ALIGN_LEFT, fond));
            table.addCell(GabaritMateriauxPdf.ligneCellule(articles.toString(), Element.ALIGN_LEFT, fond));
            table.addCell(GabaritMateriauxPdf.ligneCellule(personnes, Element.ALIGN_LEFT, fond));
            pair = !pair;
        }
        table.setSpacingAfter(16);
        document.add(table);
    }

    public String nomBonRetrait(Long bonId) {
        return "bon-retrait_" + retraits.findById(bonId).map(b -> b.getNumero()).orElse(String.valueOf(bonId)) + ".pdf";
    }

    private static com.lowagie.text.Image imageQr(String contenu) {
        try {
            return image(new com.google.zxing.qrcode.QRCodeWriter().encode(contenu,
                    com.google.zxing.BarcodeFormat.QR_CODE, 330, 330,
                    java.util.Map.of(com.google.zxing.EncodeHintType.MARGIN, 1)));
        } catch (com.google.zxing.WriterException | java.io.IOException e) {
            throw new IllegalStateException("Code QR impossible a produire", e);
        }
    }

    /** Code 128 : il encode lettres, tiret et chiffres, et toutes les douchettes le lisent. */
    private static com.lowagie.text.Image imageCodeBarres(String contenu) {
        try {
            return image(new com.google.zxing.oned.Code128Writer().encode(contenu,
                    com.google.zxing.BarcodeFormat.CODE_128, 840, 210, java.util.Map.of(com.google.zxing.EncodeHintType.MARGIN, 20)));
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Code-barres impossible a produire", e);
        }
    }

    private static com.lowagie.text.Image image(com.google.zxing.common.BitMatrix matrice)
            throws com.lowagie.text.BadElementException, java.io.IOException {
        {
            java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(matrice.getWidth(), matrice.getHeight(),
                    java.awt.image.BufferedImage.TYPE_BYTE_BINARY);
            for (int y = 0; y < matrice.getHeight(); y++) {
                for (int x = 0; x < matrice.getWidth(); x++) {
                    image.setRGB(x, y, matrice.get(x, y) ? 0x000000 : 0xFFFFFF);
                }
            }
            return com.lowagie.text.Image.getInstance(image, null);
        }
    }
}
