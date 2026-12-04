package tg.parcauto.api.finance.facture;

import com.lowagie.text.pdf.PdfReader;
import org.junit.jupiter.api.Test;
import tg.parcauto.api.common.ChartePdf;
import tg.parcauto.api.parametrage.FormatPapier;
import tg.parcauto.api.parametrage.Societe;
import tg.parcauto.api.parametrage.SocieteService;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Apercu des modeles de facture : chaque modele sort un PDF d'une page, au format demande.
 * Avec la propriete {@code apercu.sortie}, les PDF sont aussi ecrits dans ce dossier
 * (verification visuelle) ; {@code apercu.logo} donne un logo a y placer.
 */
class FacturePdfServiceTest {

    @Test
    void chaqueModeleSortSonApercuEnA4EtEnA5() throws Exception {
        Societe societe = new Societe();
        societe.setNom("Quincaillerie Test BTP");
        societe.setFormeJuridique("SARL");
        societe.setSigle("QTB");
        societe.setAdresse("Boulevard du 13 Janvier");
        societe.setVille("Lomé");
        societe.setPays("Togo");
        societe.setTelephone("+228 22 00 00 00");
        societe.setEmail("contact@quincaillerie.tg");
        societe.setNif("1001234567");
        societe.setRccm("TG-LOM 2020 B 1234");
        societe.setBanque("Ecobank Togo");
        societe.setCompteBancaire("TG055 01001 123456789012 34");
        societe.setMentionsFacture("Paiement à 30 jours. Pénalités de retard au taux légal.");
        societe.setTauxTva(BigDecimal.valueOf(18));

        SocieteService societes = mock(SocieteService.class);
        when(societes.entite()).thenReturn(societe);
        String logo = System.getProperty("apercu.logo");
        when(societes.octetsLogo()).thenReturn(logo == null ? Optional.empty() : Optional.of(Files.readAllBytes(Path.of(logo))));
        when(societes.auFormat(any(byte[].class), anyString())).thenAnswer(i -> {
            byte[] pdf = i.getArgument(0);
            return "A5".equals(i.getArgument(1)) ? FormatPapier.versA5(pdf) : pdf;
        });
        FacturePdfService service = new FacturePdfService(mock(FactureRepository.class), societes);

        String sortie = System.getProperty("apercu.sortie");
        for (ChartePdf.Modele modele : ChartePdf.Modele.values()) {
            for (String format : new String[]{"A4", "A5"}) {
                byte[] pdf = service.apercu(modele, format);
                PdfReader lecteur = new PdfReader(pdf);
                assertThat(lecteur.getNumberOfPages()).isEqualTo(1);
                float largeur = lecteur.getPageSize(1).getWidth();
                assertThat(largeur).isCloseTo("A5".equals(format) ? 420 : 595, org.assertj.core.data.Offset.offset(2f));
                lecteur.close();
                if (sortie != null) {
                    Files.write(Path.of(sortie, "apercu-" + modele + "-" + format + ".pdf"), pdf);
                }
            }
        }
        assertThat(ChartePdf.modele()).isEqualTo(ChartePdf.Modele.MODERNE);
    }
}
