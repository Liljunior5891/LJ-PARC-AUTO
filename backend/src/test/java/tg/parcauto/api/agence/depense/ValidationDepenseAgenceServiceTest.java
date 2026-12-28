package tg.parcauto.api.agence.depense;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import tg.parcauto.api.agence.AuditAgenceService;
import tg.parcauto.api.agence.DroitsAgence;
import tg.parcauto.api.agence.PerimetreAgence;
import tg.parcauto.api.agence.caisse.SessionCaisseAgenceRepository;
import tg.parcauto.api.agence.tresorerie.CompteAgenceRepository;
import tg.parcauto.api.agence.tresorerie.RegistreService;
import tg.parcauto.api.common.BusinessException;
import tg.parcauto.api.security.UtilisateurPrincipal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ValidationDepenseAgenceServiceTest {

    private final DepenseAgenceService depenses = mock(DepenseAgenceService.class);
    private final RegistreService registre = mock(RegistreService.class);
    private final ValidationDepenseAgenceService service = new ValidationDepenseAgenceService(
            mock(DepenseAgenceRepository.class),
            mock(CategorieDepenseAgenceRepository.class), mock(PerimetreAgence.class), mock(DroitsAgence.class),
            mock(CompteAgenceRepository.class), registre, mock(AuditAgenceService.class),
            mock(SessionCaisseAgenceRepository.class), depenses);

    @Test
    @DisplayName("Un superviseur ne vise ni sa propre depense, ni celle qui attend l'administrateur ; un refus se motive")
    void visaRefuse() {
        UtilisateurPrincipal superviseur = mock(UtilisateurPrincipal.class);
        when(superviseur.getId()).thenReturn(5L);
        DepenseAgence d = new DepenseAgence();
        d.setId(1L);
        d.setAgenceId(2L);
        d.setNumero("DEP-1");
        d.setAuteurId(5L);
        d.setStatut(DepenseAgence.Statut.ATTENTE_SUPERVISEUR);
        when(depenses.charger(1L)).thenReturn(d);

        assertThatThrownBy(() -> service.valider(1L, superviseur)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.refuser(1L, " ", superviseur)).isInstanceOf(BusinessException.class);
        assertThat(d.getStatut()).isEqualTo(DepenseAgence.Statut.ATTENTE_SUPERVISEUR);

        d.setAuteurId(6L);
        d.setStatut(DepenseAgence.Statut.ATTENTE_ADMIN);
        assertThatThrownBy(() -> service.valider(1L, superviseur))
                .isInstanceOf(BusinessException.class).hasMessageContaining("administrateur");
        verifyNoInteractions(registre);
    }
}
