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
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.common.ChartePdf;
import tg.parcauto.api.common.PolicesPdf;
import tg.parcauto.api.finance.facture.FacturePdfService;
import tg.parcauto.api.parametrage.Societe;
import tg.parcauto.api.parametrage.SocieteService;
import tg.parcauto.api.pointdevente.catalogue.Conditionnement;
import tg.parcauto.api.pointdevente.vente.LigneVente;
import tg.parcauto.api.pointdevente.vente.Vente;
import tg.parcauto.api.pointdevente.vente.VenteService;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Facture A4 d'une vente et devis (pro forma) de la quincaillerie, sous le
 * meme decor que les factures du parc : bandeaux, logo et coordonnees de la
 * societe.
 * <p>
 * Les prix de la caisse sont TTC. Quand la TVA est active dans les reglages,
 * le document en detaille la part au taux de la societe ; sinon il porte la
 * mention « TVA non applicable ».
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DocumentMateriauxPdf {

    private static final Color SOMBRE = new Color(34, 39, 46);
    private static final Color GRIS = new Color(110, 118, 130);
    private static final Color FILET = new Color(222, 226, 232);
    private static final Color FOND_DOUX = new Color(244, 247, 251);
    private static final Color ROUGE = new Color(198, 40, 40);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final ZoneId ZONE = ZoneId.of("Africa/Lome");

    private final VenteService venteService;
    private final DevisService devisService;
    private final ReglageMateriauxService reglages;
    private final SocieteService societeService;
    private final FacturePdfService facturePdf;
    private final LivraisonClientService livraisons;
    private final tg.parcauto.api.pointdevente.lieu.BonRetraitRepository retraits;
    private final tg.parcauto.api.pointdevente.lieu.TransfertRepository transferts;
    private final BonLivraisonRepository bonsLivraison;
    private final RetourClientRepository retours;

    /** Ligne imprimee, commune a la facture et au devis. */
    private record Ligne(String designation, String unite, BigDecimal quantite, BigDecimal prix, BigDecimal remise,
                         BigDecimal total) {
    }

    /** Destinataire du document. */
    private record Destinataire(String nom, String telephone, String adresse, String nif, String code) {
    }

    // -------------------------------------------------------------- facture

    public byte[] facture(Long venteId) {
        ReglageMateriaux reglage = reglages.exiger();
        if (!reglage.isFactureA4()) {
            throw new BusinessException("La facture A4 est desactivee dans les reglages");
        }
        Vente v = venteService.detail(venteId);
        Societe societe = societeService.entite();
        List<Ligne> lignes = new ArrayList<>();
        for (LigneVente l : v.getLignes()) {
            // Une ligne entierement soldee n'est plus vendue : l'avoir en garde la trace.
            if (l.getQuantite().signum() > 0) {
                lignes.add(new Ligne(l.getLibelle(), unite(l.getConditionnement(), l.getArticle().getUnite()),
                        l.getQuantite(), l.getPrixUnitaire(), l.getRemise(), l.getTotal()));
            }
        }
        if (v.isRemisesMasquees()) {
            lignes = prixNets(lignes, v.getRemise());
        }
        ClientPdv c = v.getClient();
        Destinataire destinataire = c == null
                ? new Destinataire(v.getClientNom() == null ? "Client comptoir" : v.getClientNom(), null, null, null, null)
                : new Destinataire(c.getNom(), c.getTelephone(), c.getAdresse(), c.getNif(), c.getCode());

        List<String[]> references = new ArrayList<>();
        references.add(new String[]{"Facture N° :", v.getNumero()});
        references.add(new String[]{"Date :", DATE.format(v.getDateVente().atZone(ZONE))});
        if (v.getEcheance() != null && v.getResteDu().signum() > 0) {
            references.add(new String[]{"Échéance :", DATE.format(v.getEcheance())});
        }
        references.add(new String[]{"Vendeur :", v.getCaissierNom()});
        references.add(new String[]{"Paiement :", v.getModePaiement().getLibelle()});

        List<String[]> soldes = new ArrayList<>();
        BigDecimal paye = v.getTotal().subtract(v.getResteDu());
        if (v.getStatut() == Vente.Statut.VALIDEE && v.getResteDu().signum() > 0) {
            soldes.add(new String[]{"Déjà payé :", montant(paye) + " F"});
            soldes.add(new String[]{"Reste à payer :", montant(v.getResteDu()) + " F"});
        }

        // Ce qui n'est pas encore remis reste du au client : la facture le rappelle.
        StringBuilder aLivrer = new StringBuilder();
        if (v.getStatut() == Vente.Statut.VALIDEE) {
            for (LigneVente l : v.getLignes()) {
                if (l.resteALivrer().signum() > 0) {
                    String u = unite(l.getConditionnement(), l.getArticle().getUnite());
                    aLivrer.append(aLivrer.isEmpty() ? "Reste à livrer à ce jour : " : ", ")
                            .append(quantite(l.resteALivrer())).append(u == null ? "" : " " + u)
                            .append(" - ").append(l.getLibelle());
                }
            }
        }
        StringBuilder avoirs = new StringBuilder();
        for (SoldeReste s : livraisons.soldesValides(venteId)) {
            avoirs.append(avoirs.isEmpty() ? "" : "\n").append("Avoir ").append(s.getNumero()).append(" du ")
                    .append(DATE.format(s.getDateSolde().atZone(ZONE))).append(" : ").append(montant(s.getMontant()))
                    .append(" F retirés de cette facture");
        }
        return produire(societe, reglage, v.getStatut() == Vente.Statut.ANNULEE ? "FACTURE ANNULÉE" : "FACTURE",
                destinataire, "FACTURÉ À :", references, lignes, v.getTotalBrut(), v.getRemise(), v.getTotal(),
                soldes, joindre(aLivrer.toString(), avoirs.toString(), societe.getMentionsFacture()), false,
                !v.isRemisesMasquees(), reglage.getMentionNonRetour());
    }

    /**
     * Remises masquees (choix du caissier) : chaque ligne porte son prix net, la
     * remise globale etant repartie au prorata ; la somme des lignes reste le total.
     */
    private static List<Ligne> prixNets(List<Ligne> lignes, BigDecimal remiseGlobale) {
        BigDecimal brut = lignes.stream().map(Ligne::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal remise = remiseGlobale == null ? BigDecimal.ZERO : remiseGlobale;
        BigDecimal reste = remise;
        List<Ligne> nets = new ArrayList<>();
        for (int i = 0; i < lignes.size(); i++) {
            Ligne l = lignes.get(i);
            BigDecimal part = i == lignes.size() - 1 || brut.signum() == 0 ? reste
                    : remise.multiply(l.total()).divide(brut, 0, RoundingMode.HALF_UP);
            reste = reste.subtract(part);
            BigDecimal total = l.total().subtract(part);
            BigDecimal prix = l.quantite().signum() == 0 ? total
                    : total.divide(l.quantite(), 0, RoundingMode.HALF_UP);
            nets.add(new Ligne(l.designation(), l.unite(), l.quantite(), prix, BigDecimal.ZERO, total));
        }
        return nets;
    }

    public String nomFacture(Long venteId) {
        return "facture_" + venteService.detail(venteId).getNumero() + ".pdf";
    }

    // ---------------------------------------------------------------- devis

    public byte[] devis(Long devisId) {
        ReglageMateriaux reglage = reglages.exiger();
        Devis d = devisService.entite(devisId);
        Societe societe = societeService.entite();
        List<Ligne> lignes = new ArrayList<>();
        for (LigneDevis l : d.getLignes()) {
            lignes.add(new Ligne(l.getLibelle(), unite(l.getConditionnement(), l.getArticle().getUnite()),
                    l.getQuantite(), l.getPrixUnitaire(), l.getRemise(), l.getTotal()));
        }
        ClientPdv c = d.getClient();
        Destinataire destinataire = c == null
                ? new Destinataire(d.getClientNom(), null, null, null, null)
                : new Destinataire(c.getNom(), c.getTelephone(), c.getAdresse(), c.getNif(), c.getCode());
        List<String[]> references = new ArrayList<>();
        references.add(new String[]{"Devis N° :", d.getNumero()});
        references.add(new String[]{"Date :", DATE.format(d.getDateDevis())});
        references.add(new String[]{"Valable jusqu'au :", DATE.format(d.getValableJusqu())});
        references.add(new String[]{"Établi par :", d.getVendeurNom()});

        String titre = switch (d.getStatut()) {
            case ANNULE -> "DEVIS ANNULÉ";
            default -> "DEVIS / PRO FORMA";
        };
        String mentions = joindre(d.getNote(), reglage.getMentionsDevis());
        return produire(societe, reglage, titre, destinataire, "ÉTABLI POUR :", references, lignes,
                d.getTotalBrut(), d.getRemise(), d.getTotal(), List.of(), mentions, true, true, null);
    }

    public String nomDevis(Long devisId) {
        return "devis_" + devisService.entite(devisId).getNumero() + ".pdf";
    }

    // ------------------------------------------------------ bon de livraison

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
        references.add(new String[]{"Date :", DATE.format(bon.getDateBon().atZone(ZONE))});
        references.add(new String[]{"Commande N° :", v.getNumero()});
        references.add(new String[]{"Date de commande :", DATE.format(v.getDateVente().atZone(ZONE))});
        references.add(new String[]{"Remis par :", bon.getRemisPar()});
        enTete(document, annule ? "BON DE LIVRAISON ANNULÉ" : "BON DE LIVRAISON", c == null
                ? new Destinataire(v.getClientNom() == null ? "Client comptoir" : v.getClientNom(), null, null, null, null)
                : new Destinataire(c.getNom(), c.getTelephone(), c.getAdresse(), c.getNif(), c.getCode()),
                "LIVRÉ À :", references);

        PdfPTable table = new PdfPTable(new float[]{46f, 12f, 14f, 14f, 14f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        String[] entetes = {"Désignation", "Unité", "Commandé", "Livré ce jour", "Reste à livrer"};
        for (int i = 0; i < entetes.length; i++) {
            PdfPCell cellule = cellule(entetes[i], police(8.5f, Font.BOLD, ChartePdf.texteAccent()),
                    i < 2 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT, ChartePdf.accent());
            cellule.setPadding(6);
            table.addCell(cellule);
        }
        boolean pair = false;
        boolean resteAuClient = false;
        for (LigneBonLivraison l : bon.getLignes()) {
            LigneVente ligne = l.getLigneVente();
            Color fond = pair ? FOND_DOUX : null;
            String u = unite(ligne.getConditionnement(), ligne.getArticle().getUnite());
            table.addCell(ligneCellule(ligne.getLibelle(), Element.ALIGN_LEFT, fond));
            table.addCell(ligneCellule(u == null ? "" : u, Element.ALIGN_LEFT, fond));
            table.addCell(ligneCellule(quantite(ligne.getQuantite()), Element.ALIGN_RIGHT, fond));
            table.addCell(ligneCellule(quantite(l.getQuantite()), Element.ALIGN_RIGHT, fond));
            table.addCell(ligneCellule(quantite(l.getResteApres()), Element.ALIGN_RIGHT, fond));
            resteAuClient = resteAuClient || l.getResteApres().signum() > 0;
            pair = !pair;
        }
        table.setSpacingAfter(12);
        document.add(table);

        if (annule) {
            document.add(new Paragraph("Annulé" + (bon.getMotifAnnulation() == null ? "" : " : " + bon.getMotifAnnulation()),
                    police(9, Font.BOLD, ROUGE)));
        }
        if (bon.getNote() != null) {
            document.add(new Paragraph(bon.getNote(), police(9, Font.NORMAL, GRIS)));
        }
        Paragraph bilan = new Paragraph(resteAuClient
                ? "Le reste de la commande sera remis ultérieurement." : "Les articles de ce bon sont entièrement livrés.",
                police(9, Font.NORMAL, GRIS));
        bilan.setSpacingAfter(26);
        document.add(bilan);

        PdfPTable signatures = new PdfPTable(2);
        signatures.setWidthPercentage(100);
        signatures.addCell(cellule("Remis par : " + bon.getRemisPar(), police(9, Font.BOLD, SOMBRE), Element.ALIGN_LEFT, null));
        signatures.addCell(cellule("Reçu par : " + (bon.getRecuPar() == null ? "" : bon.getRecuPar())
                + "\n(nom et signature)", police(9, Font.BOLD, SOMBRE), Element.ALIGN_LEFT, null));
        document.add(signatures);

        document.close();
        return societeService.auFormat(sortie.toByteArray());
    }

    public String nomBonLivraison(Long bonId) {
        return "bon-livraison_" + livraisons.charger(bonId).getNumero() + ".pdf";
    }

    // ------------------------------------------------------------ bon de retrait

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
        references.add(new String[]{"Émis le :", DATE.format(bon.getDateEmission().atZone(ZONE))});
        references.add(new String[]{"Commande N° :", v.getNumero()});
        references.add(new String[]{"À retirer à :", bon.getLieu().getNom()});
        boolean servi = bon.getStatut() == tg.parcauto.api.pointdevente.lieu.BonRetrait.Statut.SERVI;
        boolean annule = bon.getStatut() == tg.parcauto.api.pointdevente.lieu.BonRetrait.Statut.ANNULE;
        references.add(new String[]{"État :", servi ? "Entièrement servi" : annule ? "Annulé ou remplacé" : "À servir"});
        enTete(document, servi ? "BON DE RETRAIT SERVI" : annule ? "BON DE RETRAIT ANNULÉ" : "BON DE RETRAIT", c == null
                ? new Destinataire(v.getClientNom() == null ? "Client comptoir" : v.getClientNom(), null, null, null, null)
                : new Destinataire(c.getNom(), c.getTelephone(), null, null, c.getCode()),
                "CLIENT :", references);

        PdfPTable table = new PdfPTable(new float[]{46f, 12f, 14f, 14f, 14f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        String[] entetes = {"Désignation", "Unité", "Acheté", "Déjà servi", "À retirer"};
        for (int i = 0; i < entetes.length; i++) {
            PdfPCell cellule = cellule(entetes[i], police(8.5f, Font.BOLD, ChartePdf.texteAccent()),
                    i < 2 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT, ChartePdf.accent());
            cellule.setPadding(6);
            table.addCell(cellule);
        }
        List<LigneVente> lignesDuBon = bon.lignes();
        boolean pair = false;
        for (LigneVente ligne : lignesDuBon) {
            Color fond = pair ? FOND_DOUX : null;
            String u = unite(ligne.getConditionnement(), ligne.getArticle().getUnite());
            table.addCell(ligneCellule(ligne.getLibelle(), Element.ALIGN_LEFT, fond));
            table.addCell(ligneCellule(u == null ? "" : u, Element.ALIGN_LEFT, fond));
            table.addCell(ligneCellule(quantite(ligne.getQuantite()), Element.ALIGN_RIGHT, fond));
            table.addCell(ligneCellule(quantite(ligne.getQuantite().subtract(ligne.resteALivrer())), Element.ALIGN_RIGHT, fond));
            table.addCell(ligneCellule(quantite(ligne.resteALivrer()), Element.ALIGN_RIGHT, fond));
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
        Paragraph lieu = new Paragraph("Présentez ce bon à : " + adresse, police(10, Font.BOLD, SOMBRE));
        lieu.setAlignment(Element.ALIGN_CENTER);
        document.add(lieu);
        Paragraph note = new Paragraph(servi
                ? "Toute la marchandise de ce bon a été remise : il ne donne plus droit à aucun retrait."
                : annule
                ? "Ce bon a été annulé ou remplacé par un bon d'un autre lieu : il ne donne plus droit à aucun retrait."
                : "La personne qui présente ce bon est servie. Il reste valable jusqu'au retrait complet de la marchandise ; "
                + "gardez-le si vous la retirez en plusieurs fois.",
                police(9, servi || annule ? Font.BOLD : Font.NORMAL, servi || annule ? ROUGE : GRIS));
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
        Paragraph titre = new Paragraph("Remises déjà faites", police(10.5f, Font.BOLD, SOMBRE));
        titre.setSpacingAfter(6);
        document.add(titre);
        PdfPTable table = new PdfPTable(new float[]{18f, 18f, 40f, 24f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        for (String e : new String[]{"Date", "Bon de livraison", "Articles remis", "Remis par / reçu par"}) {
            PdfPCell cellule = cellule(e, police(8.5f, Font.BOLD, ChartePdf.texteAccent()), Element.ALIGN_LEFT, ChartePdf.accent());
            cellule.setPadding(6);
            table.addCell(cellule);
        }
        DateTimeFormatter heure = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
        boolean pair = false;
        for (BonLivraison remise : remises) {
            Color fond = pair ? FOND_DOUX : null;
            StringBuilder articles = new StringBuilder();
            for (LigneBonLivraison l : remise.getLignes()) {
                if (ids.contains(l.getLigneVente().getId())) {
                    if (!articles.isEmpty()) {
                        articles.append('\n');
                    }
                    String u = unite(l.getLigneVente().getConditionnement(), l.getLigneVente().getArticle().getUnite());
                    articles.append(quantite(l.getQuantite())).append(u == null ? "" : " " + u)
                            .append(" · ").append(l.getLigneVente().getLibelle());
                }
            }
            String personnes = (remise.getRemisPar() == null ? "—" : remise.getRemisPar())
                    + (remise.getRecuPar() == null || remise.getRecuPar().isBlank() ? "" : "\n→ " + remise.getRecuPar());
            table.addCell(ligneCellule(heure.format(remise.getDateBon().atZone(ZONE)), Element.ALIGN_LEFT, fond));
            table.addCell(ligneCellule(remise.getNumero(), Element.ALIGN_LEFT, fond));
            table.addCell(ligneCellule(articles.toString(), Element.ALIGN_LEFT, fond));
            table.addCell(ligneCellule(personnes, Element.ALIGN_LEFT, fond));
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

    // ---------------------------------------------------------- bon de transfert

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
        references.add(new String[]{"Demandé le :", DATE.format(t.getDemandeLe().atZone(ZONE))});
        if (t.getExpedieLe() != null) {
            references.add(new String[]{"Expédié le :", DATE.format(t.getExpedieLe().atZone(ZONE))});
        }
        if (t.getTransporteur() != null) {
            references.add(new String[]{"Transporteur :", t.getTransporteur()});
        }
        references.add(new String[]{"Départ :", t.getSource() == null ? "À choisir par le gérant" : t.getSource().getNom()});
        enTete(document, "BON DE TRANSFERT", new Destinataire(t.getDestination().getNom(), t.getDestination().getTelephone(),
                t.getDestination().getAdresse(), null, null), "DESTINATION :", references);

        PdfPTable table = new PdfPTable(new float[]{52f, 12f, 12f, 12f, 12f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        String[] entetes = {"Désignation", "Unité", "Demandé", "Expédié", "Reçu"};
        for (int i = 0; i < entetes.length; i++) {
            PdfPCell cellule = cellule(entetes[i], police(8.5f, Font.BOLD, ChartePdf.texteAccent()),
                    i < 2 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT, ChartePdf.accent());
            cellule.setPadding(6);
            table.addCell(cellule);
        }
        for (tg.parcauto.api.pointdevente.lieu.LigneTransfert l : t.getLignes()) {
            table.addCell(ligneCellule(l.getArticle().getNom(), Element.ALIGN_LEFT, null));
            table.addCell(ligneCellule(l.getArticle().getUnite() == null ? "" : l.getArticle().getUnite(), Element.ALIGN_LEFT, null));
            table.addCell(ligneCellule(quantite(l.getQuantite()), Element.ALIGN_RIGHT, null));
            table.addCell(ligneCellule(l.getQuantiteExpediee() == null ? "" : quantite(l.getQuantiteExpediee()), Element.ALIGN_RIGHT, null));
            table.addCell(ligneCellule(l.getQuantiteRecue() == null ? "" : quantite(l.getQuantiteRecue()), Element.ALIGN_RIGHT, null));
        }
        table.setSpacingAfter(30);
        document.add(table);

        PdfPTable signatures = new PdfPTable(3);
        signatures.setWidthPercentage(100);
        signatures.addCell(cellule("Expédié par :\n" + (t.getExpediePar() == null ? "" : t.getExpediePar()), police(9, Font.BOLD, SOMBRE), Element.ALIGN_LEFT, null));
        signatures.addCell(cellule("Transporteur :\n" + (t.getTransporteur() == null ? "" : t.getTransporteur()), police(9, Font.BOLD, SOMBRE), Element.ALIGN_LEFT, null));
        signatures.addCell(cellule("Reçu par :\n" + (t.getRecuPar() == null ? "" : t.getRecuPar()), police(9, Font.BOLD, SOMBRE), Element.ALIGN_LEFT, null));
        document.add(signatures);
        document.close();
        return societeService.auFormat(sortie.toByteArray());
    }

    public String nomBonTransfert(Long transfertId) {
        return "bon-transfert_" + transferts.findById(transfertId).map(t -> t.getNumero()).orElse(String.valueOf(transfertId)) + ".pdf";
    }

    // ----------------------------------------------------------------- avoir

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
        references.add(new String[]{"Date :", DATE.format(s.getDateSolde().atZone(ZONE))});
        references.add(new String[]{"Commande N° :", v.getNumero()});
        references.add(new String[]{"Établi par :", s.getAuteurNom()});
        enTete(document, annule ? "AVOIR ANNULÉ" : "AVOIR - SOLDE DU RESTE À LIVRER", c == null
                ? new Destinataire(v.getClientNom() == null ? "Client comptoir" : v.getClientNom(), null, null, null, null)
                : new Destinataire(c.getNom(), c.getTelephone(), c.getAdresse(), c.getNif(), c.getCode()),
                "CLIENT :", references);

        PdfPTable table = new PdfPTable(new float[]{55f, 13f, 14f, 18f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        String[] entetes = {"Désignation", "Unité", "Quantité", "Montant"};
        for (int i = 0; i < entetes.length; i++) {
            PdfPCell cellule = cellule(entetes[i], police(8.5f, Font.BOLD, ChartePdf.texteAccent()),
                    i < 2 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT, ChartePdf.accent());
            cellule.setPadding(6);
            table.addCell(cellule);
        }
        boolean pair = false;
        for (LigneSoldeReste l : s.getLignes()) {
            LigneVente ligne = l.getLigneVente();
            Color fond = pair ? FOND_DOUX : null;
            String u = unite(ligne.getConditionnement(), ligne.getArticle().getUnite());
            table.addCell(ligneCellule(ligne.getLibelle(), Element.ALIGN_LEFT, fond));
            table.addCell(ligneCellule(u == null ? "" : u, Element.ALIGN_LEFT, fond));
            table.addCell(ligneCellule(quantite(l.getQuantite()), Element.ALIGN_RIGHT, fond));
            table.addCell(ligneCellule(montant(l.getTotal()), Element.ALIGN_RIGHT, fond));
            pair = !pair;
        }
        table.setSpacingAfter(14);
        document.add(table);

        PdfPTable bas = new PdfPTable(new float[]{52f, 48f});
        bas.setWidthPercentage(100);
        PdfPCell notes = sansBordure(new PdfPCell());
        notes.addElement(new Paragraph("Motif", police(9, Font.BOLD, ChartePdf.titre())));
        notes.addElement(new Paragraph(s.getMotif(), police(8.5f, Font.NORMAL, GRIS)));
        if (annule) {
            notes.addElement(new Paragraph("Annulé" + (s.getMotifAnnulation() == null ? "" : " : " + s.getMotifAnnulation()),
                    police(9, Font.BOLD, ROUGE)));
        }
        bas.addCell(notes);
        PdfPTable totaux = new PdfPTable(new float[]{55f, 45f});
        totaux.setWidthPercentage(100);
        ligneTotal(totaux, "VALEUR :", montant(s.getMontant()) + " F", true);
        if (s.getMontantDeduit().signum() > 0) {
            ligneTotal(totaux, "Déduit de ce qui est dû :", montant(s.getMontantDeduit()) + " F", false);
        }
        if (s.getMontantRenduDepot() != null && s.getMontantRenduDepot().signum() > 0) {
            ligneTotal(totaux, "Rendu sur le compte client :", montant(s.getMontantRenduDepot()) + " F", false);
        }
        if (s.getMontantRembourse().signum() > 0) {
            ligneTotal(totaux, "Remboursé (" + s.getModeRemboursement().getLibelle() + ") :",
                    montant(s.getMontantRembourse()) + " F", false);
        }
        bas.addCell(sansBordure(new PdfPCell(totaux)));
        bas.setSpacingAfter(30);
        document.add(bas);

        document.add(new Paragraph("Signature du client :", police(9, Font.BOLD, SOMBRE)));
        document.close();
        return societeService.auFormat(sortie.toByteArray());
    }

    public String nomAvoir(Long soldeId) {
        return "avoir_" + livraisons.chargerSolde(soldeId).getNumero() + ".pdf";
    }

    // ------------------------------------------------------- bon de retour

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
        references.add(new String[]{"Date :", DATE.format(r.getDateRetour().atZone(ZONE))});
        references.add(new String[]{"Vente N° :", v.getNumero()});
        references.add(new String[]{"Vente du :", DATE.format(v.getDateVente().atZone(ZONE))});
        references.add(new String[]{"Saisi par :", r.getAuteurNom()});
        if (r.getTraitePar() != null && r.getStatut() == RetourClient.Statut.VALIDE) {
            references.add(new String[]{"Validé par :", r.getTraitePar()});
        }
        enTete(document, titre, new Destinataire(c.getNom(), c.getTelephone(), c.getAdresse(), c.getNif(), c.getCode()),
                "CLIENT :", references);

        PdfPTable table = new PdfPTable(new float[]{46f, 12f, 12f, 12f, 18f});
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        String[] entetes = {"Désignation", "Unité", "Quantité", "État", "Valeur"};
        for (int i = 0; i < entetes.length; i++) {
            PdfPCell cellule = cellule(entetes[i], police(8.5f, Font.BOLD, ChartePdf.texteAccent()),
                    i < 2 || i == 3 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT, ChartePdf.accent());
            cellule.setPadding(6);
            table.addCell(cellule);
        }
        boolean pair = false;
        for (LigneRetourClient l : r.getLignes()) {
            LigneVente ligne = l.getLigneVente();
            Color fond = pair ? FOND_DOUX : null;
            String u = unite(ligne.getConditionnement(), ligne.getArticle().getUnite());
            table.addCell(ligneCellule(ligne.getLibelle(), Element.ALIGN_LEFT, fond));
            table.addCell(ligneCellule(u == null ? "" : u, Element.ALIGN_LEFT, fond));
            table.addCell(ligneCellule(quantite(l.getQuantite()), Element.ALIGN_RIGHT, fond));
            table.addCell(ligneCellule(l.getEtat() == LigneRetourClient.Etat.BON ? "Bon état" : "Abîmé", Element.ALIGN_LEFT, fond));
            table.addCell(ligneCellule(montant(l.getTotal()), Element.ALIGN_RIGHT, fond));
            pair = !pair;
        }
        table.setSpacingAfter(14);
        document.add(table);

        PdfPTable bas = new PdfPTable(new float[]{52f, 48f});
        bas.setWidthPercentage(100);
        PdfPCell notes = sansBordure(new PdfPCell());
        notes.addElement(new Paragraph("Motif", police(9, Font.BOLD, ChartePdf.titre())));
        notes.addElement(new Paragraph(r.getMotif(), police(8.5f, Font.NORMAL, GRIS)));
        if (r.getStatut() == RetourClient.Statut.REFUSE && r.getMotifRefus() != null) {
            notes.addElement(new Paragraph("Refusé : " + r.getMotifRefus(), police(9, Font.BOLD, ROUGE)));
        }
        if (r.getStatut() == RetourClient.Statut.VALIDE && r.getMontantAvoir().signum() > 0) {
            Paragraph usage = new Paragraph("L'avoir est sur le compte du client : il paie l'échange à la caisse"
                    + " (moyen « Compte client »).", police(8.5f, Font.NORMAL, GRIS));
            usage.setSpacingBefore(6);
            notes.addElement(usage);
        }
        bas.addCell(notes);
        PdfPTable totaux = new PdfPTable(new float[]{55f, 45f});
        totaux.setWidthPercentage(100);
        ligneTotal(totaux, "VALEUR :", montant(r.getMontant()) + " F", true);
        if (r.getStatut() == RetourClient.Statut.VALIDE) {
            if (r.getMontantDeduit().signum() > 0) {
                ligneTotal(totaux, "Déduit de ce qui est dû :", montant(r.getMontantDeduit()) + " F", false);
            }
            ligneTotal(totaux, "Avoir sur le compte client :", montant(r.getMontantAvoir()) + " F", false);
        }
        bas.addCell(sansBordure(new PdfPCell(totaux)));
        bas.setSpacingAfter(30);
        document.add(bas);

        PdfPTable signatures = new PdfPTable(2);
        signatures.setWidthPercentage(100);
        signatures.addCell(cellule("Le client :\n(nom et signature)", police(9, Font.BOLD, SOMBRE), Element.ALIGN_LEFT, null));
        signatures.addCell(cellule("Pour l'entreprise :\n(nom et signature)", police(9, Font.BOLD, SOMBRE), Element.ALIGN_LEFT, null));
        document.add(signatures);
        document.close();
        return societeService.auFormat(sortie.toByteArray());
    }

    // ------------------------------------------------------------ gabarit

    /** Titre, puis destinataire a gauche et references a droite. */
    private void enTete(Document document, String titre, Destinataire destinataire, String libelleDestinataire,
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

    private byte[] produire(Societe societe, ReglageMateriaux reglage, String titre, Destinataire destinataire,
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

    // -------------------------------------------------------------- outils

    private static String unite(Conditionnement conditionnement, String uniteDeBase) {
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

    private static void ligneTotal(PdfPTable table, String libelle, String valeur, boolean fort) {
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

    private static PdfPCell ligneCellule(String texte, int alignement, Color fond) {
        PdfPCell c = cellule(texte, police(8.5f, Font.NORMAL, SOMBRE), alignement, fond);
        c.setPadding(5);
        c.setBorder(Rectangle.BOTTOM);
        c.setBorderColor(FILET);
        return c;
    }

    private static PdfPCell cellule(String texte, Font police, int alignement, Color fond) {
        PdfPCell c = new PdfPCell(new Phrase(texte == null ? "" : texte, police));
        c.setHorizontalAlignment(alignement);
        c.setBorder(Rectangle.NO_BORDER);
        c.setPaddingBottom(3);
        if (fond != null) {
            c.setBackgroundColor(fond);
        }
        return c;
    }

    private static PdfPCell sansBordure(PdfPCell c) {
        c.setBorder(Rectangle.NO_BORDER);
        return c;
    }

    /** Documents remis au client : police agrandie, commune a tous les modules (ChartePdf). */
    private static Font police(float taille, int style, Color couleur) {
        return PolicesPdf.police(taille + ChartePdf.AGRANDISSEMENT, style, couleur);
    }

    private static String montant(BigDecimal valeur) {
        DecimalFormatSymbols symboles = new DecimalFormatSymbols(Locale.FRENCH);
        symboles.setGroupingSeparator(' ');
        return new DecimalFormat("#,##0", symboles).format(valeur == null ? BigDecimal.ZERO : valeur);
    }

    private static String quantite(BigDecimal valeur) {
        DecimalFormatSymbols symboles = new DecimalFormatSymbols(Locale.FRENCH);
        symboles.setGroupingSeparator(' ');
        return new DecimalFormat("#,##0.###", symboles).format(valeur);
    }

    private static String joindre(String... textes) {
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
