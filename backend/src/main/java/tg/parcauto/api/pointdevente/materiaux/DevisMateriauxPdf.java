package tg.parcauto.api.pointdevente.materiaux;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tg.parcauto.api.parametrage.Societe;
import tg.parcauto.api.parametrage.SocieteService;

import java.util.ArrayList;
import java.util.List;

/**
 * Devis (pro forma), sous le meme decor que la facture.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DevisMateriauxPdf {

    private final DevisService devisService;
    private final ReglageMateriauxService reglages;
    private final SocieteService societeService;
    private final GabaritMateriauxPdf gabarit;

    public byte[] devis(Long devisId) {
        ReglageMateriaux reglage = reglages.exiger();
        Devis d = devisService.entite(devisId);
        Societe societe = societeService.entite();
        List<GabaritMateriauxPdf.Ligne> lignes = new ArrayList<>();
        for (LigneDevis l : d.getLignes()) {
            lignes.add(new GabaritMateriauxPdf.Ligne(l.getLibelle(), GabaritMateriauxPdf.unite(l.getConditionnement(), l.getArticle().getUnite()),
                    l.getQuantite(), l.getPrixUnitaire(), l.getRemise(), l.getTotal()));
        }
        ClientPdv c = d.getClient();
        GabaritMateriauxPdf.Destinataire destinataire = c == null
                ? new GabaritMateriauxPdf.Destinataire(d.getClientNom(), null, null, null, null)
                : new GabaritMateriauxPdf.Destinataire(c.getNom(), c.getTelephone(), c.getAdresse(), c.getNif(), c.getCode());
        List<String[]> references = new ArrayList<>();
        references.add(new String[]{"Devis N° :", d.getNumero()});
        references.add(new String[]{"Date :", GabaritMateriauxPdf.DATE.format(d.getDateDevis())});
        references.add(new String[]{"Valable jusqu'au :", GabaritMateriauxPdf.DATE.format(d.getValableJusqu())});
        references.add(new String[]{"Établi par :", d.getVendeurNom()});

        String titre = switch (d.getStatut()) {
            case ANNULE -> "DEVIS ANNULÉ";
            default -> "DEVIS / PRO FORMA";
        };
        String mentions = GabaritMateriauxPdf.joindre(d.getNote(), reglage.getMentionsDevis());
        return gabarit.produire(societe, reglage, titre, destinataire, "ÉTABLI POUR :", references, lignes,
                d.getTotalBrut(), d.getRemise(), d.getTotal(), List.of(), mentions, true, true, null);
    }

    public String nomDevis(Long devisId) {
        return "devis_" + devisService.entite(devisId).getNumero() + ".pdf";
    }
}
