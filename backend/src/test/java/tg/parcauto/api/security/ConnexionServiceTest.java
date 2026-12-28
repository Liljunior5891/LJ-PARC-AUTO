package tg.parcauto.api.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import tg.parcauto.api.common.LimiteurRequetes;
import tg.parcauto.api.common.audit.JournalActiviteService;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ConnexionServiceTest {

    private final AuthenticationManager verification = mock(AuthenticationManager.class);
    private final SessionService sessions = mock(SessionService.class);
    private final JournalActiviteService journal = mock(JournalActiviteService.class);
    private final UtilisateurRepository utilisateurs = mock(UtilisateurRepository.class);
    private final LimiteurRequetes limiteur = mock(LimiteurRequetes.class);
    private final JwtService jetons = mock(JwtService.class);
    private final ConnexionService service = new ConnexionService(verification, sessions, journal, utilisateurs,
            mock(PinService.class), limiteur, jetons, mock(UtilisateurDetailsService.class), mock(DeuxFacteursService.class));

    @Test
    @DisplayName("Un mauvais mot de passe compte pour l'adresse et pour le compte, et entre au journal")
    void motDePasseFaux() {
        Utilisateur u = new Utilisateur();
        u.setId(5L);
        u.setEntrepriseId(8L);
        u.setNom("Ama");
        when(verification.authenticate(any())).thenThrow(new BadCredentialsException("non"));
        when(utilisateurs.findByEmailIgnoreCase("Ama@Test.tg")).thenReturn(Optional.of(u));

        assertThatThrownBy(() -> service.ouvrir("Ama@Test.tg", "faux", "10.0.0.1")).isInstanceOf(BadCredentialsException.class);

        verify(limiteur).noter("login-ip:10.0.0.1");
        verify(limiteur).noter("login-compte:ama@test.tg");
        verify(journal).echecConnexion(eq(8L), eq(5L), anyString(), eq("mot de passe incorrect"));
        verifyNoInteractions(sessions);
    }

    @Test
    @DisplayName("Avec la double authentification, le mot de passe seul n'ouvre pas de session")
    void deuxFacteurs() {
        UtilisateurPrincipal p = mock(UtilisateurPrincipal.class);
        when(p.isDeuxFacteursActif()).thenReturn(true);
        when(verification.authenticate(any())).thenReturn(new UsernamePasswordAuthenticationToken(p, null));
        when(jetons.genererJetonDeuxFacteurs(p)).thenReturn("etape-1");

        AuthController.LoginResponse r = service.ouvrir("ama@test.tg", "bon", "10.0.0.1");

        assertThat(r.token()).isNull();
        assertThat(r.jetonDeuxFacteurs()).isEqualTo("etape-1");
        verifyNoInteractions(sessions);
    }
}
