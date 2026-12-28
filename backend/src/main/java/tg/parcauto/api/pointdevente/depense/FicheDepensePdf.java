package tg.parcauto.api.pointdevente.depense;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfPTable;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.common.ResourceNotFoundException;
import tg.parcauto.api.parametrage.SocieteService;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Fiche de depense : la piece justificative a signer.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FicheDepensePdf {

    private final DepensePdvRepository depenses;
    private final SocieteService societeService;
    private final GabaritAchatPdf gabarit;

    public byte[] ficheDepense(Long id) {
        DepensePdv d = depenses.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Depense", id));
        boolean annulee = d.getStatut() == DepensePdv.Statut.ANNULEE;
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        Document document = gabarit.ouvrir(sortie);

        List<String[]> references = new ArrayList<>();
        references.add(new String[]{"Depense N° :", d.getNumero()});
        references.add(new String[]{"Date :", GabaritAchatPdf.DATE.format(d.getDateDepense())});
        references.add(new String[]{"Categorie :", d.getCategorie().getNom()});
        references.add(new String[]{"Payee par :", d.getMode().getLibelle()
                + (d.getSession() != null ? " - " + d.getSession().getCaisse().getNom() : "")});
        if (d.getSession() != null) {
            references.add(new String[]{"Session :", d.getSession().getNumero()});
        }
        if (d.getReference() != null) {
            references.add(new String[]{"Reference :", d.getReference()});
        }
        if (d.getPeriode() != null) {
            references.add(new String[]{"Mois paye :", d.getPeriode()});
        }
        String beneficiaire = d.getBeneficiaire() != null ? d.getBeneficiaire()
                : d.getFournisseur() != null ? d.getFournisseur().getNom() : "—";
        GabaritAchatPdf.enTete(document, annulee ? "FICHE DE DÉPENSE - ANNULÉE" : "FICHE DE DÉPENSE", "BÉNÉFICIAIRE :", beneficiaire,
                d.getFournisseur() == null ? List.of() : GabaritAchatPdf.coordonnees(d.getFournisseur()), references);

        PdfPTable table = new PdfPTable(new float[]{70f, 30f});
        table.setWidthPercentage(100);
        table.addCell(GabaritAchatPdf.entete("Objet de la depense", Element.ALIGN_LEFT));
        table.addCell(GabaritAchatPdf.entete("Montant", Element.ALIGN_RIGHT));
        table.addCell(GabaritAchatPdf.ligne(d.getLibelle() + (d.getNote() == null ? "" : "\n" + d.getNote()), Element.ALIGN_LEFT));
        table.addCell(GabaritAchatPdf.ligne(GabaritAchatPdf.montant(d.getMontant()) + " F", Element.ALIGN_RIGHT));
        table.setSpacingAfter(10);
        document.add(table);

        PdfPTable total = new PdfPTable(new float[]{70f, 30f});
        total.setWidthPercentage(100);
        GabaritAchatPdf.ligneTotal(total, "TOTAL PAYÉ :", GabaritAchatPdf.montant(d.getMontant()) + " F");
        total.setSpacingAfter(8);
        document.add(total);

        Paragraph saisie = new Paragraph("Saisie par " + d.getAuteurNom()
                + (d.getCreeLe() == null ? "" : " le " + GabaritAchatPdf.DATE_HEURE.format(d.getCreeLe().atZone(GabaritAchatPdf.ZONE)))
                + (d.getJustificatifChemin() != null ? " · justificatif joint" : ""), GabaritAchatPdf.police(8.5f, Font.ITALIC, GabaritAchatPdf.GRIS));
        saisie.setSpacingAfter(annulee ? 6 : 30);
        document.add(saisie);
        if (annulee) {
            Paragraph motif = new Paragraph("Annulee par " + d.getAnnuleePar() + " : " + d.getMotifAnnulation(),
                    GabaritAchatPdf.police(9, Font.BOLD, GabaritAchatPdf.ROUGE));
            motif.setSpacingAfter(30);
            document.add(motif);
        }
        document.add(GabaritAchatPdf.signatures("Etabli par :\n" + d.getAuteurNom(), "Recu par le beneficiaire :", "Visa de la direction :"));
        document.close();
        return societeService.auFormat(sortie.toByteArray());
    }

    public String nomFicheDepense(Long id) {
        return "fiche-depense_" + depenses.findById(id).map(DepensePdv::getNumero).orElse(String.valueOf(id)) + ".pdf";
    }
}
